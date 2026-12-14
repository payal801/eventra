package com.payal.eventra.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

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
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.enums.BookingStatus;
import com.payal.eventra.enums.SeatStatus;
import com.payal.eventra.repository.BookingRepository;
import com.payal.eventra.repository.BookingSeatRepository;

@ExtendWith(MockitoExtension.class)
class BookingExpiryServiceTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private BookingSeatRepository bookingSeatRepository;

    @InjectMocks
    private BookingExpiryService service;

    private final LocalDateTime now = LocalDateTime.now();

    private Booking booking(BookingStatus status, LocalDateTime expiresAt) {
        Booking booking = Booking.builder().id(1L).status(status).expiresAt(expiresAt).build();
        when(bookingRepository.findById(1L)).thenReturn(Optional.of(booking));
        return booking;
    }

    private ShowSeat heldSeat(LocalDateTime heldUntil) {
        ShowSeat seat = ShowSeat.builder().status(SeatStatus.HELD).heldUntil(heldUntil).build();
        when(bookingSeatRepository.findByBookingIdWithSeat(1L))
                .thenReturn(List.of(BookingSeat.builder().showSeat(seat).build()));
        return seat;
    }

    @Test
    void expiredBooking_isCancelledAndSeatFreed() {
        Booking booking = booking(BookingStatus.PENDING, now.minusMinutes(1));
        ShowSeat seat = heldSeat(now.minusMinutes(1));

        assertTrue(service.expire(1L, now));

        assertEquals(BookingStatus.CANCELLED, booking.getStatus());
        assertEquals(SeatStatus.AVAILABLE, seat.getStatus());
        assertNull(seat.getHeldUntil());
    }

    @Test
    void seatHeldAgainBySomeoneElse_staysHeld() {
        Booking booking = booking(BookingStatus.PENDING, now.minusMinutes(1));
        ShowSeat seat = heldSeat(now.plusMinutes(4));

        assertTrue(service.expire(1L, now));

        assertEquals(BookingStatus.CANCELLED, booking.getStatus());
        assertEquals(SeatStatus.HELD, seat.getStatus());
    }

    @Test
    void confirmedBooking_isNotTouched() {
        Booking booking = booking(BookingStatus.CONFIRMED, now.minusMinutes(1));

        assertFalse(service.expire(1L, now));

        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        verifyNoInteractions(bookingSeatRepository);
    }

    @Test
    void holdStillRunning_isNotTouched() {
        Booking booking = booking(BookingStatus.PENDING, now.plusMinutes(2));

        assertFalse(service.expire(1L, now));

        assertEquals(BookingStatus.PENDING, booking.getStatus());
        verifyNoInteractions(bookingSeatRepository);
    }
}