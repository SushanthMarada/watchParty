package com.watchparty.core.service;

import com.watchparty.contracts.dto.AuthResponse;
import com.watchparty.contracts.dto.LoginRequest;
import com.watchparty.contracts.dto.SignupRequest;
import com.watchparty.core.entity.UserDocument;

import java.util.Optional;

public interface AuthService {

    AuthResponse signup(SignupRequest request);

    AuthResponse login(LoginRequest request);

    Optional<UserDocument> getUser(String userId);
}
