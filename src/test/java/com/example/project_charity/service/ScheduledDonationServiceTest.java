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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduledDonationServiceTest {

    // Wednesday 9 December 2026, 10am (the UK is on UTC in December)
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static final LocalDate MON_14_DEC = LocalDate.of(2026, 12, 14);
    private static final int MONDAY = 1;

    @Mock private ScheduledDonationRepository scheduleRepository;
    @Mock private ScheduledDonationRunRepository runRepository;
    @Mock private UserRepository userRepository;
    @Mock private CharityRepository charityRepository;
    @Mock private PieRepository pieRepository;
    @Mock private TransactionService transactionService;
    @Mock private PieService pieService;

    private ScheduledDonationService service;

    private User alice;
    private Charity oxfam;

    @BeforeEach
    void setUp() {
        service = new ScheduledDonationService(scheduleRepository, runRepository, userRepository, charityRepository,
                pieRepository, transactionService, pieService, Clock.fixed(NOW, ZoneOffset.UTC));
        alice = new User(1L, "auth0|alice", "alice", "alice@example.com", 1000);
        oxfam = new Charity(null, "Oxfam", 0);
        oxfam.setId(3L);
    }

    private Pie pie(long id, int... percentages) {
        Pie pie = new Pie();
        pie.setId(id);
        pie.setUser(alice);
        pie.setName("Monthly giving");
        for (int p : percentages) {
            PieSlice slice = new PieSlice();
            slice.setPercentage(p);
            pie.getSlices().add(slice);
        }
        return pie;
    }

    private ScheduledDonation schedule(long id, LocalDate nextRunOn) {
        ScheduledDonation s = new ScheduledDonation();
        s.setId(id);
        s.setUser(alice);
        s.setTargetType(ScheduleTargetType.CHARITY);
        s.setCharity(oxfam);
        s.setAmount(100);
        s.setFrequency(ScheduleFrequency.WEEKLY);
        s.setDayOfWeek(MONDAY);
        s.setNextRunOn(nextRunOn);
        s.setStatus(ScheduleStatus.ACTIVE);
        s.setCreatedAt(NOW);
        return s;
    }

    private ScheduledDonationRun savedRun() {
        ArgumentCaptor<ScheduledDonationRun> run = ArgumentCaptor.forClass(ScheduledDonationRun.class);
        verify(runRepository).save(run.capture());
        return run.getValue();
    }

    // ----- create -----

    @Test
    void createsAWeeklyScheduleFromTheChosenFirstDate() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(charityRepository.findById(3L)).thenReturn(Optional.of(oxfam));
        when(scheduleRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        ScheduledDonation created = service.create(1L, ScheduleTargetType.CHARITY, 3L, 250,
                ScheduleFrequency.WEEKLY, MON_14_DEC);

        assertThat(created.getCharity()).isSameAs(oxfam);
        assertThat(created.getPie()).isNull();
        assertThat(created.getAmount()).isEqualTo(250);
        assertThat(created.getNextRunOn()).isEqualTo(MON_14_DEC);
        assertThat(created.getDayOfWeek()).as("Monday, from the date").isEqualTo(MONDAY);
        assertThat(created.getDayOfMonth()).isNull();
        assertThat(created.getStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(created.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void createsAMonthlyScheduleThroughAPieOnTheChosenDayOfTheMonth() {
        Pie pie = pie(5L, 60, 40);
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pie));
        when(scheduleRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        ScheduledDonation created = service.create(1L, ScheduleTargetType.PIE, 5L, 100,
                ScheduleFrequency.MONTHLY, LocalDate.of(2026, 12, 31));

        assertThat(created.getPie()).isSameAs(pie);
        assertThat(created.getNextRunOn()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(created.getDayOfMonth()).as("any day up to the 31st").isEqualTo(31);
        assertThat(created.getDayOfWeek()).isNull();
    }

    @Test
    void theFirstPaymentMustBeFromTomorrowToAYearAhead() {
        for (LocalDate start : new LocalDate[]{null, TODAY, TODAY.minusDays(1), TODAY.plusMonths(12).plusDays(1)}) {
            assertThatThrownBy(() -> service.create(1L, ScheduleTargetType.CHARITY, 3L, 100, ScheduleFrequency.WEEKLY, start))
                    .isInstanceOf(InvalidScheduleException.class)
                    .hasMessage("Choose a first payment date from tomorrow to 12 months ahead");
        }
        assertThat(service.earliestStart()).isEqualTo(TODAY.plusDays(1));
        assertThat(service.latestStart()).isEqualTo(LocalDate.of(2027, 12, 9));
    }

    @Test
    void theEdgesOfTheStartRangeAreAllowed() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(charityRepository.findById(3L)).thenReturn(Optional.of(oxfam));
        when(scheduleRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        assertThat(service.create(1L, ScheduleTargetType.CHARITY, 3L, 100, ScheduleFrequency.WEEKLY, service.earliestStart())
                .getNextRunOn()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(service.create(1L, ScheduleTargetType.CHARITY, 3L, 100, ScheduleFrequency.WEEKLY, service.latestStart())
                .getNextRunOn()).isEqualTo(LocalDate.of(2027, 12, 9));
    }

    @Test
    void rejectsAmountsOutOfRange() {
        for (Integer amount : new Integer[]{null, 0, -5, ScheduledDonationService.MAX_AMOUNT + 1}) {
            assertThatThrownBy(() -> service.create(1L, ScheduleTargetType.CHARITY, 3L, amount,
                    ScheduleFrequency.WEEKLY, MON_14_DEC))
                    .isInstanceOf(InvalidScheduleException.class)
                    .hasMessage("Enter a whole number of points from 1 to 10000");
        }
        verify(scheduleRepository, never()).save(any());
    }

    @Test
    void needsAFrequency() {
        assertThatThrownBy(() -> service.create(1L, ScheduleTargetType.CHARITY, 3L, 100, null, MON_14_DEC))
                .isInstanceOf(InvalidScheduleException.class).hasMessage("Choose how often to donate");
    }

    @Test
    void cannotScheduleSomeoneElsesPie() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(pieRepository.findByIdAndUserId(9L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(1L, ScheduleTargetType.PIE, 9L, 100, ScheduleFrequency.WEEKLY, MON_14_DEC))
                .isInstanceOf(InvalidScheduleException.class).hasMessage("Choose one of your pies");
    }

    @Test
    void cannotScheduleAPieThatNoLongerAddsUpTo100() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(pieRepository.findByIdAndUserId(5L, 1L)).thenReturn(Optional.of(pie(5L, 60)));

        assertThatThrownBy(() -> service.create(1L, ScheduleTargetType.PIE, 5L, 100, ScheduleFrequency.WEEKLY, MON_14_DEC))
                .isInstanceOf(InvalidScheduleException.class).hasMessageContaining("no longer adds up to 100%");
    }

    @Test
    void cannotScheduleAnUnknownCharity() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(1L, ScheduleTargetType.CHARITY, 99L, 100, ScheduleFrequency.WEEKLY, MON_14_DEC))
                .isInstanceOf(InvalidScheduleException.class).hasMessage("Choose a charity");
    }

    @Test
    void limitsActiveSchedules() {
        when(scheduleRepository.countByUserIdAndStatus(1L, ScheduleStatus.ACTIVE))
                .thenReturn((long) ScheduledDonationService.MAX_ACTIVE_SCHEDULES);

        assertThatThrownBy(() -> service.create(1L, ScheduleTargetType.CHARITY, 3L, 100, ScheduleFrequency.WEEKLY, MON_14_DEC))
                .isInstanceOf(InvalidScheduleException.class).hasMessageContaining("up to 10 active schedules");
    }

    // A monthly schedule on the 31st pays on 31 Dec, then on the last day of February
    @Test
    void aMonthlyScheduleOnThe31stMovesToTheLastDayOfFebruary() {
        ScheduledDonation s = schedule(7L, LocalDate.of(2027, 1, 31));
        s.setFrequency(ScheduleFrequency.MONTHLY);
        s.setDayOfWeek(null);
        s.setDayOfMonth(31);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThat(service.payNow(1L, 7L)).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    // ----- runIfDue (the hourly job) -----

    @Test
    void paysADueScheduleAndMovesItOn() {
        ScheduledDonation s = schedule(7L, TODAY);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThat(service.runIfDue(7L)).isEqualTo(ScheduleRunOutcome.PAID);

        verify(transactionService).donate(1L, 3L, 100);
        ScheduledDonationRun run = savedRun();
        assertThat(run.getOutcome()).isEqualTo(ScheduleRunOutcome.PAID);
        assertThat(run.getDueOn()).isEqualTo(TODAY);
        assertThat(run.getPointsAmount()).isEqualTo(100);
        assertThat(run.getRanAt()).isEqualTo(NOW);
        assertThat(s.getNextRunOn()).isEqualTo(LocalDate.of(2026, 12, 16));
    }

    @Test
    void paysThroughAPie() {
        ScheduledDonation s = schedule(7L, TODAY);
        s.setTargetType(ScheduleTargetType.PIE);
        s.setCharity(null);
        s.setPie(pie(5L, 50, 50));
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThat(service.runIfDue(7L)).isEqualTo(ScheduleRunOutcome.PAID);

        verify(pieService).donateViaPie(1L, 5L, 100);
        verify(transactionService, never()).donate(anyLong(), anyLong(), anyInt());
    }

    @Test
    void skipsWhenThereAreNotEnoughPointsAndCarriesOn() {
        alice.setPoints(99);
        ScheduledDonation s = schedule(7L, TODAY);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThat(service.runIfDue(7L)).isEqualTo(ScheduleRunOutcome.SKIPPED_NOT_ENOUGH_POINTS);

        verify(transactionService, never()).donate(anyLong(), anyLong(), anyInt());
        assertThat(savedRun().getPointsAmount()).isNull();
        assertThat(s.getStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(s.getNextRunOn()).isEqualTo(LocalDate.of(2026, 12, 16));
    }

    @Test
    void pausesWhenTheCharityHasLeft() {
        ScheduledDonation s = schedule(7L, TODAY);
        s.setCharity(null);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThat(service.runIfDue(7L)).isEqualTo(ScheduleRunOutcome.PAUSED_TARGET_GONE);

        assertThat(s.getStatus()).isEqualTo(ScheduleStatus.PAUSED);
        assertThat(s.getPausedReason()).isEqualTo("The charity this paid has left Project Charity.");
        assertThat(savedRun().getOutcome()).isEqualTo(ScheduleRunOutcome.PAUSED_TARGET_GONE);
        verify(transactionService, never()).donate(anyLong(), anyLong(), anyInt());
    }

    @Test
    void pausesWhenThePieNoLongerAddsUpTo100() {
        ScheduledDonation s = schedule(7L, TODAY);
        s.setTargetType(ScheduleTargetType.PIE);
        s.setCharity(null);
        s.setPie(pie(5L, 70));
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThat(service.runIfDue(7L)).isEqualTo(ScheduleRunOutcome.PAUSED_PIE_INCOMPLETE);

        assertThat(s.getStatus()).isEqualTo(ScheduleStatus.PAUSED);
        assertThat(s.getPausedReason()).contains("no longer adds up to 100%");
        verify(pieService, never()).donateViaPie(anyLong(), anyLong(), anyInt());
    }

    @Test
    void pausesWhenThePieWasDeleted() {
        ScheduledDonation s = schedule(7L, TODAY);
        s.setTargetType(ScheduleTargetType.PIE);
        s.setCharity(null);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThat(service.runIfDue(7L)).isEqualTo(ScheduleRunOutcome.PAUSED_TARGET_GONE);
        assertThat(s.getPausedReason()).isEqualTo("The pie this paid into was deleted.");
    }

    // The app was down for three weeks: one payment, for the earliest missed date, then on to the next date after today
    @Test
    void aLongOverdueSchedulePaysOnceNotABacklog() {
        ScheduledDonation s = schedule(7L, LocalDate.of(2026, 11, 16));
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        service.runIfDue(7L);

        verify(transactionService).donate(1L, 3L, 100);
        assertThat(savedRun().getDueOn()).isEqualTo(LocalDate.of(2026, 11, 16));
        assertThat(s.getNextRunOn()).isEqualTo(MON_14_DEC);
    }

    // e.g. "Pay now" ran first and moved it on, or the user paused it, while the job was working through its list
    @Test
    void doesNothingIfNoLongerDue() {
        ScheduledDonation future = schedule(7L, MON_14_DEC);
        ScheduledDonation paused = schedule(8L, TODAY);
        paused.setStatus(ScheduleStatus.PAUSED);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(future));
        when(scheduleRepository.findByIdForUpdate(8L)).thenReturn(Optional.of(paused));
        when(scheduleRepository.findByIdForUpdate(9L)).thenReturn(Optional.empty());

        assertThat(service.runIfDue(7L)).isNull();
        assertThat(service.runIfDue(8L)).isNull();
        assertThat(service.runIfDue(9L)).isNull();

        verify(runRepository, never()).save(any());
        verify(transactionService, never()).donate(anyLong(), anyLong(), anyInt());
    }

    // ----- payNow -----

    @Test
    void payNowPaysTheNextPaymentEarlyAndMovesOnPastIt() {
        ScheduledDonation s = schedule(7L, MON_14_DEC);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        LocalDate next = service.payNow(1L, 7L);

        verify(transactionService).donate(1L, 3L, 100);
        assertThat(savedRun().getDueOn()).as("recorded against the date it replaces").isEqualTo(MON_14_DEC);
        assertThat(next).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(s.getNextRunOn()).isEqualTo(next);
    }

    @Test
    void payNowOnAnOverdueScheduleMovesOnPastToday() {
        ScheduledDonation s = schedule(7L, LocalDate.of(2026, 11, 30));
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThat(service.payNow(1L, 7L)).isEqualTo(MON_14_DEC);
    }

    @Test
    void payNowChangesNothingWithoutEnoughPoints() {
        alice.setPoints(50);
        ScheduledDonation s = schedule(7L, MON_14_DEC);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThatThrownBy(() -> service.payNow(1L, 7L)).isInstanceOf(InsufficientPointsException.class);

        verify(runRepository, never()).save(any());
        assertThat(s.getNextRunOn()).isEqualTo(MON_14_DEC);
    }

    @Test
    void payNowNeedsAnActiveScheduleWithATarget() {
        ScheduledDonation paused = schedule(7L, MON_14_DEC);
        paused.setStatus(ScheduleStatus.PAUSED);
        ScheduledDonation gone = schedule(8L, MON_14_DEC);
        gone.setCharity(null);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(paused));
        when(scheduleRepository.findByIdForUpdate(8L)).thenReturn(Optional.of(gone));

        assertThatThrownBy(() -> service.payNow(1L, 7L)).isInstanceOf(InvalidScheduleException.class)
                .hasMessage("Resume this schedule before paying it");
        assertThatThrownBy(() -> service.payNow(1L, 8L)).isInstanceOf(InvalidScheduleException.class)
                .hasMessage("The charity this paid has left Project Charity.");
        verify(runRepository, never()).save(any());
    }

    @Test
    void cannotTouchSomeoneElsesSchedule() {
        User bob = new User(2L, "auth0|bob", "bob", "bob@example.com", 1000);
        ScheduledDonation bobs = schedule(7L, MON_14_DEC);
        bobs.setUser(bob);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(bobs));

        assertThatThrownBy(() -> service.payNow(1L, 7L)).isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> service.pause(1L, 7L)).isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> service.delete(1L, 7L)).isInstanceOf(ScheduleNotFoundException.class);
        verify(scheduleRepository, never()).delete(any());
    }

    // ----- pause and resume -----

    @Test
    void pauseAndResume() {
        ScheduledDonation s = schedule(7L, LocalDate.of(2026, 11, 30));
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        service.pause(1L, 7L);
        assertThat(s.getStatus()).isEqualTo(ScheduleStatus.PAUSED);

        LocalDate next = service.resume(1L, 7L);
        assertThat(s.getStatus()).isEqualTo(ScheduleStatus.ACTIVE);
        assertThat(next).as("nothing is paid for the paused time").isEqualTo(MON_14_DEC);
    }

    // Paid 14 Dec early with Pay now, paused, then resumed before the 14th: the 14th mustn't be paid again
    @Test
    void resumeSkipsADateAlreadyPaidEarly() {
        ScheduledDonation s = schedule(7L, LocalDate.of(2026, 12, 21));
        s.setStatus(ScheduleStatus.PAUSED);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));
        when(runRepository.existsByScheduleIdAndDueOn(7L, MON_14_DEC)).thenReturn(true);

        assertThat(service.resume(1L, 7L)).isEqualTo(LocalDate.of(2026, 12, 21));
    }

    @Test
    void cannotResumeWhenTheTargetHasGone() {
        ScheduledDonation s = schedule(7L, TODAY);
        s.setStatus(ScheduleStatus.PAUSED);
        s.setCharity(null);
        when(scheduleRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(s));

        assertThatThrownBy(() -> service.resume(1L, 7L)).isInstanceOf(InvalidScheduleException.class)
                .hasMessageContaining("Delete this schedule and set up a new one");
        assertThat(s.getStatus()).isEqualTo(ScheduleStatus.PAUSED);
    }

    // ----- target options -----

    @Test
    void targetOptionsListPiesThenCharitiesAndDisableIncompletePies() {
        Pie good = pie(5L, 100);
        Pie broken = pie(6L, 40);
        broken.setName("Old pie");
        when(pieService.piesFor(1L)).thenReturn(List.of(good, broken));
        when(charityRepository.findAll(any(org.springframework.data.domain.Sort.class))).thenReturn(List.of(oxfam));

        assertThat(service.targetOptions(1L)).containsExactly(
                new ScheduleTargetOption("pie:5", "Monthly giving", ScheduleTargetOption.PIES, false),
                new ScheduleTargetOption("pie:6", "Old pie (needs updating)", ScheduleTargetOption.PIES, true),
                new ScheduleTargetOption("charity:3", "Oxfam", ScheduleTargetOption.CHARITIES, false));
    }
}
