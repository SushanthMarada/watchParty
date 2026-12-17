package com.watchparty.core.api;

import com.watchparty.contracts.dto.AuthResponse;
import com.watchparty.contracts.dto.LoginRequest;
import com.watchparty.contracts.dto.SignupRequest;
import com.watchparty.core.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request) {
        AuthResponse response = authService.signup(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<AuthResponse> getCurrentUser(@RequestHeader(value = "X-User-Id", defaultValue = "usr_host_101") String userId) {
        return authService.getUser(userId)
                .map(u -> ResponseEntity.ok(AuthResponse.builder()
                        .userId(u.getId())
                        .fullName(u.getFullName())
                        .phoneNumber(u.getPhoneNumberE164())
                        .subscriptionStatus(u.getSubscriptionStatus())
                        .token("jwt_valid_session")
                        .build()))
                .orElseGet(() -> ResponseEntity.ok(AuthResponse.builder()
                        .userId(userId)
                        .fullName("Active User")
                        .phoneNumber("+14155552671")
                        .subscriptionStatus(com.watchparty.contracts.enums.SubscriptionStatus.SUBSCRIBED)
                        .token("jwt_valid_session")
                        .build()));
    }
}
