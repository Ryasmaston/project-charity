package com.example.project_charity.service;

// Thrown when a pie's slices break the rules (total isn't 100, a charity repeated, a bad percentage...)
public class InvalidPieException extends IllegalArgumentException {
    public InvalidPieException(String message) {
        super(message);
    }
}
