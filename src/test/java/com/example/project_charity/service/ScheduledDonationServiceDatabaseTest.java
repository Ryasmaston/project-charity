package com.example.project_charity.service;

import com.example.project_charity.config.ClockConfig;
import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.ScheduleFrequency;
import com.example.project_charity.model.ScheduleRunOutcome;
import com.example.project_charity.model.ScheduleStatus;
import com.example.project_charity.model.ScheduleTargetType;
import com.example.project_charity.model.ScheduledDonation;
import com.example.project_charity.model.ScheduledDonationRun;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.ScheduledDonationRepository;
import com.example.project_charity.repository.UserRepository;
import com.example.project_charity.repository.TransactionRepository;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The parts of scheduled donations that only show up against a real database: the V10 constraints,
// the foreign keys that null out when a pie or charity goes, and money really moving.
// Runs on the project-charity-test database; each test is rolled back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({ScheduledDonationService.class, PieService.class, TransactionService.class, ClockConfig.class})
class ScheduledDonationServiceDatabaseTest {

    @Autowired
    private ScheduledDonationService service;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PieService pieService;

    @Autowired
    private ScheduledDonationRepository scheduleRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TestEntityManager entityManager;

    private User alice;
    private Charity oxfam;
    private Charity shelter;

    @BeforeEach
    void setUp() {
        alice = entityManager.persist(new User(null, "schedule-alice", "schedule-alice@example.com", 1000));
        oxfam = entityManager.persist(new Charity(null, "Schedule Test Oxfam", 0));
        shelter = entityManager.persist(new Charity(null, "Schedule Test Shelter", 0));
    }

    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }

    // Made due today, as if its date had come
    private ScheduledDonation dueToday(ScheduledDonation schedule) {
        schedule.setNextRunOn(service.today());
        scheduleRepository.saveAndFlush(schedule);
        reload();
        return schedule;
    }

    @Test
    void aDueScheduleReallyMovesMoney() {
        ScheduledDonation s = dueToday(service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 150,
                ScheduleFrequency.WEEKLY, service.earliestStart()));

        assertThat(service.dueScheduleIds()).contains(s.getId());
        assertThat(service.runIfDue(s.getId())).isEqualTo(ScheduleRunOutcome.PAID);
        reload();

        assertThat(entityManager.find(User.class, alice.getId()).getBalancePence()).isEqualTo(850);
        assertThat(entityManager.find(Charity.class, oxfam.getId()).getRaisedPence()).isEqualTo(150);
        assertThat(transactionRepository.findByUserIdOrderByCreatedAtDesc(alice.getId())).hasSize(1);
        assertThat(scheduleRepository.findById(s.getId()).orElseThrow().getNextRunOn()).isAfter(service.today());
        assertThat(service.dueScheduleIds()).doesNotContain(s.getId());
    }

    @Test
    void aPieScheduleSplitsTheAmount() {
        Pie pie = pieService.createPie(alice.getId(), "Weekly", List.of(
                new PieSliceRequest(oxfam.getId(), 75), new PieSliceRequest(shelter.getId(), 25)));
        ScheduledDonation s = dueToday(service.create(alice.getId(), ScheduleTargetType.PIE, pie.getId(), 200,
                ScheduleFrequency.MONTHLY, service.earliestStart()));

        service.runIfDue(s.getId());
        reload();

        assertThat(entityManager.find(Charity.class, oxfam.getId()).getRaisedPence()).isEqualTo(150);
        assertThat(entityManager.find(Charity.class, shelter.getId()).getRaisedPence()).isEqualTo(50);
    }

    // The database sets pie_id to null (ON DELETE SET NULL); the schedule pauses at its next payment
    @Test
    void deletingThePiePausesTheSchedule() {
        Pie pie = pieService.createPie(alice.getId(), "Weekly", List.of(new PieSliceRequest(oxfam.getId(), 100)));
        ScheduledDonation s = service.create(alice.getId(), ScheduleTargetType.PIE, pie.getId(), 100,
                ScheduleFrequency.WEEKLY, service.earliestStart());
        reload();

        pieService.deletePie(alice.getId(), pie.getId());
        reload();
        ScheduledDonation afterDelete = scheduleRepository.findById(s.getId()).orElseThrow();
        assertThat(afterDelete.getPie()).isNull();

        dueToday(afterDelete);
        assertThat(service.runIfDue(s.getId())).isEqualTo(ScheduleRunOutcome.PAUSED_TARGET_GONE);
        reload();

        ScheduledDonation paused = scheduleRepository.findById(s.getId()).orElseThrow();
        assertThat(paused.getStatus()).isEqualTo(ScheduleStatus.PAUSED);
        assertThat(entityManager.find(User.class, alice.getId()).getBalancePence()).isEqualTo(1000);
    }

    // UNIQUE (schedule_id, due_on): the database's own guard against paying a date twice
    @Test
    void aDueDateCanOnlyBeRecordedOnce() {
        ScheduledDonation s = service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 100,
                ScheduleFrequency.WEEKLY, service.earliestStart());
        entityManager.persistAndFlush(new ScheduledDonationRun(s, s.getNextRunOn(), Instant.now(), ScheduleRunOutcome.PAID, 100));

        assertThatThrownBy(() -> entityManager.persistAndFlush(
                new ScheduledDonationRun(s, s.getNextRunOn(), Instant.now(), ScheduleRunOutcome.PAID, 100)))
                .isInstanceOf(PersistenceException.class);
    }

    // Days 29 to 31 are allowed (CHECK in V10); shorter months pay on their last day
    @Test
    void aMonthlyScheduleCanBeOnThe31st() {
        java.time.LocalDate the31st = java.time.YearMonth.from(service.today()).plusMonths(1).atEndOfMonth();
        while (the31st.getDayOfMonth() != 31) {
            the31st = java.time.YearMonth.from(the31st).plusMonths(1).atEndOfMonth();
        }
        ScheduledDonation s = service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 100,
                ScheduleFrequency.MONTHLY, the31st);
        reload();

        assertThat(scheduleRepository.findById(s.getId()).orElseThrow().getDayOfMonth()).isEqualTo(31);
    }

    // Weekly needs a weekday and no day of the month (CHECK in V10)
    @Test
    void theDatabaseRejectsAMismatchedDay() {
        ScheduledDonation s = service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 100,
                ScheduleFrequency.WEEKLY, service.earliestStart());
        entityManager.flush();
        s.setDayOfMonth(5);

        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(PersistenceException.class);
    }

    @Test
    void summariesShowRecentRunsNewestFirst() {
        ScheduledDonation s = dueToday(service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 100,
                ScheduleFrequency.WEEKLY, service.earliestStart()));
        service.runIfDue(s.getId());
        service.payNow(alice.getId(), s.getId());
        reload();

        List<ScheduleSummary> summaries = service.summariesFor(alice.getId());

        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).targetName()).isEqualTo("Schedule Test Oxfam");
        assertThat(summaries.get(0).recentRuns()).extracting(ScheduleSummary.Run::outcome)
                .containsExactly(ScheduleRunOutcome.PAID, ScheduleRunOutcome.PAID);
        assertThat(summaries.get(0).recentRuns().get(0).dueOn())
                .as("the Pay now run, for the later date, comes first")
                .isAfter(summaries.get(0).recentRuns().get(1).dueOn());
    }

    // charities holds every registered charity, so the form only lists ones the user has a link to
    @Test
    void targetOptionsListOnlyCharitiesTheUserDonatedToHasInAPieOrAskedFor() {
        Charity inPie = entityManager.persist(new Charity(null, "Schedule Test In Pie", 0));
        Charity asked = entityManager.persist(new Charity(null, "Schedule Test Asked For", 0));
        entityManager.persist(new Charity(null, "Schedule Test Unrelated", 0));
        pieService.createPie(alice.getId(), "Targets pie", List.of(new PieSliceRequest(inPie.getId(), 100)));
        // a donation to Oxfam, through a schedule
        ScheduledDonation toOxfam = dueToday(service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 10,
                ScheduleFrequency.WEEKLY, service.earliestStart()));
        service.runIfDue(toOxfam.getId());
        reload();

        assertThat(service.targetOptions(alice.getId(), asked.getId()))
                .filteredOn(o -> o.group().equals(ScheduleTargetOption.CHARITIES))
                .extracting(ScheduleTargetOption::label)
                .containsExactly("Schedule Test Asked For", "Schedule Test In Pie", "Schedule Test Oxfam");
    }

    // Needed for Silver and up: recorded once, and kept after the schedule is deleted
    @Test
    void settingUpAScheduleRecordsTheMilestoneOnceAndDeletingKeepsIt() {
        ScheduledDonation s = service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 150,
                ScheduleFrequency.WEEKLY, service.earliestStart());
        service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 200,
                ScheduleFrequency.MONTHLY, service.earliestStart());
        service.delete(alice.getId(), s.getId());

        assertThat(userRepository.milestoneNames(alice.getId())).containsExactly("SET_UP_SCHEDULE");
    }

    @Test
    void anInvalidScheduleRecordsNothing() {
        assertThatThrownBy(() -> service.create(alice.getId(), ScheduleTargetType.CHARITY, oxfam.getId(), 0,
                ScheduleFrequency.WEEKLY, service.earliestStart()));

        assertThat(userRepository.milestoneNames(alice.getId())).isEmpty();
    }
}
