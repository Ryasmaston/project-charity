package com.example.project_charity.model;

// Somewhere a charity can operate, named as the Charity Commission names it.
// group is "England" or "Wales" for a local authority, the continent for a country, and null for a region.
public record OperatingArea(String name, Kind kind, String group) {

    public enum Kind { REGION, LOCAL_AUTHORITY, COUNTRY }
}
