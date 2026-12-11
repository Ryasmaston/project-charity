package com.example.project_charity.service;

// No such schedule, or it belongs to someone else
public class ScheduleNotFoundException extends RuntimeException {
    public ScheduleNotFoundException(String message) {
        super(message);
    }
}
