package com.watchparty.core.service;

import com.watchparty.contracts.dto.LoginRequest;
import com.watchparty.contracts.dto.SignupRequest;
import com.watchparty.contracts.enums.SubscriptionStatus;
import com.watchparty.core.domain.PhoneInviteValidator;
import com.watchparty.core.entity.UserDocument;
import com.watchparty.core.repository.UserRepository;
import com.watchparty.core.service.impl.AuthServiceImpl;
import com.watchparty.core.service.impl.SubscriptionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    private SubscriptionService subscriptionService;
    private PhoneInviteValidator phoneInviteValidator;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        subscriptionService = new SubscriptionServiceImpl();
        phoneInviteValidator = new PhoneInviteValidator();
        authService = new AuthServiceImpl(userRepository, subscriptionService, phoneInviteValidator);
    }

    @Test
    @DisplayName("Should successfully sign up new user with valid E.164 phone and subscription")
    void testSignup_NewUser_Success() {
        when(userRepository.findByPhoneNumberE164("+14155552671")).thenReturn(Optional.empty());

        SignupRequest req = SignupRequest.builder()
                .fullName("Jamie Chen")
                .phoneNumber("+14155552671")
                .subscriptionStatus(SubscriptionStatus.SUBSCRIBED)
                .build();

        var res = authService.signup(req);

        assertThat(res.getUserId()).startsWith("usr_");
        assertThat(res.getFullName()).isEqualTo("Jamie Chen");
        assertThat(res.getPhoneNumber()).isEqualTo("+14155552671");
        assertThat(res.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.SUBSCRIBED);
        assertThat(res.getToken()).startsWith("jwt_");

        verify(userRepository, times(1)).save(any(UserDocument.class));
    }

    @Test
    @DisplayName("Should successfully login user with registered phone number")
    void testLogin_ExistingUser_Success() {
        UserDocument existing = UserDocument.builder()
                .id("usr_existing_1")
                .fullName("Sam Wilson")
                .phoneNumberE164("+442071838750")
                .subscriptionStatus(SubscriptionStatus.SUBSCRIBED)
                .build();
        when(userRepository.findByPhoneNumberE164("+442071838750")).thenReturn(Optional.of(existing));

        LoginRequest req = new LoginRequest("+442071838750");
        var res = authService.login(req);

        assertThat(res.getUserId()).isEqualTo("usr_existing_1");
        assertThat(res.getFullName()).isEqualTo("Sam Wilson");
        assertThat(res.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.SUBSCRIBED);
    }
}
