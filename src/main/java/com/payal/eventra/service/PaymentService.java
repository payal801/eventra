package com.payal.eventra.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.payal.eventra.dto.PaymentResponse;
import com.payal.eventra.entity.Booking;
import com.payal.eventra.entity.BookingSeat;
import com.payal.eventra.entity.Payment;
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.enums.BookingStatus;
import com.payal.eventra.enums.SeatStatus;
import com.payal.eventra.exception.ConflictException;
import com.payal.eventra.exception.ForbiddenException;
import com.payal.eventra.exception.ResourceNotFoundException;
import com.payal.eventra.repository.BookingRepository;
import com.payal.eventra.repository.BookingSeatRepository;
import com.payal.eventra.repository.PaymentRepository;
import com.payal.eventra.security.AuthenticatedUser;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final PaymentRepository paymentRepository;

    @Transactional
    public PaymentResponse pay(Long bookingId, AuthenticatedUser principal) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Booking not found with id " + bookingId));

        if (!booking.getUser().getId().equals(principal.getId())) {
            throw new ForbiddenException("You can only pay for your own booking");
        }
        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            throw new ConflictException("This booking is already paid");
        }
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new ConflictException("This booking was cancelled");
        }

        LocalDateTime now = LocalDateTime.now();
        if (booking.getExpiresAt() == null || !booking.getExpiresAt().isAfter(now)) {
            throw new ConflictException("Your hold has expired. Please select the seats again");
        }
        if (!booking.getShow().getStartTime().isAfter(now)) {
            throw new ConflictException("This show has already started");
        }

        List<ShowSeat> seats = bookingSeatRepository.findByBookingIdWithSeat(bookingId)
                .stream()
                .map(BookingSeat::getShowSeat)
                .toList();

        boolean allHeld = !seats.isEmpty() && seats.stream().allMatch(seat ->
                seat.getStatus() == SeatStatus.HELD
                        && seat.getHeldUntil() != null
                        && seat.getHeldUntil().isAfter(now));
        if (!allHeld) {
            throw new ConflictException("Your seats are no longer held. Please select them again");
        }

        for (ShowSeat seat : seats) {
            seat.setStatus(SeatStatus.BOOKED);
            seat.setHeldUntil(null);
        }
        booking.setStatus(BookingStatus.CONFIRMED);

        Payment payment = paymentRepository.save(Payment.builder()
                .booking(booking)
                .amount(booking.getTotalAmount())
                .status("SUCCESS")
                .transactionRef("MOCK-" + UUID.randomUUID())
                .build());

        return PaymentResponse.builder()
                .bookingId(booking.getId())
                .bookingStatus(booking.getStatus())
                .amount(payment.getAmount())
                .transactionRef(payment.getTransactionRef())
                .paidAt(payment.getPaidAt())
                .seats(seats.stream().map(ShowSeat::getSeatLabel).toList())
                .build();
    }
}