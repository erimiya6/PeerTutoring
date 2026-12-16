package com.peertutoring.service;

import com.peertutoring.dto.request.LoginRequest;
import com.peertutoring.dto.request.RegisterRequest;
import com.peertutoring.dto.response.AuthResponse;
import com.peertutoring.dto.response.UserResponse;

/**
 * Handles user registration, login authentication, and fetching the current user's profile.
 */
public interface AuthService {

    AuthResponse register(RegisterRequest request);

    AuthResponse login(LoginRequest request);

    UserResponse getCurrentUser(String email);
}
