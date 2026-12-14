package com.example.project_charity.service;

import com.example.project_charity.model.Charity;
import com.example.project_charity.model.SavedCharity;
import com.example.project_charity.repository.CharityRepository;
import com.example.project_charity.repository.SavedCharityRepository;
import com.example.project_charity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// The charities a user has saved. Saving and unsaving are idempotent, so a double click does no harm.
@Service
@RequiredArgsConstructor
public class SavedCharityService {

    private final SavedCharityRepository savedCharityRepository;
    private final CharityRepository charityRepository;
    private final UserRepository userRepository;

    @Transactional
    public void save(Long userId, Long charityId) {
        Charity charity = charityRepository.findById(charityId)
                .orElseThrow(() -> new CharityNotFoundException("Charity not found"));
        if (savedCharityRepository.existsByUserIdAndCharityId(userId, charityId)) {
            return;
        }
        savedCharityRepository.save(new SavedCharity(userRepository.getReferenceById(userId), charity));
        userRepository.recordMilestone(userId, Milestone.SAVED_CHARITY.name());   // a Getting started step
    }

    @Transactional
    public void unsave(Long userId, Long charityId) {
        savedCharityRepository.deleteByUserIdAndCharityId(userId, charityId);
    }

    @Transactional(readOnly = true)
    public List<Charity> savedCharities(Long userId) {
        return savedCharityRepository.findByUserIdNewestFirst(userId).stream()
                .map(SavedCharity::getCharity)
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean isSaved(Long userId, Long charityId) {
        return savedCharityRepository.existsByUserIdAndCharityId(userId, charityId);
    }
}
