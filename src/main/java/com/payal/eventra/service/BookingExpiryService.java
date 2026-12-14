package com.payal.eventra.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.payal.eventra.entity.Booking;
import com.payal.eventra.entity.BookingSeat;
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.enums.BookingStatus;
import com.payal.eventra.enums.SeatStatus;
import com.payal.eventra.repository.BookingRepository;
import com.payal.eventra.repository.BookingSeatRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class BookingExpiryService {

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;

    @Transactional
    public boolean expire(Long bookingId, LocalDateTime now) {
        Booking booking = bookingRepository.findById(bookingId).orElse(null);

        // check again: it may have changed since the job found it
        if (booking == null
                || booking.getStatus() != BookingStatus.PENDING
                || booking.getExpiresAt() == null
                || !booking.getExpiresAt().isBefore(now)) {
            return false;
        }

        for (BookingSeat link : bookingSeatRepository.findByBookingIdWithSeat(bookingId)) {
            ShowSeat seat = link.getShowSeat();

            // do not free a seat that someone else has since held or booked
            if (seat.getStatus() == SeatStatus.HELD
                    && seat.getHeldUntil() != null
                    && seat.getHeldUntil().isBefore(now)) {
                seat.setStatus(SeatStatus.AVAILABLE);
                seat.setHeldUntil(null);
            }
        }

        booking.setStatus(BookingStatus.CANCELLED);
        return true;
    }
}
