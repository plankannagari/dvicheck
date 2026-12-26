package com.dvicheck.backend.service;

import com.dvicheck.backend.config.ReferralProperties;
import com.dvicheck.backend.dto.UpdatePreferencesRequest;
import com.dvicheck.backend.dto.UserProfileDto;
import com.dvicheck.backend.exception.DvicheckException;
import com.dvicheck.backend.model.User;
import com.dvicheck.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {

    private final UserRepository userRepository;
    private final AccessPolicy accessPolicy;
    private final ReferralProperties referralProperties;

    @Transactional(readOnly = true)
    public UserProfileDto getProfile(UUID userId) {
        User user = findById(userId);
        return toProfileDto(user);
    }

    @Transactional
    public UserProfileDto updatePreferences(UUID userId, UpdatePreferencesRequest req) {
        User user = findById(userId);

        if (req.householdSize() != null) {
            user.setHouseholdSize(req.householdSize());
        }
        if (req.currency() != null) {
            user.setCurrency(req.currency().toUpperCase());
        }
        if (req.notificationsEnabled() != null) {
            user.setNotificationsEnabled(req.notificationsEnabled());
        }
        if (req.budgetAmount() != null) {
            user.setBudgetAmount(req.budgetAmount());
        }

        User saved = userRepository.save(user);
        return toProfileDto(saved);
    }

    @Transactional
    public void savePushToken(UUID userId, String token) {
        User user = findById(userId);
        user.setPushToken(token);
        userRepository.save(user);
    }

    @Transactional
    public void completeOnboarding(UUID userId) {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> DvicheckException.notFound("User"));
        user.setOnboardingCompleted(true);
        userRepository.save(user);
        log.info("Onboarding completed for user: {}", userId);
    }

    private UserProfileDto toProfileDto(User user) {
        return new UserProfileDto(
            user.getId(),
            user.getPhone(),
            user.getHouseholdSize(),
            user.getCurrency(),
            user.getNotificationsEnabled(),
            user.getCreatedAt(),
            user.getBudgetAmount(),
            user.getOnboardingCompleted(),
            accessPolicy.hasFullAccess(user),
            accessPolicy.monetizationEnabled(),
            referralProperties.enabled()
        );
    }

    @Transactional
    public User findOrCreateByPhone(String phone) {
        return userRepository.findByPhone(phone)
                .orElseGet(() -> userRepository.save(User.builder().phone(phone).build()));
    }

    /** For auth paths that must answer 401 (not 404) when the user is gone. */
    @Transactional(readOnly = true)
    public Optional<User> findOptionalById(UUID id) {
        return userRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public User findById(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> DvicheckException.notFound("User"));
    }

    @Transactional(readOnly = true)
    public User findByPhone(String phone) {
        return userRepository.findByPhone(phone)
                .orElseThrow(() -> DvicheckException.notFound("User"));
    }
}
