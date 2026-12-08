package com.example.project_charity.service;

// Thrown when a pie doesn't exist, or belongs to another user
public class PieNotFoundException extends IllegalArgumentException {
    public PieNotFoundException(String message) {
        super(message);
    }
}
