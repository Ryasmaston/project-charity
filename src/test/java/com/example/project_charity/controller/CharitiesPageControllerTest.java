package com.example.project_charity.controller;

import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CharitiesPageController.class)
@AutoConfigureMockMvc(addFilters = false)
public class CharitiesPageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CharityRepository charityRepository;

    @Test
    public void testGetCharitiesReturnsCharitiesView() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/charities"))
                .andExpect(status().isOk())
                .andExpect(view().name("charities/charities"));
    }

    @Test
    public void testGetCharitiesAddsAllCharitiesToModel() throws Exception {
        Charity oxfam = new Charity(null, "Oxfam", 100);
        Charity shelter = new Charity(null, "Shelter", 250);
        List<Charity> charities = List.of(oxfam, shelter);
        when(charityRepository.findAll()).thenReturn(charities);

        mockMvc.perform(get("/charities"))
                .andExpect(model().attribute("charities", charities));

        verify(charityRepository).findAll();
    }

    @Test
    public void testGetCharitiesShowsCharityNamesOnPage() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of(
                new Charity(null, "Oxfam", 100),
                new Charity(null, "Shelter", 250)));

        mockMvc.perform(get("/charities"))
                .andExpect(content().string(containsString("Oxfam")))
                .andExpect(content().string(containsString("Shelter")));
    }

    @Test
    public void testGetCharitiesShowsMessageWhenThereAreNone() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/charities"))
                .andExpect(content().string(containsString("No charities yet")));
    }
}