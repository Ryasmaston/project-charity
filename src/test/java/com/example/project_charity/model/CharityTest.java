package com.example.project_charity.model;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

public class CharityTest {

    private Charity charity = new Charity("auth0 id", "Test Name", 1000);

    @Test
    public void charityHasAuth0Id() {
        assertThat(charity.getAuth0Id(), equalTo("auth0 id"));
    }

    @Test
    public void charityHasName() {
        assertThat(charity.getName(), equalTo("Test Name"));
    }

    @Test
    public void charityHasRaisedPence() {
        assertThat(charity.getRaisedPence(), equalTo(1000));
    }
}