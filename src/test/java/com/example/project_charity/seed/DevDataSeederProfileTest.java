package com.example.project_charity.seed;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

// Loads the full context (unlike @DataJpaTest), so this fails if @Profile("dev") is removed.
@SpringBootTest
@ActiveProfiles("test")
class DevDataSeederProfileTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void seederBeanIsNotInTestContext() {
        assertThat(context.getBeansOfType(DevDataSeeder.class)).isEmpty();
    }
}
