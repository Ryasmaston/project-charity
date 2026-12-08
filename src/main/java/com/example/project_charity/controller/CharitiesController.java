package com.example.project_charity.controller;

import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/charities")
public class CharitiesController {

    private final CharityRepository charityRepository;

    public CharitiesController(CharityRepository charityRepository) {
        this.charityRepository = charityRepository;
    }

    public record UpdateCharityRequest(
            @Size(min = 1, max = 50) String name) {}

    // CREATE: not yet. Waiting on Auth0 management (next ticket)

    // READ (all)
    @GetMapping
    public List<Charity> getAllCharities() {
        return charityRepository.findAll();
    }

    // READ (one)
    @GetMapping("/{id}")
    public Charity getCharity(@PathVariable Long id) {
        return findOr404(id);
    }

    // UPDATE: only non-null fields are changed.
    // Points aren't editable here: they change through transactions.
    @PatchMapping("/{id}")
    @Transactional
    public Charity updateCharity(@PathVariable Long id, @Valid @RequestBody UpdateCharityRequest request) {
        Charity charity = findOr404(id);

        if (request.name() != null && !request.name().equals(charity.getName())) {
            if (charityRepository.existsByName(request.name())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Charity name already taken");
            }
            charity.setName(request.name());
        }

        return charityRepository.save(charity);
    }

    // DELETE: refused if the charity already has transactions, so donation history isn't lost
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCharity(@PathVariable Long id) {
        Charity charity = findOr404(id);
        try {
            charityRepository.delete(charity);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Charity has transactions and can't be deleted");
        }
        return ResponseEntity.noContent().build();
    }

    private Charity findOr404(Long id) {
        return charityRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Charity not found"));
    }
}