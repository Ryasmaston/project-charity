package com.example.project_charity.charitycommission;

/** The Register API failed (server error, timeout, bad key) rather than saying "no such charity". */
public class CharityCommissionUnavailableException extends RuntimeException {
    public CharityCommissionUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
