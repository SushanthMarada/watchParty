package com.watchparty.core.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.watchparty.contracts.dto.AuthResponse;
import com.watchparty.contracts.dto.LoginRequest;
import com.watchparty.contracts.dto.SignupRequest;
import com.watchparty.contracts.enums.SubscriptionStatus;
import com.watchparty.core.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private AuthService authService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        AuthController authController = new AuthController(authService);
        GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler();

        mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setControllerAdvice(exceptionHandler)
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/auth/signup should create user and return 201")
    void testSignupEndpoint() throws Exception {
        SignupRequest req = SignupRequest.builder()
                .fullName("Jordan Lee")
                .phoneNumber("+14155552671")
                .subscriptionStatus(SubscriptionStatus.SUBSCRIBED)
                .build();

        AuthResponse res = AuthResponse.builder()
                .userId("usr_jordan_1")
                .fullName("Jordan Lee")
                .phoneNumber("+14155552671")
                .subscriptionStatus(SubscriptionStatus.SUBSCRIBED)
                .token("jwt_sample")
                .build();

        when(authService.signup(any())).thenReturn(res);

        mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value("usr_jordan_1"))
                .andExpect(jsonPath("$.subscriptionStatus").value("SUBSCRIBED"));
    }

    @Test
    @DisplayName("POST /api/v1/auth/login should authenticate and return 200")
    void testLoginEndpoint() throws Exception {
        LoginRequest req = new LoginRequest("+14155552671");
        AuthResponse res = AuthResponse.builder()
                .userId("usr_jordan_1")
                .fullName("Jordan Lee")
                .phoneNumber("+14155552671")
                .subscriptionStatus(SubscriptionStatus.SUBSCRIBED)
                .token("jwt_sample")
                .build();

        when(authService.login(any())).thenReturn(res);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("usr_jordan_1"));
    }
}
