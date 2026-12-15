package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.Pie;
import com.example.project_charity.model.PieSlice;
import com.example.project_charity.model.PieVisibility;
import com.example.project_charity.model.Transaction;
import com.example.project_charity.model.User;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.PieCopyCount;
import com.example.project_charity.repository.PieRepository;
import com.example.project_charity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PieService {

    // One per colour in the homepage's checked palette (PIE_COLOURS in index.html): keep the two in step.
    // Past this, slices turn into slivers and colours stop being distinguishable.
    public static final int MAX_SLICES = 8;

    private final PieRepository pieRepository;
    private final UserRepository userRepository;
    private final CharityRepository charityRepository;
    private final TransactionService transactionService;

    // A user's pies, oldest first
    public List<Pie> piesFor(Long userId) {
        return pieRepository.findByUserIdOrderByCreatedAtAsc(userId);
    }

    public Pie getPie(Long userId, Long pieId) {
        return findOwnedPie(userId, pieId);
    }

    // A private pie made from scratch
    @Transactional
    public Pie createPie(Long userId, String name, List<PieSliceRequest> slices) {
        return createPie(userId, name, slices, PieVisibility.PRIVATE, null);
    }

    // copiedFromPieId: the public pie this one copies, if any. The slices still come from the request,
    // because the user can adjust a copy before saving it; the id only records where it came from.
    @Transactional
    public Pie createPie(Long userId, String name, List<PieSliceRequest> slices,
                         PieVisibility visibility, Long copiedFromPieId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        String trimmedName = validName(name);
        if (pieRepository.existsByUserIdAndName(userId, trimmedName)) {
            throw new DuplicatePieNameException("You already have a pie called " + trimmedName);
        }
        validateSlices(slices);
        if (copiedFromPieId != null) {
            Pie original = getPublicPie(copiedFromPieId);
            // Curated pies have no owner, so anyone can copy them
            if (original.getUser() != null && original.getUser().getId().equals(userId)) {
                throw new InvalidPieException("This pie is already yours");
            }
        }

        Pie pie = new Pie();
        pie.setUser(user);
        pie.setName(trimmedName);
        pie.setCopiedFromPieId(copiedFromPieId);
        setVisibility(pie, visibility == null ? PieVisibility.PRIVATE : visibility);
        addSlices(pie, slices);
        Pie saved = pieRepository.save(pie);
        userRepository.recordMilestone(userId, Milestone.MADE_PIE.name());   // a Getting started step; copies count
        return saved;
    }

    // Replaces the pie's name and all of its slices, keeping its visibility
    @Transactional
    public Pie updatePie(Long userId, Long pieId, String name, List<PieSliceRequest> slices) {
        return updatePie(userId, pieId, name, slices, null);
    }

    // As above; a null visibility leaves it as it is
    @Transactional
    public Pie updatePie(Long userId, Long pieId, String name, List<PieSliceRequest> slices,
                         PieVisibility visibility) {
        Pie pie = findOwnedPie(userId, pieId);
        String trimmedName = validName(name);
        if (pieRepository.existsByUserIdAndNameAndIdNot(userId, trimmedName, pieId)) {
            throw new DuplicatePieNameException("You already have a pie called " + trimmedName);
        }
        validateSlices(slices);

        pie.setName(trimmedName);
        if (visibility != null) {
            setVisibility(pie, visibility);
        }
        pie.getSlices().clear();
        // Hibernate runs inserts before deletes when it saves. Without this flush, keeping a charity
        // in the pie would insert its new slice while the old one still exists, breaking UNIQUE (pie_id, charity_id).
        pieRepository.flush();
        addSlices(pie, slices);
        return pie;
    }

    @Transactional
    public void deletePie(Long userId, Long pieId) {
        pieRepository.delete(findOwnedPie(userId, pieId));
    }

    // ----- Sharing -----

    // Public pies that can be donated through, for the /pies page
    public List<Pie> publicPies(PublicPieSort sort, int limit) {
        return switch (sort) {
            case POPULAR -> pieRepository.findPublicMostCopied(Limit.of(limit));
            case NEW -> pieRepository.findPublicNewest(Limit.of(limit));
        };
    }

    // Project Charity's own pies, one per common cause, for the Curated tab
    public List<Pie> curatedPies() {
        return pieRepository.findCurated();
    }

    // Anyone logged in can see a public pie. A private one looks like it doesn't exist.
    public Pie getPublicPie(Long pieId) {
        return pieRepository.findByIdAndVisibility(pieId, PieVisibility.PUBLIC)
                .orElseThrow(() -> new PieNotFoundException("Pie not found: " + pieId));
    }

    // How many pies were copied from each of these pies, including 0 for pies never copied
    public Map<Long, Long> copyCounts(Collection<Long> pieIds) {
        if (pieIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> counts = pieRepository.countCopies(pieIds).stream()
                .collect(Collectors.toMap(PieCopyCount::pieId, PieCopyCount::copies));
        return pieIds.stream().distinct()
                .collect(Collectors.toMap(id -> id, id -> counts.getOrDefault(id, 0L)));
    }

    // ----- Donating -----

    // Splits the amount across the pie's charities and donates to each. All or nothing: if any
    // donation fails, the whole method rolls back, so no money moves.
    @Transactional
    public List<Transaction> donateViaPie(Long userId, Long pieId, int amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        Pie pie = findOwnedPie(userId, pieId);

        // A charity deleting its account removes its slice, so a saved pie can stop adding up to 100
        if (totalPercentage(pie.getSlices()) != 100) {
            throw new InvalidPieException("This pie needs updating: its slices no longer add up to 100%");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        int balance = user.getBalancePence() == null ? 0 : user.getBalancePence();
        if (amount > balance) {
            throw new InsufficientFundsException("Not enough funds");
        }

        List<PieSlice> slices = pie.getSlices();
        int[] shares = split(amount, slices.stream().map(PieSlice::getPercentage).toList());

        List<Transaction> donations = new ArrayList<>();
        for (int i = 0; i < slices.size(); i++) {
            if (shares[i] > 0) {
                donations.add(transactionService.donate(userId, slices.get(i).getCharity().getId(), shares[i]));
            }
        }
        return donations;
    }

    // Splits an amount by percentages in whole pence. Each share is rounded down, and the pence
    // left over go to the largest slice so the shares always add up to the amount.
    // e.g. 10p at 33/33/34 -> 3, 3, 4
    static int[] split(int amount, List<Integer> percentages) {
        int[] shares = new int[percentages.size()];
        int allocated = 0;
        int largest = 0;
        for (int i = 0; i < percentages.size(); i++) {
            shares[i] = amount * percentages.get(i) / 100;
            allocated += shares[i];
            if (percentages.get(i) > percentages.get(largest)) {
                largest = i;
            }
        }
        shares[largest] += amount - allocated;
        return shares;
    }

    // Records when a pie becomes public, so the newest shares can be listed first
    private static void setVisibility(Pie pie, PieVisibility visibility) {
        if (visibility == PieVisibility.PUBLIC && pie.getVisibility() != PieVisibility.PUBLIC) {
            pie.setSharedAt(Instant.now());
        }
        pie.setVisibility(visibility);
    }

    private Pie findOwnedPie(Long userId, Long pieId) {
        return pieRepository.findByIdAndUserId(pieId, userId)
                .orElseThrow(() -> new PieNotFoundException("Pie not found: " + pieId));
    }

    private String validName(String name) {
        if (name == null || name.isBlank()) {
            throw new InvalidPieException("Give your pie a name");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 50) {
            throw new InvalidPieException("Pie names can be at most 50 characters");
        }
        return trimmed;
    }

    private void validateSlices(List<PieSliceRequest> slices) {
        if (slices == null || slices.isEmpty()) {
            throw new InvalidPieException("A pie needs at least one charity");
        }
        if (slices.size() > MAX_SLICES) {
            throw new InvalidPieException("A pie can have at most " + MAX_SLICES + " charities");
        }
        Set<Long> charityIds = new HashSet<>();
        int total = 0;
        for (PieSliceRequest slice : slices) {
            if (slice.charityId() == null) {
                throw new InvalidPieException("Every slice needs a charity");
            }
            if (slice.percentage() == null || slice.percentage() < 1 || slice.percentage() > 100) {
                throw new InvalidPieException("Each slice must be between 1% and 100%");
            }
            if (!charityIds.add(slice.charityId())) {
                throw new InvalidPieException("Each charity can only appear once in a pie");
            }
            total += slice.percentage();
        }
        if (total != 100) {
            throw new InvalidPieException("Slices must add up to 100%, not " + total + "%");
        }
    }

    private void addSlices(Pie pie, List<PieSliceRequest> slices) {
        for (PieSliceRequest slice : slices) {
            Charity charity = charityRepository.findById(slice.charityId())
                    .orElseThrow(() -> new CharityNotFoundException("Charity not found: " + slice.charityId()));
            pie.getSlices().add(new PieSlice(pie, charity, slice.percentage()));
        }
    }

    private int totalPercentage(List<PieSlice> slices) {
        return slices.stream().mapToInt(PieSlice::getPercentage).sum();
    }
}
