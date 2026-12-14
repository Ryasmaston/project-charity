package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.SavedCharity;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.SavedCharityRepository;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Saved charities against a real database: the unique constraint, ordering and cascades.
// Runs on the project-charity-test database; each test is rolled back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(SavedCharityService.class)
class SavedCharityServiceDatabaseTest {

    @Autowired
    private SavedCharityService savedCharityService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SavedCharityRepository savedCharityRepository;

    @Autowired
    private TestEntityManager entityManager;

    private User alice;
    private Charity oxfam;
    private Charity shelter;

    @BeforeEach
    void setUp() {
        alice = entityManager.persist(new User(null, "saved-alice", "saved-alice@example.com", 0));
        oxfam = entityManager.persist(new Charity(null, "Saved Test Oxfam", 0));
        shelter = entityManager.persist(new Charity(null, "Saved Test Shelter", 0));
    }

    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void savedCharitiesAreListedNewestFirst() {
        SavedCharity older = new SavedCharity(alice, oxfam);
        older.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        entityManager.persist(older);
        savedCharityService.save(alice.getId(), shelter.getId());
        reload();

        assertThat(savedCharityService.savedCharities(alice.getId()))
                .extracting(Charity::getName)
                .containsExactly("Saved Test Shelter", "Saved Test Oxfam");
        assertThat(savedCharityService.isSaved(alice.getId(), oxfam.getId())).isTrue();
    }

    @Test
    void savingTwiceKeepsOneSave() {
        savedCharityService.save(alice.getId(), oxfam.getId());
        reload();
        savedCharityService.save(alice.getId(), oxfam.getId());
        reload();

        assertThat(savedCharityService.savedCharities(alice.getId())).hasSize(1);
    }

    @Test
    void unsaveRemovesOnlyThatCharity() {
        savedCharityService.save(alice.getId(), oxfam.getId());
        savedCharityService.save(alice.getId(), shelter.getId());
        reload();

        savedCharityService.unsave(alice.getId(), oxfam.getId());
        // Unsaving something that isn't saved does nothing
        savedCharityService.unsave(alice.getId(), oxfam.getId());
        reload();

        assertThat(savedCharityService.isSaved(alice.getId(), oxfam.getId())).isFalse();
        assertThat(savedCharityService.savedCharities(alice.getId()))
                .extracting(Charity::getName).containsExactly("Saved Test Shelter");
    }

    @Test
    void savesAreOnlyForTheirOwnUser() {
        User bob = entityManager.persist(new User(null, "saved-bob", "saved-bob@example.com", 0));
        savedCharityService.save(alice.getId(), oxfam.getId());
        reload();

        assertThat(savedCharityService.savedCharities(bob.getId())).isEmpty();
        assertThat(savedCharityService.isSaved(bob.getId(), oxfam.getId())).isFalse();
    }

    @Test
    void savingAnUnknownCharityThrows() {
        assertThatThrownBy(() -> savedCharityService.save(alice.getId(), -1L))
                .isInstanceOf(CharityNotFoundException.class);
    }

    @Test
    void deletingAUserDeletesTheirSaves() {
        savedCharityService.save(alice.getId(), oxfam.getId());
        reload();

        entityManager.getEntityManager().createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", alice.getId()).executeUpdate();
        reload();

        assertThat(savedCharityRepository.findAll())
                .noneMatch(s -> s.getCharity().getId().equals(oxfam.getId()));
    }

    // The Getting started step: recorded once, and kept after unsaving (docs/specs/giver-tiers.md)
    @Test
    void savingRecordsTheMilestoneOnceAndUnsavingKeepsIt() {
        savedCharityService.save(alice.getId(), oxfam.getId());
        savedCharityService.save(alice.getId(), shelter.getId());
        savedCharityService.unsave(alice.getId(), oxfam.getId());
        savedCharityService.unsave(alice.getId(), shelter.getId());

        assertThat(userRepository.milestoneNames(alice.getId())).containsExactly("SAVED_CHARITY");
    }

    @Test
    void savingAMissingCharityRecordsNothing() {
        assertThatThrownBy(() -> savedCharityService.save(alice.getId(), -1L));

        assertThat(userRepository.milestoneNames(alice.getId())).isEmpty();
    }
}
