package com.example.project_charity.service;

// Thrown when a user tries to donate more points than they have
public class InsufficientPointsException extends IllegalArgumentException {
    public InsufficientPointsException(String message) {
        super(message);
    }
}
