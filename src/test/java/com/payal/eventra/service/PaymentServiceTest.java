package com.payal.eventra.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.payal.eventra.entity.Booking;
import com.payal.eventra.entity.BookingSeat;
import com.payal.eventra.entity.Payment;
import com.payal.eventra.entity.Show;
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.entity.User;
import com.payal.eventra.enums.BookingStatus;
import com.payal.eventra.enums.Role;
import com.payal.eventra.enums.SeatStatus;
import com.payal.eventra.exception.ConflictException;
import com.payal.eventra.exception.ForbiddenException;
import com.payal.eventra.repository.BookingRepository;
import com.payal.eventra.repository.BookingSeatRepository;
import com.payal.eventra.repository.PaymentRepository;
import com.payal.eventra.security.AuthenticatedUser;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private BookingSeatRepository bookingSeatRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @InjectMocks
    private PaymentService service;

    private final AuthenticatedUser payal =
            new AuthenticatedUser(2L, "payal@example.com", Role.USER);

    private Booking booking(BookingStatus status, int minutesLeft) {
        Booking booking = Booking.builder()
                .id(1L)
                .user(User.builder().id(2L).build())
                .show(Show.builder().startTime(LocalDateTime.now().plusDays(1)).build())
                .totalAmount(new BigDecimal("500.00"))
                .status(status)
                .expiresAt(LocalDateTime.now().plusMinutes(minutesLeft))
                .build();
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(booking));
        return booking;
    }

    private ShowSeat seat(SeatStatus status) {
        ShowSeat seat = ShowSeat.builder()
                .seatLabel("A1")
                .status(status)
                .heldUntil(LocalDateTime.now().plusMinutes(4))
                .build();
        when(bookingSeatRepository.findByBookingIdWithSeat(1L))
                .thenReturn(List.of(BookingSeat.builder().showSeat(seat).build()));
        return seat;
    }

    @Test
    void validHold_isConfirmedAndSeatBooked() {
        Booking booking = booking(BookingStatus.PENDING, 4);
        ShowSeat seat = seat(SeatStatus.HELD);
        when(paymentRepository.save(any(Payment.class)))
                .thenAnswer(call -> call.getArgument(0));

        service.pay(1L, payal);

        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        assertEquals(SeatStatus.BOOKED, seat.getStatus());
        assertNull(seat.getHeldUntil());
    }

    @Test
    void otherUsersBooking_isForbidden() {
        booking(BookingStatus.PENDING, 4);
        AuthenticatedUser rahul =
                new AuthenticatedUser(3L, "rahul@example.com", Role.USER);

        assertThrows(ForbiddenException.class, () -> service.pay(1L, rahul));
        verifyNoInteractions(paymentRepository);
    }

    @Test
    void expiredHold_isRejected() {
        booking(BookingStatus.PENDING, -1);

        assertThrows(ConflictException.class, () -> service.pay(1L, payal));
        verifyNoInteractions(paymentRepository);
    }

    @Test
    void paidBooking_cannotBePaidAgain() {
        booking(BookingStatus.CONFIRMED, 4);

        assertThrows(ConflictException.class, () -> service.pay(1L, payal));
        verifyNoInteractions(paymentRepository);
    }

    @Test
    void seatNoLongerHeld_isRejected() {
        booking(BookingStatus.PENDING, 4);
        seat(SeatStatus.AVAILABLE);

        assertThrows(ConflictException.class, () -> service.pay(1L, payal));
        verifyNoInteractions(paymentRepository);
    }
}