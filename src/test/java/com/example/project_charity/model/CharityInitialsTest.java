package com.example.project_charity.model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

class CharityInitialsTest {

    // An empty name column is null
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            British Heart Foundation  | BH
            BRITISH HEART FOUNDATION  | BH
            Oxfam                     | O
            OXFAM                     | O
            The Royal British Legion  | RB
            THE ROYAL BRITISH LEGION  | RB
            '45 Aid Society Limited   | 4A
            '45 AID SOCIETY LIMITED   | 4A
            St. John Ambulance        | SJ
            ST. JOHN AMBULANCE        | SJ
            The And                   | T
            THE AND                   | T
            !!!                       | ?
                                      | ?
            """)
    void ofGivesUpToTwoInitials(String name, String initials) {
        assertThat(CharityInitials.of(name), equalTo(initials));
    }
}
