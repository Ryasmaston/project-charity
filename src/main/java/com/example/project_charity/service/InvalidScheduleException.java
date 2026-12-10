package com.example.project_charity.service;

// A scheduled donation that can't be created, resumed or paid as asked. The message is shown to the user.
public class InvalidScheduleException extends RuntimeException {
    public InvalidScheduleException(String message) {
        super(message);
    }
}
