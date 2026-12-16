package com.peertutoring.service.impl;

import com.peertutoring.dto.request.LoginRequest;
import com.peertutoring.dto.request.RegisterRequest;
import com.peertutoring.dto.response.AuthResponse;
import com.peertutoring.dto.response.UserResponse;
import com.peertutoring.entity.User;
import com.peertutoring.enums.Role;
import com.peertutoring.exception.ConflictException;
import com.peertutoring.repository.UserRepository;
import com.peertutoring.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthServiceImpl authService;

    @Test
    void registerHashesPasswordAndReturnsJwt() {
        RegisterRequest request = new RegisterRequest("Rahul Sharma", "Rahul@Example.com", "StrongPass123", Role.TUTOR);
        when(userRepository.existsByEmailIgnoreCase("rahul@example.com")).thenReturn(false);
        when(passwordEncoder.encode("StrongPass123")).thenReturn("$2a$10$hashedValue");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jwtService.generateToken(any(User.class))).thenReturn("jwt-token-123");
        when(jwtService.getExpirationSeconds()).thenReturn(3600L);

        AuthResponse response = authService.register(request);

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(userCaptor.capture());
        User savedUser = userCaptor.getValue();

        assertThat(savedUser.getEmail()).isEqualTo("rahul@example.com");
        assertThat(savedUser.getPassword()).isEqualTo("$2a$10$hashedValue");
        assertThat(savedUser.getRole()).isEqualTo(Role.TUTOR);
        assertThat(response.accessToken()).isEqualTo("jwt-token-123");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.user().email()).isEqualTo("rahul@example.com");
    }

    @Test
    void registerRejectsDuplicateEmail() {
        RegisterRequest request = new RegisterRequest("Rahul", "rahul@example.com", "StrongPass123", Role.TUTOR);
        when(userRepository.existsByEmailIgnoreCase("rahul@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already exists");

        verify(userRepository, never()).save(any());
    }

    @Test
    void loginRejectsBadCredentials() {
        LoginRequest request = new LoginRequest("rahul@example.com", "WrongPassword");
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void getCurrentUserReturnsUserDetails() {
        User user = new User("Student A", "studenta@example.com", "hashed", Role.LEARNER);
        when(userRepository.findByEmailIgnoreCase("studenta@example.com")).thenReturn(Optional.of(user));

        UserResponse response = authService.getCurrentUser("studenta@example.com");

        assertThat(response.name()).isEqualTo("Student A");
        assertThat(response.email()).isEqualTo("studenta@example.com");
        assertThat(response.role()).isEqualTo(Role.LEARNER);
    }
}
