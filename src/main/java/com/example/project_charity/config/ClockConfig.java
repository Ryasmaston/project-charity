package com.example.project_charity.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * The app's source of "now", so tests can fix the time. Donation times are stored as Instants
 * (TIMESTAMPTZ), which carry no zone, so the clock's zone doesn't affect week windows.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
