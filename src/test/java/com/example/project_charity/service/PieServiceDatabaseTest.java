package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.TransactionRepository;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Checks the parts of PieService that only show up against a real database:
// the unique-constraint flush on update, the cascades, and that donations really move money.
// Runs on the project-charity-test database; each test is rolled back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({PieService.class, TransactionService.class})
class PieServiceDatabaseTest {

    @Autowired
    private PieService pieService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TestEntityManager entityManager;

    private User alice;
    private Charity oxfam;
    private Charity shelter;

    @BeforeEach
    void setUp() {
        alice = entityManager.persist(new User(null, "pie-alice", "pie-alice@example.com", 1000));
        oxfam = entityManager.persist(new Charity(null, "Pie Test Oxfam", 0));
        shelter = entityManager.persist(new Charity(null, "Pie Test Shelter", 0));
    }

    @Test
    void createdPieCanBeReadBack() {
        Pie created = pieService.createPie(alice.getId(), "Monthly", List.of(
                new PieSliceRequest(oxfam.getId(), 60), new PieSliceRequest(shelter.getId(), 40)));
        reload();

        Pie found = pieService.getPie(alice.getId(), created.getId());

        assertThat(found.getName()).isEqualTo("Monthly");
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getSlices()).extracting(s -> s.getCharity().getName())
                .containsExactly("Pie Test Oxfam", "Pie Test Shelter");
    }

    @Test
    void updateCanKeepACharityThatWasAlreadyInThePie() {
        // Without the flush in updatePie this breaks UNIQUE (pie_id, charity_id)
        Pie pie = pieService.createPie(alice.getId(), "Monthly", List.of(new PieSliceRequest(oxfam.getId(), 100)));
        reload();

        pieService.updatePie(alice.getId(), pie.getId(), "Monthly", List.of(
                new PieSliceRequest(oxfam.getId(), 50), new PieSliceRequest(shelter.getId(), 50)));
        reload();

        assertThat(pieService.getPie(alice.getId(), pie.getId()).getSlices())
                .extracting(PieSlice::getPercentage).containsExactly(50, 50);
    }

    @Test
    void donateViaPieMovesMoneyAndRecordsEachDonation() {
        Pie pie = pieService.createPie(alice.getId(), "Monthly", List.of(
                new PieSliceRequest(oxfam.getId(), 60), new PieSliceRequest(shelter.getId(), 40)));
        reload();

        pieService.donateViaPie(alice.getId(), pie.getId(), 100);
        reload();

        assertThat(entityManager.find(User.class, alice.getId()).getBalancePence()).isEqualTo(900);
        assertThat(entityManager.find(Charity.class, oxfam.getId()).getRaisedPence()).isEqualTo(60);
        assertThat(entityManager.find(Charity.class, shelter.getId()).getRaisedPence()).isEqualTo(40);
        assertThat(transactionRepository.findByUserIdOrderByCreatedAtDesc(alice.getId())).hasSize(2);
    }

    @Test
    void donateViaPieWithTooFewFundsChangesNothing() {
        Pie pie = pieService.createPie(alice.getId(), "Monthly", List.of(new PieSliceRequest(oxfam.getId(), 100)));
        reload();

        assertThatThrownBy(() -> pieService.donateViaPie(alice.getId(), pie.getId(), 5000))
                .isInstanceOf(InsufficientFundsException.class);
        reload();

        assertThat(entityManager.find(User.class, alice.getId()).getBalancePence()).isEqualTo(1000);
        assertThat(transactionRepository.findByUserIdOrderByCreatedAtDesc(alice.getId())).isEmpty();
    }

    @Test
    void deletingACharityRemovesItsSliceAndThePieMustBeUpdated() {
        Pie pie = pieService.createPie(alice.getId(), "Monthly", List.of(
                new PieSliceRequest(oxfam.getId(), 70), new PieSliceRequest(shelter.getId(), 30)));
        reload();

        entityManager.getEntityManager().createNativeQuery("DELETE FROM charities WHERE id = ?")
                .setParameter(1, shelter.getId())
                .executeUpdate();
        reload();

        assertThat(pieService.getPie(alice.getId(), pie.getId()).getSlices()).hasSize(1);
        assertThatThrownBy(() -> pieService.donateViaPie(alice.getId(), pie.getId(), 100))
                .isInstanceOf(InvalidPieException.class);
    }

    @Test
    void deletePieRemovesItsSlices() {
        Pie pie = pieService.createPie(alice.getId(), "Monthly", List.of(new PieSliceRequest(oxfam.getId(), 100)));
        reload();

        pieService.deletePie(alice.getId(), pie.getId());
        reload();

        Number slicesLeft = (Number) entityManager.getEntityManager()
                .createNativeQuery("SELECT count(*) FROM pie_slices WHERE pie_id = ?")
                .setParameter(1, pie.getId())
                .getSingleResult();
        assertThat(slicesLeft.intValue()).isZero();
        assertThat(pieService.piesFor(alice.getId())).isEmpty();
    }

    // --- sharing ---

    @Test
    void publicListsShowOnlyPublicPiesThatStillAddUpTo100() {
        User bob = entityManager.persist(new User(null, "pie-bob", "pie-bob@example.com", 1000));
        Pie popular = share(alice, "Popular");
        Pie newest = share(alice, "Newest");
        pieService.createPie(alice.getId(), "Private", List.of(new PieSliceRequest(oxfam.getId(), 100)));
        Pie broken = pieService.createPie(alice.getId(), "Broken", List.of(
                new PieSliceRequest(oxfam.getId(), 70), new PieSliceRequest(shelter.getId(), 30)),
                PieVisibility.PUBLIC, null);
        pieService.createPie(bob.getId(), "Bob's copy", List.of(new PieSliceRequest(oxfam.getId(), 100)),
                PieVisibility.PRIVATE, popular.getId());
        reload();
        entityManager.getEntityManager().createNativeQuery("DELETE FROM pie_slices WHERE pie_id = ? AND charity_id = ?")
                .setParameter(1, broken.getId()).setParameter(2, shelter.getId()).executeUpdate();
        reload();

        List<Long> mine = List.of(popular.getId(), newest.getId());
        assertThat(pieService.publicPies(PublicPieSort.POPULAR, 50)).extracting(Pie::getId)
                .filteredOn(mine::contains).containsExactly(popular.getId(), newest.getId());
        assertThat(pieService.publicPies(PublicPieSort.NEW, 50)).extracting(Pie::getId)
                .filteredOn(mine::contains).containsExactly(newest.getId(), popular.getId());
        assertThat(pieService.publicPies(PublicPieSort.NEW, 50)).extracting(Pie::getName)
                .doesNotContain("Private", "Broken", "Bob's copy");
        assertThat(pieService.copyCounts(mine)).containsEntry(popular.getId(), 1L).containsEntry(newest.getId(), 0L);
    }

    @Test
    void deletingTheOriginalKeepsItsCopies() {
        User bob = entityManager.persist(new User(null, "pie-bob", "pie-bob@example.com", 1000));
        Pie original = share(alice, "Monthly");
        Pie copy = pieService.createPie(bob.getId(), "Monthly", List.of(new PieSliceRequest(oxfam.getId(), 100)),
                PieVisibility.PRIVATE, original.getId());
        reload();

        pieService.deletePie(alice.getId(), original.getId());
        reload();

        Pie kept = pieService.getPie(bob.getId(), copy.getId());
        assertThat(kept.getCopiedFromPieId()).isNull();
        assertThat(kept.getSlices()).hasSize(1);
    }

    @Test
    void aPieMadePrivateCanNoLongerBeSeenOrCopied() {
        User bob = entityManager.persist(new User(null, "pie-bob", "pie-bob@example.com", 1000));
        Pie pie = share(alice, "Monthly");
        pieService.updatePie(alice.getId(), pie.getId(), "Monthly", List.of(new PieSliceRequest(oxfam.getId(), 100)),
                PieVisibility.PRIVATE);
        reload();

        assertThatThrownBy(() -> pieService.getPublicPie(pie.getId())).isInstanceOf(PieNotFoundException.class);
        assertThatThrownBy(() -> pieService.createPie(bob.getId(), "Copy",
                List.of(new PieSliceRequest(oxfam.getId(), 100)), PieVisibility.PRIVATE, pie.getId()))
                .isInstanceOf(PieNotFoundException.class);
    }

    // ----- Curated pies (db/migration/R__curated_pies.sql, applied to the test database by Flyway) -----

    // Every curated pie in the file is there: Project Charity's own (no owner), public, with a cause or who it helps,
    // a description, and adding up to 100% (so every charity number in the file was found)
    @Test
    void theCuratedPiesInTheFileAreAllThere() {
        List<Pie> curated = pieService.curatedPies();

        assertThat(curated).extracting(Pie::getCuratedKey).containsExactly(
                "animals", "environment", "health", "mental-health", "poverty", "housing", "overseas-aid",
                "education", "human-rights", "forces", "disability", "arts", "children", "later-life");
        assertThat(curated).allSatisfy(pie -> {
            assertThat(pie.getUser()).isNull();
            assertThat(pie.getVisibility()).isEqualTo(PieVisibility.PUBLIC);
            assertThat(pie.getCategory() != null || pie.getBeneficiary() != null).as(pie.getCuratedKey()).isTrue();
            assertThat(pie.getDescription()).isNotBlank();
            assertThat(pie.getSlices().stream().mapToInt(PieSlice::getPercentage).sum()).as(pie.getCuratedKey()).isEqualTo(100);
        });
        Number slices = (Number) entityManager.getEntityManager().createNativeQuery(
                "SELECT COUNT(*) FROM pie_slices s JOIN pies p ON p.id = s.pie_id WHERE p.curated_key IS NOT NULL")
                .getSingleResult();
        assertThat(slices.intValue()).isEqualTo(48);   // every row in the file's slice list
    }

    // Popular and New are pies users shared
    @Test
    void curatedPiesAreNotInPopularOrNew() {
        assertThat(pieService.publicPies(PublicPieSort.POPULAR, 50)).allSatisfy(pie -> assertThat(pie.getUser()).isNotNull());
        assertThat(pieService.publicPies(PublicPieSort.NEW, 50)).allSatisfy(pie -> assertThat(pie.getCuratedKey()).isNull());
    }

    // A curated pie has no owner, so anyone can copy it, and the copy counts
    @Test
    void anyoneCanCopyACuratedPie() {
        Pie animals = pieService.curatedPies().getFirst();
        List<PieSliceRequest> slices = animals.getSlices().stream()
                .map(s -> new PieSliceRequest(s.getCharity().getId(), s.getPercentage())).toList();

        Pie copy = pieService.createPie(alice.getId(), "My animals", slices, PieVisibility.PRIVATE, animals.getId());
        reload();

        assertThat(pieService.getPie(alice.getId(), copy.getId()).getCopiedFromPieId()).isEqualTo(animals.getId());
        assertThat(pieService.copyCounts(List.of(animals.getId()))).containsEntry(animals.getId(), 1L);
    }

    // Running the file again (as Flyway does when it changes) updates the pies in place: same ids, so share links
    // and copies keep pointing at them
    @Test
    void rerunningTheListKeepsThePiesAndTheirCopies() throws Exception {
        List<Long> before = pieService.curatedPies().stream().map(Pie::getId).toList();
        Pie animals = pieService.curatedPies().getFirst();
        Pie copy = pieService.createPie(alice.getId(), "My animals",
                List.of(new PieSliceRequest(oxfam.getId(), 100)), PieVisibility.PRIVATE, animals.getId());
        reload();

        String sql = new String(getClass().getResourceAsStream("/db/migration/R__curated_pies.sql").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        entityManager.getEntityManager().unwrap(org.hibernate.Session.class)
                .doWork(connection -> connection.createStatement().execute(sql));
        reload();

        assertThat(pieService.curatedPies()).extracting(Pie::getId).containsExactlyElementsOf(before);
        assertThat(pieService.getPie(alice.getId(), copy.getId()).getCopiedFromPieId()).isEqualTo(animals.getId());
    }

    private Pie share(User owner, String name) {
        Pie pie = pieService.createPie(owner.getId(), name, List.of(new PieSliceRequest(oxfam.getId(), 100)),
                PieVisibility.PUBLIC, null);
        reload();
        return pie;
    }

    // Write pending changes to the database and forget cached entities, so the next read really hits Postgres
    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }

    // The Getting started step: recorded once, and kept after the pie is deleted
    @Test
    void creatingAPieRecordsTheMilestoneOnceAndDeletingKeepsIt() {
        Pie first = pieService.createPie(alice.getId(), "First", List.of(new PieSliceRequest(oxfam.getId(), 100)));
        pieService.createPie(alice.getId(), "Second", List.of(new PieSliceRequest(oxfam.getId(), 100)));
        pieService.deletePie(alice.getId(), first.getId());

        assertThat(userRepository.milestoneNames(alice.getId())).containsExactly("MADE_PIE");
    }

    @Test
    void aPieThatFailsToSaveRecordsNothing() {
        assertThatThrownBy(() -> pieService.createPie(alice.getId(), "  ", List.of(new PieSliceRequest(oxfam.getId(), 100))));

        assertThat(userRepository.milestoneNames(alice.getId())).isEmpty();
    }
}
