package com.example.project_charity.service;

// Thrown when a donation targets a charity that doesn't exist
public class CharityNotFoundException extends IllegalArgumentException {
    public CharityNotFoundException(String message) {
        super(message);
    }
}
