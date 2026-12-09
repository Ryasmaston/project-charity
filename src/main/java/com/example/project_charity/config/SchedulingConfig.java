package com.example.project_charity.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled (the daily register extract refresh). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
