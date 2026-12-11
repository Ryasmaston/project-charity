package com.example.project_charity.market;

import com.example.project_charity.market.MarketIndex.Kind;
import com.example.project_charity.model.CharityCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MarketIndexCatalogTest {

    // every category: its Register label (unchanged, the Profile page uses it), short name and cause URL slug
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            GENERAL      | General charitable purposes                                        | General           | general
            EDUCATION    | Education / training                                               | Education         | education
            HEALTH       | The advancement of health or saving of lives                       | Health            | health
            DISABILITY   | Disability                                                         | Disability        | disability
            POVERTY      | The prevention or relief of poverty                                | Poverty           | poverty
            OVERSEAS_AID | Overseas aid / famine relief                                       | Overseas Aid      | overseas-aid
            HOUSING      | Accommodation / housing                                            | Housing           | housing
            RELIGION     | Religious activities                                               | Faith             | faith
            ARTS         | Arts / culture / heritage / science                                | Arts & Culture    | arts-and-culture
            SPORT        | Amateur sport                                                      | Sport             | sport
            ANIMALS      | Animals                                                            | Animals           | animals
            ENVIRONMENT  | Environment / conservation / heritage                              | Environment       | environment
            COMMUNITY    | Economic / community development / employment                      | Community         | community
            ARMED_FORCES | Armed forces / emergency service efficiency                        | Forces & Veterans | forces-and-veterans
            HUMAN_RIGHTS | Human rights / religious or racial harmony / equality or diversity | Human Rights      | human-rights
            RECREATION   | Recreation                                                         | Leisure           | leisure
            OTHER        | Other charitable purposes                                          | Other             | other
            """)
    void everyCategoryHasAShortNameAndSlugAndKeepsItsLabel(CharityCategory category, String label, String shortName,
                                                           String slug) {
        assertThat(category.getLabel()).isEqualTo(label);
        assertThat(MarketIndexCatalog.shortName(category)).isEqualTo(shortName);
        assertThat(MarketIndexCatalog.causeSlug(category)).isEqualTo(slug);
    }

    @Test
    void everyDiscoverCauseHasItsShortNameAndADescription() {
        List<MarketIndex> causes = new MarketIndexCatalog().all().stream()
                .filter(index -> index.kind() == Kind.CAUSE).toList();

        assertThat(causes).hasSize(15).allSatisfy(cause -> {
            assertThat(cause.name()).isEqualTo(MarketIndexCatalog.shortName(cause.category()));
            assertThat(cause.description()).isNotBlank();
        });
    }
}
