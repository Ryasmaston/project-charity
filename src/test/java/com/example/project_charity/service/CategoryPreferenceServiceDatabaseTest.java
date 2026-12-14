package com.example.project_charity.service;

import com.example.project_charity.model.CharityBeneficiary;
import com.example.project_charity.model.CharityCategory;
import com.example.project_charity.model.PreferenceType;
import com.example.project_charity.model.User;
import com.example.project_charity.model.UserCategoryPreference;
import com.example.project_charity.repository.UserCategoryPreferenceRepository;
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

// Runs on the project-charity-test database; each test is rolled back.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({CategoryPreferenceService.class, OperatingAreaCatalog.class})
class CategoryPreferenceServiceDatabaseTest {

    @Autowired
    private CategoryPreferenceService service;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserCategoryPreferenceRepository repository;

    @Autowired
    private TestEntityManager entityManager;

    private User alice;
    private User bob;

    @BeforeEach
    void setUp() {
        alice = entityManager.persist(new User(null, "pref-alice", "pref-alice@example.com", 1000));
        bob = entityManager.persist(new User(null, "pref-bob", "pref-bob@example.com", 1000));
    }

    private void save(User user, List<CharityCategory> what, List<CharityBeneficiary> who, List<String> where) {
        service.setPreferences(user.getId(), what, who, where);
    }

    @Test
    void newUserHasNoPreferences() {
        assertThat(service.preferencesFor(alice.getId())).isEqualTo(UserPreferences.none());
    }

    @Test
    void savedPreferencesOfEveryTypeCanBeReadBack() {
        save(alice, List.of(CharityCategory.ANIMALS, CharityCategory.HEALTH),
                List.of(CharityBeneficiary.CHILDREN), List.of("Throughout London", "Leeds City"));

        UserPreferences found = service.preferencesFor(alice.getId());

        assertThat(found.what()).containsExactlyInAnyOrder(CharityCategory.ANIMALS, CharityCategory.HEALTH);
        assertThat(found.who()).containsExactly(CharityBeneficiary.CHILDREN);
        assertThat(found.where()).containsExactlyInAnyOrder("Throughout London", "Leeds City");
    }

    @Test
    void ukAreasAndCountriesAreSavedTogether() {
        save(alice, List.of(), List.of(), List.of("Leeds City", "Throughout Wales", "Kenya",
                "Pitcairn, Henderson, Ducie And Oeno Islands"));

        assertThat(service.preferencesFor(alice.getId()).where()).containsExactlyInAnyOrder(
                "Leeds City", "Throughout Wales", "Kenya", "Pitcairn, Henderson, Ducie And Oeno Islands");
    }

    @Test
    void savingReplacesEarlierChoicesEvenWhenTheyOverlap() {
        save(alice, List.of(CharityCategory.ANIMALS), List.of(CharityBeneficiary.CHILDREN, CharityBeneficiary.ELDERLY),
                List.of("Cardiff", "Leeds City"));
        save(alice, List.of(CharityCategory.ANIMALS), List.of(CharityBeneficiary.ELDERLY), List.of("Cardiff"));

        UserPreferences found = service.preferencesFor(alice.getId());

        assertThat(found.what()).containsExactly(CharityCategory.ANIMALS);
        assertThat(found.who()).containsExactly(CharityBeneficiary.ELDERLY);
        assertThat(found.where()).containsExactly("Cardiff");
    }

    @Test
    void duplicatesAreSavedOnce() {
        save(alice, List.of(CharityCategory.ANIMALS, CharityCategory.ANIMALS),
                List.of(CharityBeneficiary.CHILDREN, CharityBeneficiary.CHILDREN), List.of("Cardiff", "Cardiff"));

        assertThat(repository.findByUserId(alice.getId())).hasSize(3);
    }

    @Test
    void savingNothingClearsChoices() {
        save(alice, List.of(CharityCategory.ANIMALS), List.of(CharityBeneficiary.CHILDREN), List.of("Cardiff"));
        save(alice, List.of(), List.of(), List.of());

        assertThat(service.preferencesFor(alice.getId())).isEqualTo(UserPreferences.none());
    }

    @Test
    void unknownAreaIsRejectedAndNothingChanges() {
        save(alice, List.of(CharityCategory.ANIMALS), List.of(), List.of("Cardiff"));

        assertThatThrownBy(() -> save(alice, List.of(CharityCategory.SPORT), List.of(), List.of("Atlantis")))
                .isInstanceOf(IllegalArgumentException.class);

        UserPreferences found = service.preferencesFor(alice.getId());
        assertThat(found.what()).containsExactly(CharityCategory.ANIMALS);
        assertThat(found.where()).containsExactly("Cardiff");
    }

    @Test
    void usersPreferencesAreSeparate() {
        save(alice, List.of(CharityCategory.ANIMALS), List.of(), List.of("Cardiff"));
        save(bob, List.of(CharityCategory.SPORT), List.of(CharityBeneficiary.ELDERLY), List.of("Leeds City"));
        save(alice, List.of(), List.of(), List.of());

        UserPreferences bobs = service.preferencesFor(bob.getId());
        assertThat(bobs.what()).containsExactly(CharityCategory.SPORT);
        assertThat(bobs.who()).containsExactly(CharityBeneficiary.ELDERLY);
        assertThat(bobs.where()).containsExactly("Leeds City");
    }

    @Test
    void unknownStoredValuesAreSkipped() {
        entityManager.persist(new UserCategoryPreference(null, alice.getId(), PreferenceType.WHAT, "999"));
        entityManager.persist(new UserCategoryPreference(null, alice.getId(), PreferenceType.WHO, "999"));
        entityManager.persistAndFlush(new UserCategoryPreference(null, alice.getId(), PreferenceType.WHERE, "Atlantis"));

        assertThat(service.preferencesFor(alice.getId())).isEqualTo(UserPreferences.none());
    }

    // The Getting started step: any choice counts, once; clearing every choice later keeps it
    @Test
    void choosingCausesRecordsTheMilestoneOnceAndClearingKeepsIt() {
        save(alice, List.of(CharityCategory.ANIMALS), List.of(), List.of());
        save(alice, List.of(), List.of(CharityBeneficiary.CHILDREN), List.of());
        save(alice, List.of(), List.of(), List.of());

        assertThat(userRepository.milestoneNames(alice.getId())).containsExactly("CHOSE_CAUSES");
    }

    @Test
    void savingNoChoicesIsNotTheStep() {
        save(bob, List.of(), List.of(), List.of());

        assertThat(userRepository.milestoneNames(bob.getId())).isEmpty();
    }
}
