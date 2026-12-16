package com.example.project_charity.service;

/** The pie generator is off, has no charity vectors loaded, or Voyage can't be reached. */
public class PieGeneratorUnavailableException extends RuntimeException {

    public PieGeneratorUnavailableException(String message) {
        super(message);
    }

    public PieGeneratorUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
