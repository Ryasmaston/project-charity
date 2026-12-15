package com.example.project_charity.model;

import java.util.Arrays;
import java.util.Optional;

// Who a charity helps: the Charity Commission's "Who" classifications (see docs/api_reference_data_summary.md)
public enum CharityBeneficiary {
    CHILDREN("201", "Children / young people", "Children"),
    ELDERLY("202", "Elderly / old people", "Older people"),
    DISABLED_PEOPLE("203", "People with disabilities", "Disabled people"),
    ETHNIC_GROUPS("204", "People of a particular ethnic or racial origin", "Ethnic groups"),
    OTHER_CHARITIES("205", "Other charities or voluntary bodies", "Charities"),
    OTHER_GROUPS("206", "Other defined groups", "Other groups"),
    GENERAL_PUBLIC("207", "The general public / mankind", "Everyone");

    private final String code;
    private final String label;
    private final String shortName;   // for chips, e.g. on curated pies

    CharityBeneficiary(String code, String label, String shortName) {
        this.code = code;
        this.label = label;
        this.shortName = shortName;
    }

    public String getShortName() {
        return shortName;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public static Optional<CharityBeneficiary> fromCode(String code) {
        return Arrays.stream(values()).filter(b -> b.code.equals(code)).findFirst();
    }
}
