package com.payal.eventra.exception;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import jakarta.persistence.OptimisticLockException;

class GlobalExceptionHandlerTest {

    private static final String SEATS_TAKEN_MESSAGE =
            "Some of these seats were just taken by another user. Please refresh the seat map and choose again.";

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request =
            new MockHttpServletRequest("POST", "/api/bookings/hold");

    @Test
    void springOptimisticLockFailure_returns409WithFriendlyMessage() {
        ResponseEntity<ApiError> response = handler.handleConcurrentChange(
                new OptimisticLockingFailureException("version changed"), request);

        assertEquals(409, response.getStatusCode().value());
        assertEquals(SEATS_TAKEN_MESSAGE, response.getBody().message());
        assertEquals("/api/bookings/hold", response.getBody().path());
    }

    @Test
    void jakartaOptimisticLockException_alsoReturns409() {
        ResponseEntity<ApiError> response = handler.handleConcurrentChange(
                new OptimisticLockException("stale seat"), request);

        assertEquals(409, response.getStatusCode().value());
        assertEquals(SEATS_TAKEN_MESSAGE, response.getBody().message());
    }

    @Test
    void conflictException_returns409WithItsOwnMessage() {
        ResponseEntity<ApiError> response = handler.handleConflict(
                new ConflictException("These seats are not available: A1"), request);

        assertEquals(409, response.getStatusCode().value());
        assertEquals("These seats are not available: A1", response.getBody().message());
    }

    @Test
    void notFoundException_returns404() {
        ResponseEntity<ApiError> response = handler.handleNotFound(
                new ResourceNotFoundException("Show not found with id 99"), request);

        assertEquals(404, response.getStatusCode().value());
        assertEquals("Show not found with id 99", response.getBody().message());
    }

    @Test
    void unexpectedError_returns500WithoutLeakingDetails() {
        ResponseEntity<ApiError> response = handler.handleOther(
                new RuntimeException("secret database details"), request);

        assertEquals(500, response.getStatusCode().value());
        assertEquals("Something went wrong. Please try again later.", response.getBody().message());
        assertFalse(response.getBody().message().contains("secret"));
    }
}
