package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduleRunOutcome;
import com.example.project_charity.model.ScheduleStatus;
import com.example.project_charity.model.ScheduleTargetType;
import com.example.project_charity.model.ScheduledDonation;
import com.example.project_charity.model.ScheduledDonationRun;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.PieRepository;
import com.example.project_charity.repository.ScheduledDonationRepository;
import com.example.project_charity.repository.ScheduledDonationRunRepository;
import com.example.project_charity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// Recurring donations to a charity or through a pie. The hourly ScheduledDonationJob pays the ones that are due;
// users manage theirs on the profile page.
//
// A payment never relies on donate() throwing: everything that could stop it (not enough funds, a deleted
// target, a pie that no longer adds up to 100%) is checked first, so the outcome can be saved in the same
// transaction. An exception from donate() would mark the whole transaction for rollback.
@Service
@RequiredArgsConstructor
public class ScheduledDonationService {

    public static final ZoneId UK = ZoneId.of("Europe/London");
    // Same cap as a top-up (ProfilePageController.MAX_TOP_UP) and a pie donation
    // Amounts are in pence: at most £100 a payment
    public static final int MAX_AMOUNT = 10_000;
    public static final int MAX_ACTIVE_SCHEDULES = 10;
    // How far ahead the first payment can be
    public static final int MAX_START_MONTHS = 12;
    static final int RECENT_RUNS_SHOWN = 3;

    private final ScheduledDonationRepository scheduleRepository;
    private final ScheduledDonationRunRepository runRepository;
    private final UserRepository userRepository;
    private final CharityRepository charityRepository;
    private final PieRepository pieRepository;
    private final TransactionService transactionService;
    private final PieService pieService;
    private final Clock clock;

    // startOn is the first payment, from tomorrow up to MAX_START_MONTHS ahead. Later payments keep its weekday
    // (weekly and fortnightly, so a fortnight counts from it) or its day of the month (monthly).
    @Transactional
    public ScheduledDonation create(Long userId, ScheduleTargetType targetType, Long targetId, Integer amountPence,
                                    ScheduleFrequency frequency, LocalDate startOn) {
        if (amountPence == null || amountPence < 1 || amountPence > MAX_AMOUNT) {
            throw new InvalidScheduleException("Enter an amount from £0.01 to " + Money.format(MAX_AMOUNT));
        }
        if (frequency == null) {
            throw new InvalidScheduleException("Choose how often to donate");
        }
        LocalDate today = today();
        if (startOn == null || !startOn.isAfter(today) || startOn.isAfter(latestStart(today))) {
            throw new InvalidScheduleException("Choose a first payment date from tomorrow to "
                    + MAX_START_MONTHS + " months ahead");
        }
        checkActiveLimit(userId);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        ScheduledDonation schedule = new ScheduledDonation();
        schedule.setUser(user);
        schedule.setTargetType(targetType);
        if (targetType == ScheduleTargetType.PIE) {
            Pie pie = pieRepository.findByIdAndUserId(targetId, userId)
                    .orElseThrow(() -> new InvalidScheduleException("Choose one of your pies"));
            if (!addsUpTo100(pie)) {
                throw new InvalidScheduleException(pieIncompleteMessage(pie));
            }
            schedule.setPie(pie);
        } else if (targetType == ScheduleTargetType.CHARITY) {
            Charity charity = charityRepository.findById(targetId)
                    .orElseThrow(() -> new InvalidScheduleException("Choose a charity"));
            schedule.setCharity(charity);
        } else {
            throw new InvalidScheduleException("Choose a charity or one of your pies");
        }
        schedule.setAmount(amountPence);
        schedule.setFrequency(frequency);
        if (frequency == ScheduleFrequency.MONTHLY) {
            schedule.setDayOfMonth(startOn.getDayOfMonth());
        } else {
            schedule.setDayOfWeek(startOn.getDayOfWeek().getValue());
        }
        schedule.setNextRunOn(startOn);
        schedule.setStatus(ScheduleStatus.ACTIVE);
        schedule.setCreatedAt(clock.instant());
        ScheduledDonation saved = scheduleRepository.save(schedule);
        userRepository.recordMilestone(userId, Milestone.SET_UP_SCHEDULE.name());   // needed for Silver and up
        return saved;
    }

    // ----- The hourly job -----

    // Active schedules due today or earlier
    public List<Long> dueScheduleIds() {
        return scheduleRepository.findDueIds(today(), ScheduleStatus.ACTIVE);
    }

    // Pays one schedule if it's still due, in its own transaction (the job calls this once per schedule).
    // Re-checks under a row lock, so a "Pay now" or a second job run at the same moment finds it already moved on.
    // A schedule that missed several dates pays once for the earliest, then moves on to its next date after today.
    @Transactional
    public ScheduleRunOutcome runIfDue(Long scheduleId) {
        ScheduledDonation schedule = scheduleRepository.findByIdForUpdate(scheduleId).orElse(null);
        LocalDate today = today();
        if (schedule == null || schedule.getStatus() != ScheduleStatus.ACTIVE || schedule.getNextRunOn().isAfter(today)) {
            return null;
        }
        LocalDate due = schedule.getNextRunOn();

        String problem = targetProblem(schedule);
        if (problem != null) {
            ScheduleRunOutcome outcome = targetMissing(schedule)
                    ? ScheduleRunOutcome.PAUSED_TARGET_GONE : ScheduleRunOutcome.PAUSED_PIE_INCOMPLETE;
            record(schedule, due, outcome, null);
            schedule.setStatus(ScheduleStatus.PAUSED);
            schedule.setPausedReason(problem);
            return outcome;
        }

        ScheduleRunOutcome outcome;
        if (balance(schedule.getUser()) < schedule.getAmount()) {
            outcome = ScheduleRunOutcome.SKIPPED_NOT_ENOUGH_POINTS;
            record(schedule, due, outcome, null);
        } else {
            pay(schedule);
            outcome = ScheduleRunOutcome.PAID;
            record(schedule, due, outcome, schedule.getAmount());
        }
        schedule.setNextRunOn(ScheduleDates.nextAfter(schedule.getFrequency(), schedule.getDayOfMonth(), due, today));
        return outcome;
    }

    // ----- The user's own actions -----

    // Makes the next payment now, instead of on its date, and moves the schedule on to the date after.
    // Unlike the job it changes nothing if it can't pay: the user sees why and can fix it.
    // Returns the new next payment date.
    @Transactional
    public LocalDate payNow(Long userId, Long scheduleId) {
        ScheduledDonation schedule = ownedForUpdate(userId, scheduleId);
        if (schedule.getStatus() != ScheduleStatus.ACTIVE) {
            throw new InvalidScheduleException("Resume this schedule before paying it");
        }
        String problem = targetProblem(schedule);
        if (problem != null) {
            throw new InvalidScheduleException(problem);
        }
        if (balance(schedule.getUser()) < schedule.getAmount()) {
            throw new InsufficientFundsException("Not enough funds");
        }
        LocalDate due = schedule.getNextRunOn();
        LocalDate today = today();
        pay(schedule);
        record(schedule, due, ScheduleRunOutcome.PAID, schedule.getAmount());
        LocalDate after = due.isAfter(today) ? due : today;
        schedule.setNextRunOn(ScheduleDates.nextAfter(schedule.getFrequency(), schedule.getDayOfMonth(), due, after));
        return schedule.getNextRunOn();
    }

    @Transactional
    public void pause(Long userId, Long scheduleId) {
        ScheduledDonation schedule = ownedForUpdate(userId, scheduleId);
        schedule.setStatus(ScheduleStatus.PAUSED);
        schedule.setPausedReason(null);
    }

    // Starts again from the next matching day after today: nothing is paid for the time it was paused.
    // A date already paid early with "Pay now" is skipped, so resuming never pays the same date twice.
    // Returns the next payment date.
    @Transactional
    public LocalDate resume(Long userId, Long scheduleId) {
        ScheduledDonation schedule = ownedForUpdate(userId, scheduleId);
        if (schedule.getStatus() == ScheduleStatus.ACTIVE) {
            return schedule.getNextRunOn();
        }
        String problem = targetProblem(schedule);
        if (problem != null) {
            throw new InvalidScheduleException(problem + " Delete this schedule and set up a new one.");
        }
        checkActiveLimit(userId);
        LocalDate next = ScheduleDates.firstDue(schedule.getFrequency(), schedule.getDayOfWeek(),
                schedule.getDayOfMonth(), today());
        while (runRepository.existsByScheduleIdAndDueOn(schedule.getId(), next)) {
            next = ScheduleDates.nextAfter(schedule.getFrequency(), schedule.getDayOfMonth(), next, next);
        }
        schedule.setNextRunOn(next);
        schedule.setStatus(ScheduleStatus.ACTIVE);
        schedule.setPausedReason(null);
        return next;
    }

    // Past donations stay in the user's history; only the schedule and its run records go
    @Transactional
    public void delete(Long userId, Long scheduleId) {
        scheduleRepository.delete(ownedForUpdate(userId, scheduleId));
    }

    // ----- For the profile page -----

    // A user's schedules with their last few runs, oldest schedule first
    @Transactional(readOnly = true)
    public List<ScheduleSummary> summariesFor(Long userId) {
        List<ScheduledDonation> schedules = scheduleRepository.findByUserIdOrderByCreatedAtAscIdAsc(userId);
        if (schedules.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ScheduledDonationRun>> runs = runRepository
                .findByScheduleIdInOrderByRanAtDescIdDesc(schedules.stream().map(ScheduledDonation::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(r -> r.getSchedule().getId()));
        return schedules.stream()
                .map(s -> ScheduleSummary.of(s, runs.getOrDefault(s.getId(), List.of()).stream()
                        .limit(RECENT_RUNS_SHOWN).toList()))
                .toList();
    }

    // What a new schedule can pay into: the user's pies (ones that don't add up to 100% can't be picked),
    // then the charities in their pies, ones they have donated to, and the preselected one, by name
    @Transactional(readOnly = true)
    public List<ScheduleTargetOption> targetOptions(Long userId, Long preselectedCharityId) {
        List<ScheduleTargetOption> options = new ArrayList<>();
        for (Pie pie : pieService.piesFor(userId)) {
            boolean complete = addsUpTo100(pie);
            options.add(new ScheduleTargetOption(ScheduleTargetOption.value(ScheduleTargetType.PIE, pie.getId()),
                    complete ? pie.getName() : pie.getName() + " (needs updating)", ScheduleTargetOption.PIES, !complete));
        }
        for (Charity charity : charityRepository.findScheduleTargets(userId, preselectedCharityId)) {
            options.add(new ScheduleTargetOption(ScheduleTargetOption.value(ScheduleTargetType.CHARITY, charity.getId()),
                    charity.getName(), ScheduleTargetOption.CHARITIES, false));
        }
        return options;
    }

    // ----- Helpers -----

    public LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), UK);
    }

    // The range the new schedule form's date picker allows
    public LocalDate earliestStart() {
        return today().plusDays(1);
    }

    public LocalDate latestStart() {
        return latestStart(today());
    }

    private static LocalDate latestStart(LocalDate today) {
        return today.plusMonths(MAX_START_MONTHS);
    }

    private void pay(ScheduledDonation schedule) {
        Long userId = schedule.getUser().getId();
        if (schedule.getTargetType() == ScheduleTargetType.PIE) {
            pieService.donateViaPie(userId, schedule.getPie().getId(), schedule.getAmount());
        } else {
            transactionService.donate(userId, schedule.getCharity().getId(), schedule.getAmount());
        }
    }

    private void record(ScheduledDonation schedule, LocalDate due, ScheduleRunOutcome outcome, Integer amountPence) {
        runRepository.save(new ScheduledDonationRun(schedule, due, clock.instant(), outcome, amountPence));
    }

    // Why this schedule can't pay right now, or null if it can
    private static String targetProblem(ScheduledDonation schedule) {
        if (schedule.getTargetType() == ScheduleTargetType.PIE) {
            if (schedule.getPie() == null) {
                return "The pie this paid into was deleted.";
            }
            if (!addsUpTo100(schedule.getPie())) {
                return pieIncompleteMessage(schedule.getPie());
            }
        } else if (schedule.getCharity() == null) {
            return "The charity this paid has left Project Charity.";
        }
        return null;
    }

    private static boolean targetMissing(ScheduledDonation schedule) {
        return schedule.getTargetType() == ScheduleTargetType.PIE ? schedule.getPie() == null : schedule.getCharity() == null;
    }

    private static String pieIncompleteMessage(Pie pie) {
        return "\"" + pie.getName() + "\" no longer adds up to 100%, because a charity in it left. Edit the pie, then resume.";
    }

    private static boolean addsUpTo100(Pie pie) {
        return pie.getSlices().stream().mapToInt(PieSlice::getPercentage).sum() == 100;
    }

    private static int balance(User user) {
        return user.getBalancePence() == null ? 0 : user.getBalancePence();
    }

    private void checkActiveLimit(Long userId) {
        if (scheduleRepository.countByUserIdAndStatus(userId, ScheduleStatus.ACTIVE) >= MAX_ACTIVE_SCHEDULES) {
            throw new InvalidScheduleException("You can have up to " + MAX_ACTIVE_SCHEDULES
                    + " active schedules. Pause or delete one first.");
        }
    }

    private ScheduledDonation ownedForUpdate(Long userId, Long scheduleId) {
        ScheduledDonation schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .orElseThrow(() -> new ScheduleNotFoundException("Schedule not found"));
        if (!schedule.getUser().getId().equals(userId)) {
            throw new ScheduleNotFoundException("Schedule not found");
        }
        return schedule;
    }
}
