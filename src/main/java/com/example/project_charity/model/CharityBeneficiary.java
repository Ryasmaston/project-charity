package com.example.project_charity.model;

import java.util.Arrays;
import java.util.Optional;

// Who a charity helps: the Charity Commission's "Who" classifications (see docs/api_reference_data_summary.md)
public enum CharityBeneficiary {
    CHILDREN("201", "Children / young people"),
    ELDERLY("202", "Elderly / old people"),
    DISABLED_PEOPLE("203", "People with disabilities"),
    ETHNIC_GROUPS("204", "People of a particular ethnic or racial origin"),
    OTHER_CHARITIES("205", "Other charities or voluntary bodies"),
    OTHER_GROUPS("206", "Other defined groups"),
    GENERAL_PUBLIC("207", "The general public / mankind");

    private final String code;
    private final String label;

    CharityBeneficiary(String code, String label) {
        this.code = code;
        this.label = label;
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
