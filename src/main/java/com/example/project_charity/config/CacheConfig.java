package com.example.project_charity.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/** Turns on @Cacheable; the Caffeine cache spec lives in application.properties. */
@Configuration
@EnableCaching
public class CacheConfig {
}
