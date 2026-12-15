package com.example.project_charity.repository;

import com.example.project_charity.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs against the real project-charity-test Postgres database (Flyway-migrated).
 * Each test is rolled back afterwards.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    private User saved;

    @BeforeEach
    void setUp() {
        saved = userRepository.save(new User("auth0|repo-test", "repo_test_user", "repo-test@example.com", 1000));
    }

    @Test
    void generatesIdOnSave() {
        assertThat(saved.getId()).isNotNull();
    }

    @Test
    void findByAuth0Id() {
        assertThat(userRepository.findByAuth0Id("auth0|repo-test")).contains(saved);
        assertThat(userRepository.findByAuth0Id("auth0|nobody")).isEmpty();
    }

    @Test
    void findByUsername() {
        assertThat(userRepository.findByUsername("repo_test_user")).contains(saved);
        assertThat(userRepository.findByUsername("nobody")).isEmpty();
    }

    @Test
    void findByEmail() {
        assertThat(userRepository.findByEmail("repo-test@example.com")).contains(saved);
        assertThat(userRepository.findByEmail("nobody@example.com")).isEmpty();
    }

    @Test
    void existsByUsername() {
        assertThat(userRepository.existsByUsername("repo_test_user")).isTrue();
        assertThat(userRepository.existsByUsername("nobody")).isFalse();
    }

    @Test
    void existsByEmail() {
        assertThat(userRepository.existsByEmail("repo-test@example.com")).isTrue();
        assertThat(userRepository.existsByEmail("nobody@example.com")).isFalse();
    }

    @Test
    void usernameMustBeUnique() {
        assertThatThrownBy(() -> userRepository.saveAndFlush(
                new User(null, "repo_test_user", "other@example.com", 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void emailMustBeUnique() {
        assertThatThrownBy(() -> userRepository.saveAndFlush(
                new User(null, "other_user", "repo-test@example.com", 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // user_milestones (giver tiers): one row per milestone, and gone with the user
    @Test
    void recordingAMilestoneTwiceKeepsOneRow() {
        userRepository.recordMilestone(saved.getId(), "MADE_PIE");
        userRepository.recordMilestone(saved.getId(), "MADE_PIE");
        userRepository.recordMilestone(saved.getId(), "SAVED_CHARITY");

        assertThat(userRepository.milestoneNames(saved.getId())).containsExactlyInAnyOrder("MADE_PIE", "SAVED_CHARITY");
    }

    // When each milestone was reached, for the tier history
    @Test
    void milestonesReachedHaveTheirDates() {
        java.time.Instant before = java.time.Instant.now().minusSeconds(60);
        userRepository.recordMilestone(saved.getId(), "MADE_PIE");

        assertThat(userRepository.milestonesReached(saved.getId())).singleElement().satisfies(m -> {
            assertThat(m.getMilestone()).isEqualTo("MADE_PIE");
            assertThat(m.getReachedAt()).isAfter(before);
        });
    }

    @Test
    void deletingTheUserDeletesTheirMilestones() {
        userRepository.recordMilestone(saved.getId(), "MADE_PIE");
        userRepository.delete(saved);
        userRepository.flush();

        assertThat(userRepository.milestoneNames(saved.getId())).isEmpty();
    }
}
