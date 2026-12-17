package com.watchparty.core.service.impl;

import com.watchparty.core.service.AuthService;

import com.watchparty.contracts.dto.AuthResponse;
import com.watchparty.contracts.dto.LoginRequest;
import com.watchparty.contracts.dto.SignupRequest;
import com.watchparty.contracts.enums.SubscriptionStatus;
import com.watchparty.core.domain.PhoneInviteValidator;
import com.watchparty.core.entity.UserDocument;
import com.watchparty.core.repository.UserRepository;
import com.watchparty.core.service.SubscriptionService;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final SubscriptionService subscriptionService;
    private final PhoneInviteValidator phoneInviteValidator;

    public AuthServiceImpl(UserRepository userRepository,
                       SubscriptionService subscriptionService,
                       PhoneInviteValidator phoneInviteValidator) {
        this.userRepository = userRepository;
        this.subscriptionService = subscriptionService;
        this.phoneInviteValidator = phoneInviteValidator;
    }

    @Override
    public AuthResponse signup(SignupRequest request) {
        String e164 = phoneInviteValidator.sanitizeAndValidate(request.getPhoneNumber());
        SubscriptionStatus subStatus = request.getSubscriptionStatus() != null ? request.getSubscriptionStatus() : SubscriptionStatus.SUBSCRIBED;

        Optional<UserDocument> existing = userRepository.findByPhoneNumberE164(e164);
        UserDocument user;
        if (existing.isPresent()) {
            user = existing.get();
            user.setFullName(request.getFullName());
            user.setSubscriptionStatus(subStatus);
            user.setUpdatedAt(Instant.now());
        } else {
            String userId = "usr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
            user = UserDocument.builder()
                    .id(userId)
                    .fullName(request.getFullName())
                    .phoneNumberE164(e164)
                    .subscriptionStatus(subStatus)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
        }

        userRepository.save(user);
        subscriptionService.setSubscription(user.getId(), subStatus);

        String token = "jwt_" + UUID.randomUUID().toString().replace("-", "");
        return AuthResponse.builder()
                .userId(user.getId())
                .fullName(user.getFullName())
                .phoneNumber(user.getPhoneNumberE164())
                .subscriptionStatus(user.getSubscriptionStatus())
                .token(token)
                .build();
    }

    @Override
    public AuthResponse login(LoginRequest request) {
        String e164 = phoneInviteValidator.sanitizeAndValidate(request.getPhoneNumber());

        UserDocument user = userRepository.findByPhoneNumberE164(e164).orElseGet(() -> {
            // Auto-provision demo account for quick mobile testing if not yet registered
            String userId = "usr_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
            UserDocument newUser = UserDocument.builder()
                    .id(userId)
                    .fullName("User " + e164.substring(Math.max(0, e164.length() - 4)))
                    .phoneNumberE164(e164)
                    .subscriptionStatus(SubscriptionStatus.SUBSCRIBED)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();
            return userRepository.save(newUser);
        });

        subscriptionService.setSubscription(user.getId(), user.getSubscriptionStatus());

        String token = "jwt_" + UUID.randomUUID().toString().replace("-", "");
        return AuthResponse.builder()
                .userId(user.getId())
                .fullName(user.getFullName())
                .phoneNumber(user.getPhoneNumberE164())
                .subscriptionStatus(user.getSubscriptionStatus())
                .token(token)
                .build();
    }

    @Override
    public Optional<UserDocument> getUser(String userId) {
        return userRepository.findById(userId);
    }
}
