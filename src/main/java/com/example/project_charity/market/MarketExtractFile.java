package com.example.project_charity.market;

/** The register extract files the market import reads: publicextract.&lt;name&gt;.zip, each holding one .json file. */
public enum MarketExtractFile {
    CHARITY("charity"),
    CLASSIFICATION("charity_classification"),
    AREA("charity_area_of_operation"),
    ANNUAL_RETURN_HISTORY("charity_annual_return_history"),
    POLICY("charity_policy");

    private final String name;

    MarketExtractFile(String name) {
        this.name = name;
    }

    /** e.g. publicextract.charity.zip */
    public String zipName() {
        return "publicextract." + name + ".zip";
    }

    /** e.g. publicextract.charity.json */
    public String jsonName() {
        return "publicextract." + name + ".json";
    }
}
