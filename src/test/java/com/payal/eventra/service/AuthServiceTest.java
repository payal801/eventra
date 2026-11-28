package com.payal.eventra.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.payal.eventra.dto.AuthResponse;
import com.payal.eventra.dto.LoginRequest;
import com.payal.eventra.dto.RegisterRequest;
import com.payal.eventra.dto.UserResponse;
import com.payal.eventra.entity.User;
import com.payal.eventra.enums.Role;
import com.payal.eventra.exception.ConflictException;
import com.payal.eventra.exception.UnauthorizedException;
import com.payal.eventra.repository.UserRepository;
import com.payal.eventra.security.JwtService;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    private RegisterRequest registerRequest(String name, String email, String password, String role) {
        RegisterRequest request = new RegisterRequest();
        request.setName(name);
        request.setEmail(email);
        request.setPassword(password);
        request.setRole(role);
        return request;
    }

    private User existingUser() {
        return User.builder()
                .id(2L)
                .name("Payal Khot")
                .email("payal@example.com")
                .passwordHash("stored-hash")
                .role(Role.USER)
                .build();
    }

    @Test
    void register_savesLowercaseEmailAndHashedPassword() {
        // Arrange
        RegisterRequest request = registerRequest("  Payal Khot ", "  Payal@Example.COM ", "Secret123", null);

        when(userRepository.existsByEmail("payal@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret123")).thenReturn("hashed-secret");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(5L);
            return saved;
        });

        // Act
        UserResponse response = authService.register(request);

        // Assert
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User saved = captor.getValue();

        assertEquals("payal@example.com", saved.getEmail());
        assertEquals("Payal Khot", saved.getName());
        assertEquals("hashed-secret", saved.getPasswordHash());
        assertNotEquals("Secret123", saved.getPasswordHash());
        assertEquals(Role.USER, saved.getRole());

        assertEquals(5L, response.getId());
        assertEquals("payal@example.com", response.getEmail());
    }

    @Test
    void register_withOrganizerRole_savesOrganizer() {
        RegisterRequest request = registerRequest("Rahul", "rahul@example.com", "Secret123", "ORGANIZER");

        when(userRepository.existsByEmail("rahul@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret123")).thenReturn("hashed-secret");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = authService.register(request);

        assertEquals(Role.ORGANIZER, response.getRole());
    }

    @Test
    void register_duplicateEmail_throwsConflictAndSavesNothing() {
        RegisterRequest request = registerRequest("Payal", "payal@example.com", "Secret123", null);

        when(userRepository.existsByEmail("payal@example.com")).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> authService.register(request));

        assertEquals("Email is already registered", exception.getMessage());
        verify(userRepository, never()).save(any());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    void login_validCredentials_returnsToken() {
        User user = existingUser();

        LoginRequest request = new LoginRequest();
        request.setEmail("  PAYAL@Example.com ");
        request.setPassword("Secret123");

        when(userRepository.findByEmail("payal@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Secret123", "stored-hash")).thenReturn(true);
        when(jwtService.generateToken(user)).thenReturn("fake-token");
        when(jwtService.getExpirationSeconds()).thenReturn(3600L);

        AuthResponse response = authService.login(request);

        assertEquals("fake-token", response.getToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(3600L, response.getExpiresInSeconds());
        assertEquals("payal@example.com", response.getUser().getEmail());
    }

    @Test
    void login_unknownEmail_throwsUnauthorized() {
        LoginRequest request = new LoginRequest();
        request.setEmail("nobody@example.com");
        request.setPassword("Secret123");

        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        UnauthorizedException exception = assertThrows(UnauthorizedException.class,
                () -> authService.login(request));

        assertEquals("Invalid email or password", exception.getMessage());
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void login_wrongPassword_throwsSameUnauthorizedMessage() {
        LoginRequest request = new LoginRequest();
        request.setEmail("payal@example.com");
        request.setPassword("WrongPass999");

        when(userRepository.findByEmail("payal@example.com")).thenReturn(Optional.of(existingUser()));
        when(passwordEncoder.matches("WrongPass999", "stored-hash")).thenReturn(false);

        UnauthorizedException exception = assertThrows(UnauthorizedException.class,
                () -> authService.login(request));

        assertEquals("Invalid email or password", exception.getMessage());
        verify(jwtService, never()).generateToken(any());
    }

    @Test
    void getCurrentUser_existingUser_returnsUser() {
        when(userRepository.findById(2L)).thenReturn(Optional.of(existingUser()));

        UserResponse response = authService.getCurrentUser(2L);

        assertEquals("payal@example.com", response.getEmail());
        assertEquals(Role.USER, response.getRole());
    }

    @Test
    void getCurrentUser_deletedUser_throwsUnauthorized() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        UnauthorizedException exception = assertThrows(UnauthorizedException.class,
                () -> authService.getCurrentUser(99L));

        assertEquals("User no longer exists", exception.getMessage());
    }
}
