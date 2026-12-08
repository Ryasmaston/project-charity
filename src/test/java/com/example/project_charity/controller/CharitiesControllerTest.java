package com.example.project_charity.controller;

import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(CharitiesController.class)
@AutoConfigureMockMvc(addFilters = false)
public class CharitiesControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CharityRepository charityRepository;

    private Charity charity(Long id, String name, Integer points) {
        Charity charity = new Charity(null, name, points);
        charity.setId(id);
        return charity;
    }

    // READ (all)

    @Test
    public void testGetAllCharitiesReturnsJsonList() throws Exception {
        when(charityRepository.findAll()).thenReturn(List.of(
                charity(1L, "Oxfam", 100),
                charity(2L, "Shelter", 250)));

        mockMvc.perform(get("/api/charities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Oxfam"))
                .andExpect(jsonPath("$[1].name").value("Shelter"));
    }

    // READ (one)

    @Test
    public void testGetCharityReturnsCharity() throws Exception {
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity(1L, "Oxfam", 100)));

        mockMvc.perform(get("/api/charities/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Oxfam"))
                .andExpect(jsonPath("$.points").value(100));
    }

    @Test
    public void testGetCharityReturns404WhenNotFound() throws Exception {
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/charities/99"))
                .andExpect(status().isNotFound());
    }

    // UPDATE

    @Test
    public void testUpdateCharityChangesName() throws Exception {
        Charity charity = charity(1L, "Oxfam", 100);
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity));
        when(charityRepository.existsByName("Oxfam GB")).thenReturn(false);
        when(charityRepository.save(any(Charity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(patch("/api/charities/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Oxfam GB\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Oxfam GB"));

        verify(charityRepository).save(charity);
    }

    @Test
    public void testUpdateCharityIgnoresPoints() throws Exception {
        Charity charity = charity(1L, "Oxfam", 100);
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity));
        when(charityRepository.save(any(Charity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(patch("/api/charities/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"points\": 999999}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points").value(100));
    }

    @Test
    public void testUpdateCharityReturns409WhenNameTaken() throws Exception {
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity(1L, "Oxfam", 100)));
        when(charityRepository.existsByName("Shelter")).thenReturn(true);

        mockMvc.perform(patch("/api/charities/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Shelter\"}"))
                .andExpect(status().isConflict());

        verify(charityRepository, never()).save(any());
    }

    @Test
    public void testUpdateCharityReturns400WhenNameTooLong() throws Exception {
        String longName = "a".repeat(51);

        mockMvc.perform(patch("/api/charities/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + longName + "\"}"))
                .andExpect(status().isBadRequest());

        verify(charityRepository, never()).save(any());
    }

    @Test
    public void testUpdateCharityReturns404WhenNotFound() throws Exception {
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(patch("/api/charities/99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Anything\"}"))
                .andExpect(status().isNotFound());
    }

    // DELETE

    @Test
    public void testDeleteCharityRemovesCharity() throws Exception {
        Charity charity = charity(1L, "Oxfam", 100);
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity));

        mockMvc.perform(delete("/api/charities/1"))
                .andExpect(status().isNoContent());

        verify(charityRepository).delete(charity);
    }

    @Test
    public void testDeleteCharityReturns404WhenNotFound() throws Exception {
        when(charityRepository.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(delete("/api/charities/99"))
                .andExpect(status().isNotFound());

        verify(charityRepository, never()).delete(any());
    }

    @Test
    public void testDeleteCharityReturns409WhenItHasTransactions() throws Exception {
        Charity charity = charity(1L, "Oxfam", 100);
        when(charityRepository.findById(1L)).thenReturn(Optional.of(charity));
        doThrow(new DataIntegrityViolationException("foreign key"))
                .when(charityRepository).delete(charity);

        mockMvc.perform(delete("/api/charities/1"))
                .andExpect(status().isConflict());
    }
}