package com.example.project_charity.service;

// Thrown when a user tries to donate more money than they have
public class InsufficientFundsException extends IllegalArgumentException {
    public InsufficientFundsException(String message) {
        super(message);
    }
}
