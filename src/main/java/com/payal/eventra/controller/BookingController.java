package com.payal.eventra.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.payal.eventra.dto.BookingResponse;
import com.payal.eventra.dto.HoldRequest;
import com.payal.eventra.dto.PaymentResponse;
import com.payal.eventra.security.AuthenticatedUser;
import com.payal.eventra.service.BookingService;
import com.payal.eventra.service.PaymentService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;
    private final PaymentService paymentService;

    @PostMapping("/hold")
    public ResponseEntity<BookingResponse> hold(@Valid @RequestBody HoldRequest request,
                                                @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(bookingService.hold(request, principal));
    }

    @PostMapping("/{id}/pay")
    public ResponseEntity<PaymentResponse> pay(@PathVariable("id") Long id,
                                               @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(paymentService.pay(id, principal));
    }
}