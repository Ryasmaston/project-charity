package com.example.project_charity.register;

import com.example.project_charity.charitycommission.CharitySearchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

class CharityNameIndexTest {

    private CharityNameIndex index;

    @BeforeEach
    void setUp() {
        index = new CharityNameIndex();
        index.load(List.of(
                new RegisterCharity(1089464, "CANCER RESEARCH UK", 734_753_802L),
                new RegisterCharity(261017, "MACMILLAN CANCER SUPPORT", 280_000_000L),
                new RegisterCharity(1, "CANCER CARE", 50_000L),
                new RegisterCharity(2, "CANCER", 10_000L),
                new RegisterCharity(202918, "OXFAM", 339_366_903L),
                new RegisterCharity(3, "OXFORD FOOD BANK", 200_000L),
                new RegisterCharity(4, "OXFAM FRIENDS OF KENT", null),
                new RegisterCharity(225971, "BRITISH HEART FOUNDATION", 400_000_000L),
                new RegisterCharity(5, "ST. JOHN'S AMBULANCE & FRIENDS", 1_000_000L)));
    }

    private List<String> names(String query) {
        return index.search(query, 10).stream().map(CharitySearchResult::name).toList();
    }

    @Test
    void cancerFindsCancerResearchUkFirst() {
        assertThat(names("cancer")).first().isEqualTo("CANCER RESEARCH UK");
        assertThat(names("cancer")).contains("MACMILLAN CANCER SUPPORT", "CANCER CARE", "CANCER");
    }

    @Test
    void misspeltOxfamFindsOxfamFirst() {
        assertThat(names("ofxam")).first().isEqualTo("OXFAM");
    }

    @Test
    void exactNameFirst() {
        assertThat(names("oxfam")).first().isEqualTo("OXFAM");
        assertThat(names("OXFAM")).first().isEqualTo("OXFAM");
    }

    @Test
    void typosInLongerWords() {
        assertThat(names("macmilan")).first().isEqualTo("MACMILLAN CANCER SUPPORT");
        assertThat(names("cancre reserch")).first().isEqualTo("CANCER RESEARCH UK");
        assertThat(names("britsh hart")).first().isEqualTo("BRITISH HEART FOUNDATION");
    }

    @Test
    void startOfAWordMatches() {
        assertThat(names("canc")).first().isEqualTo("CANCER RESEARCH UK");
    }

    @Test
    void everyQueryWordMustMatch() {
        assertThat(names("british cancer")).isEmpty();
        assertThat(names("xyzzy")).isEmpty();
    }

    @Test
    void punctuationAndAmpersandIgnored() {
        assertThat(names("st johns ambulance and friends")).containsExactly("ST. JOHN'S AMBULANCE & FRIENDS");
    }

    @Test
    void resultsAreMainRegisteredCharities() {
        CharitySearchResult oxfam = index.search("oxfam", 1).getFirst();
        assertThat(oxfam.registeredNumber()).isEqualTo(202918L);
        assertThat(oxfam.suffix()).isZero();
        assertThat(oxfam.registrationStatus()).isEqualTo("R");
    }

    @Test
    void limitsResults() {
        assertThat(index.search("cancer", 2)).hasSize(2);
    }

    @Test
    void emptyIndexIsNotReady() {
        assertThat(new CharityNameIndex().isReady()).isFalse();
        assertThat(new CharityNameIndex().search("oxfam", 10)).isEmpty();
        assertThat(index.isReady()).isTrue();
    }

    @Test
    void blankQueryFindsNothing() {
        assertThat(index.search(" !! ", 10)).isEmpty();
    }

    @Test
    void wordsAreNormalised() {
        assertThat(CharityNameIndex.words("St. John's  Ambulance & Friends"))
                .containsExactly("st", "johns", "ambulance", "and", "friends");
        assertThat(CharityNameIndex.words(null)).isEmpty();
    }

    @Test
    void typoDistanceCountsSwappedLettersAsOne() {
        assertThat(CharityNameIndex.typos("ofxam", "oxfam", 2)).isEqualTo(1);
        assertThat(CharityNameIndex.typos("macmilan", "macmillan", 2)).isEqualTo(1);
        assertThat(CharityNameIndex.typos("kitten", "sitting", 2)).isEqualTo(3);
        assertThat(CharityNameIndex.typos("same", "same", 1)).isZero();
    }

    @Test
    void wordScores() {
        assertThat(CharityNameIndex.wordScore("oxfam", "oxfam")).isEqualTo(CharityNameIndex.EXACT);
        assertThat(CharityNameIndex.wordScore("canc", "cancer")).isEqualTo(CharityNameIndex.PREFIX);
        assertThat(CharityNameIndex.wordScore("ofxam", "oxfam")).isEqualTo(CharityNameIndex.ONE_TYPO);
        assertThat(CharityNameIndex.wordScore("reserch", "research")).isEqualTo(CharityNameIndex.ONE_TYPO);
        assertThat(CharityNameIndex.wordScore("macmlan", "macmillan")).isEqualTo(CharityNameIndex.TWO_TYPOS);
        // Short words only match exactly or as the start of a word: "uk" isn't a typo of "us".
        assertThat(CharityNameIndex.wordScore("uk", "us")).isZero();
        assertThat(CharityNameIndex.wordScore("oxfm", "oxen")).isZero();
    }

    // The setUp charities that have some income: all but OXFAM FRIENDS OF KENT (no income reported)
    private static final List<Long> WITH_INCOME = List.of(1089464L, 261017L, 1L, 2L, 202918L, 3L, 225971L, 5L);

    @Test
    void randomPicksAreDifferentAndLeaveOutCharitiesWithNoIncome() {
        List<Long> picks = index.randomRegisteredNumbers(5, new SplittableRandom(1));

        assertThat(picks).hasSize(5).doesNotHaveDuplicates().allMatch(WITH_INCOME::contains);
    }

    @Test
    void askingForMoreThanThereAreGivesEveryCharityWithIncome() {
        assertThat(index.randomRegisteredNumbers(50, new SplittableRandom(2)))
                .containsExactlyInAnyOrderElementsOf(WITH_INCOME);
    }

    @Test
    void sameSeedGivesSamePicks() {
        assertThat(index.randomRegisteredNumbers(3, new SplittableRandom(7)))
                .isEqualTo(index.randomRegisteredNumbers(3, new SplittableRandom(7)));
    }

    @Test
    void noRandomPicksBeforeTheIndexIsLoadedOrWhenNoneAreAskedFor() {
        assertThat(new CharityNameIndex().randomRegisteredNumbers(5, new SplittableRandom(1))).isEmpty();
        assertThat(index.randomRegisteredNumbers(0, new SplittableRandom(1))).isEmpty();
    }

    @Test
    void noRandomPicksWhenNoCharityHasIncome() {
        CharityNameIndex noIncome = new CharityNameIndex();
        noIncome.load(List.of(new RegisterCharity(9, "DORMANT TRUST", 0L), new RegisterCharity(8, "QUIET FUND", null)));

        assertThat(noIncome.randomRegisteredNumbers(5, new SplittableRandom(1))).isEmpty();
    }
}
