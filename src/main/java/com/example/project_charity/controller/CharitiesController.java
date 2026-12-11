package com.example.project_charity.controller;

import com.example.project_charity.model.Charity;
import com.example.project_charity.repository.CharityRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;


@RestController
@RequestMapping("/api/charities")
public class CharitiesController {

    private final CharityRepository charityRepository;

    public CharitiesController(CharityRepository charityRepository) {
        this.charityRepository = charityRepository;
    }

    public record UpdateCharityRequest(
            @Size(min = 1, max = 50) String name) {}

    // CREATE lives in AccountController: first login chooses USER or CHARITY.

    // READ (all): paged, as there's a row for every registered charity (~170k). ?page=0&size=50&sort=name
    @GetMapping
    public PagedModel<Charity> getAllCharities(@PageableDefault(size = 50, sort = "name") Pageable pageable) {
        return new PagedModel<>(charityRepository.findAll(pageable));
    }

    // READ (one)
    @GetMapping("/{id}")
    public Charity getCharity(@PathVariable Long id) {
        return findOr404(id);
    }

    // READ (logged-in charity)
    @GetMapping("/me")
    public Charity getMe(@AuthenticationPrincipal OidcUser principal) {
        return charityRepository.findByAuth0Id(principal.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Charity not found"));
    }

    // UPDATE: only the logged-in charity's own account; only non-null fields are changed.
    // Balances aren't editable here: they change through transactions.
    @PatchMapping("/{id}")
    @Transactional
    public Charity updateCharity(@PathVariable Long id, @Valid @RequestBody UpdateCharityRequest request,
                                 @AuthenticationPrincipal OidcUser principal) {
        Charity charity = findOwnedOr403(id, principal);

        // Names needn't be unique. The daily register import resets a registered charity's name.
        if (request.name() != null) {
            charity.setName(request.name());
        }

        return charityRepository.save(charity);
    }

    // DELETE: only the logged-in charity's own account. The charity is a register row, so it stays (with its
    // points and donation history); only the link to the login is removed.
    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> deleteCharity(@PathVariable Long id, @AuthenticationPrincipal OidcUser principal) {
        Charity charity = findOwnedOr403(id, principal);
        charity.setAuth0Id(null);
        charityRepository.save(charity);
        return ResponseEntity.noContent().build();
    }

    // Charities can only change their own account
    private Charity findOwnedOr403(Long id, OidcUser principal) {
        Charity charity = findOr404(id);
        if (!principal.getSubject().equals(charity.getAuth0Id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only change your own charity");
        }
        return charity;
    }

    private Charity findOr404(Long id) {
        return charityRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Charity not found"));
    }
}