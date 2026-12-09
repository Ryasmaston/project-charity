package com.example.project_charity.service;

// Thrown when a user already has a pie with this name
public class DuplicatePieNameException extends IllegalArgumentException {
    public DuplicatePieNameException(String message) {
        super(message);
    }
}
