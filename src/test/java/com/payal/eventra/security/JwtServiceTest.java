package com.payal.eventra.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.payal.eventra.entity.User;
import com.payal.eventra.enums.Role;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;

class JwtServiceTest {

    private static final String SECRET =
            "unit-test-secret-key-that-is-long-enough-for-hmac-sha-512-signing-1234567890";
    private static final String OTHER_SECRET =
            "a-completely-different-secret-key-for-the-wrong-key-test-0987654321-abcdef";

    private JwtService jwtService;
    private User user;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(SECRET, 3600000L);
        user = User.builder()
                .id(2L)
                .name("Payal Khot")
                .email("payal@example.com")
                .passwordHash("hash")
                .role(Role.USER)
                .build();
    }

    @Test
    void generateToken_containsEmailUserIdAndRole() {
        String token = jwtService.generateToken(user);

        Claims claims = jwtService.parseClaims(token);

        assertEquals("payal@example.com", claims.getSubject());
        assertEquals(2L, ((Number) claims.get("userId")).longValue());
        assertEquals("USER", claims.get("role", String.class));
    }

    @Test
    void generateToken_expiresAfterConfiguredTime() {
        String token = jwtService.generateToken(user);

        Claims claims = jwtService.parseClaims(token);
        long lifetimeMs = claims.getExpiration().getTime() - claims.getIssuedAt().getTime();

        assertEquals(3600000L, lifetimeMs);
        assertEquals(3600L, jwtService.getExpirationSeconds());
    }

    @Test
    void isValid_freshToken_returnsTrue() {
        String token = jwtService.generateToken(user);

        assertTrue(jwtService.isValid(token));
    }

    @Test
    void isValid_garbageToken_returnsFalse() {
        assertFalse(jwtService.isValid("hello"));
        assertFalse(jwtService.isValid(""));
    }

    @Test
    void isValid_tamperedToken_returnsFalse() {
        String token = jwtService.generateToken(user);

        int middle = token.length() / 2;
        char original = token.charAt(middle);
        char changed = (original == 'A') ? 'B' : 'A';
        String tampered = token.substring(0, middle) + changed + token.substring(middle + 1);

        assertFalse(jwtService.isValid(tampered));
    }

    @Test
    void isValid_tokenSignedWithOtherSecret_returnsFalse() {
        JwtService otherService = new JwtService(OTHER_SECRET, 3600000L);
        String tokenFromOtherServer = otherService.generateToken(user);

        assertFalse(jwtService.isValid(tokenFromOtherServer));
    }

    @Test
    void parseClaims_expiredToken_throwsExpiredJwtException() {
        // a negative lifetime creates a token that is already expired
        JwtService shortLived = new JwtService(SECRET, -1000L);
        String token = shortLived.generateToken(user);

        assertThrows(ExpiredJwtException.class, () -> shortLived.parseClaims(token));
        assertFalse(shortLived.isValid(token));
    }
}