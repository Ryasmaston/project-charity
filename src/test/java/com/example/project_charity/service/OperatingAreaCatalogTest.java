package com.example.project_charity.service;

import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.model.OperatingArea.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OperatingAreaCatalogTest {

    private final OperatingAreaCatalog catalog = new OperatingAreaCatalog();

    @Test
    void hasTheFourRegions() {
        assertThat(catalog.regions()).extracting(OperatingArea::name).containsExactly(
                "Throughout England", "Throughout England And Wales", "Throughout London", "Throughout Wales");
        assertThat(catalog.regions()).allMatch(a -> a.kind() == Kind.REGION && a.group() == null);
    }

    @Test
    void hasEnglishAndWelshLocalAuthorities() {
        assertThat(catalog.localAuthorities()).hasSize(174).allMatch(a -> a.kind() == Kind.LOCAL_AUTHORITY);
        assertThat(catalog.localAuthorities()).contains(
                new OperatingArea("Leeds City", Kind.LOCAL_AUTHORITY, "England"),
                new OperatingArea("Cardiff", Kind.LOCAL_AUTHORITY, "Wales"));
        assertThat(catalog.localAuthorities()).extracting(OperatingArea::name).isSorted();
    }

    @Test
    void localAuthoritiesAreGroupedEnglandFirst() {
        Map<String, List<OperatingArea>> groups = catalog.localAuthoritiesByGroup();

        assertThat(groups.keySet()).containsExactly("England", "Wales");
        assertThat(groups.get("Wales")).hasSize(22);
    }

    @Test
    void hasCountriesWithContinents() {
        assertThat(catalog.countries()).hasSize(275)
                .allMatch(a -> a.kind() == Kind.COUNTRY && a.group() != null);
        assertThat(catalog.countries()).contains(
                new OperatingArea("Kenya", Kind.COUNTRY, "Africa"),
                new OperatingArea("Scotland", Kind.COUNTRY, "Europe"),
                // a name with commas survives the file format
                new OperatingArea("Pitcairn, Henderson, Ducie And Oeno Islands", Kind.COUNTRY, "Oceania"));
    }

    @Test
    void countriesAreGroupedByContinentAlphabetically() {
        assertThat(catalog.countriesByGroup().keySet()).containsExactly(
                "Africa", "Antarctica", "Asia", "Europe", "North America", "Oceania", "South America");
        assertThat(catalog.countriesByGroup().get("Africa")).extracting(OperatingArea::name).isSorted();
    }

    @Test
    void knowsOnlyListedNames() {
        assertThat(catalog.isKnown("Throughout London")).isTrue();
        assertThat(catalog.isKnown("Camden")).isTrue();
        assertThat(catalog.isKnown("Kenya")).isTrue();
        assertThat(catalog.isKnown("camden")).isFalse();
        assertThat(catalog.isKnown("Atlantis")).isFalse();
        assertThat(catalog.isKnown(null)).isFalse();
    }

    @Test
    void tellsCountriesApart() {
        assertThat(catalog.isCountry("Kenya")).isTrue();
        assertThat(catalog.isCountry("Leeds City")).isFalse();
        assertThat(catalog.isCountry("Throughout London")).isFalse();
        assertThat(catalog.isCountry("Atlantis")).isFalse();
    }
}
