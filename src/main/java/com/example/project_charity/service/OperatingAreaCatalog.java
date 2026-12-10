package com.example.project_charity.service;

import com.example.project_charity.model.OperatingArea;
import com.example.project_charity.model.OperatingArea.Kind;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The England and Wales regions and local authorities, and the countries, a charity can operate in, read once
 * from reference/operating-areas.tsv (taken from the Charity Commission's area-of-operation extract).
 */
@Component
public class OperatingAreaCatalog {

    static final String RESOURCE = "reference/operating-areas.tsv";

    // England's local authorities are listed before Wales's; continents are in alphabetical order
    private static final Comparator<String> GROUP_ORDER =
            Comparator.comparing((String g) -> !g.equals("England")).thenComparing(Comparator.naturalOrder());

    private final Map<String, OperatingArea> byName;

    public OperatingAreaCatalog() {
        this.byName = load();
    }

    public List<OperatingArea> regions() {
        return ofKind(Kind.REGION);
    }

    public List<OperatingArea> localAuthorities() {
        return ofKind(Kind.LOCAL_AUTHORITY);
    }

    public List<OperatingArea> countries() {
        return ofKind(Kind.COUNTRY);
    }

    // Local authorities by nation, England first
    public Map<String, List<OperatingArea>> localAuthoritiesByGroup() {
        return byGroup(localAuthorities());
    }

    // Countries by continent
    public Map<String, List<OperatingArea>> countriesByGroup() {
        return byGroup(countries());
    }

    public boolean isKnown(String name) {
        return name != null && byName.containsKey(name);
    }

    public boolean isCountry(String name) {
        OperatingArea area = name == null ? null : byName.get(name);
        return area != null && area.kind() == Kind.COUNTRY;
    }

    private List<OperatingArea> ofKind(Kind kind) {
        return byName.values().stream().filter(a -> a.kind() == kind).toList();
    }

    private static Map<String, List<OperatingArea>> byGroup(List<OperatingArea> areas) {
        Map<String, List<OperatingArea>> groups = new TreeMap<>(GROUP_ORDER);
        for (OperatingArea area : areas) {
            groups.computeIfAbsent(area.group(), g -> new ArrayList<>()).add(area);
        }
        Map<String, List<OperatingArea>> result = new LinkedHashMap<>();
        groups.forEach((group, list) -> result.put(group, List.copyOf(list)));
        return Collections.unmodifiableMap(result);
    }

    // Lines are "name<TAB>kind<TAB>group"; '#' lines and the header are skipped.
    private static Map<String, OperatingArea> load() {
        Map<String, OperatingArea> areas = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(RESOURCE).getInputStream(), StandardCharsets.UTF_8))) {
            for (String line : reader.lines().toList()) {
                if (line.isBlank() || line.startsWith("#") || line.startsWith("name\t")) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length != 3) {
                    throw new IllegalStateException("Bad line in " + RESOURCE + ": " + line);
                }
                OperatingArea area = new OperatingArea(parts[0], Kind.valueOf(parts[1]),
                        parts[2].isBlank() ? null : parts[2]);
                if (areas.put(area.name(), area) != null) {
                    throw new IllegalStateException("Duplicate area in " + RESOURCE + ": " + area.name());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + RESOURCE, e);
        }
        return Collections.unmodifiableMap(areas);
    }
}
