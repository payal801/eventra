package com.payal.eventra.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.payal.eventra.dto.BookingResponse;
import com.payal.eventra.dto.HoldRequest;
import com.payal.eventra.dto.SeatResponse;
import com.payal.eventra.entity.Booking;
import com.payal.eventra.entity.BookingSeat;
import com.payal.eventra.entity.Show;
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.entity.User;
import com.payal.eventra.enums.BookingStatus;
import com.payal.eventra.enums.SeatStatus;
import com.payal.eventra.exception.BadRequestException;
import com.payal.eventra.exception.ConflictException;
import com.payal.eventra.exception.ResourceNotFoundException;
import com.payal.eventra.exception.UnauthorizedException;
import com.payal.eventra.repository.BookingRepository;
import com.payal.eventra.repository.BookingSeatRepository;
import com.payal.eventra.repository.ShowRepository;
import com.payal.eventra.repository.ShowSeatRepository;
import com.payal.eventra.repository.UserRepository;
import com.payal.eventra.security.AuthenticatedUser;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class BookingService {

    private static final long HOLD_MINUTES = 5;

    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final UserRepository userRepository;

    @Transactional
    public BookingResponse hold(HoldRequest request, AuthenticatedUser principal) {
        // 1. no seat id twice
        Set<Long> uniqueIds = new LinkedHashSet<>(request.getSeatIds());
        if (uniqueIds.size() != request.getSeatIds().size()) {
            throw new BadRequestException("Duplicate seat ids are not allowed");
        }

        // 2. the show exists and has not started
        Show show = showRepository.findById(request.getShowId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Show not found with id " + request.getShowId()));

        LocalDateTime now = LocalDateTime.now();
        if (!show.getStartTime().isAfter(now)) {
            throw new ConflictException("This show has already started");
        }

        // 3. the user still exists
        User user = userRepository.findById(principal.getId())
                .orElseThrow(() -> new UnauthorizedException("User no longer exists"));

        // 4. every seat belongs to this show
        List<ShowSeat> seats = new ArrayList<>(
                showSeatRepository.findByShowIdAndIdIn(show.getId(), uniqueIds));
        if (seats.size() != uniqueIds.size()) {
            throw new BadRequestException("One or more seats do not belong to this show");
        }
        seats.sort(Comparator.comparing(ShowSeat::getId));

        // 5. every seat is free
        List<String> unavailable = seats.stream()
                .filter(seat -> !isFree(seat, now))
                .map(ShowSeat::getSeatLabel)
                .toList();
        if (!unavailable.isEmpty()) {
            throw new ConflictException(
                    "These seats are not available: " + String.join(", ", unavailable));
        }

        // 6. hold the seats and add up the price
        LocalDateTime expiresAt = now.plusMinutes(HOLD_MINUTES);
        BigDecimal total = BigDecimal.ZERO;
        for (ShowSeat seat : seats) {
            seat.setStatus(SeatStatus.HELD);
            seat.setHeldUntil(expiresAt);
            total = total.add(seat.getPrice());
        }

        // 7. save the booking
        Booking booking = bookingRepository.save(Booking.builder()
                .user(user)
                .show(show)
                .totalAmount(total)
                .status(BookingStatus.PENDING)
                .expiresAt(expiresAt)
                .build());

        // 8. link the seats to the booking
        List<BookingSeat> links = seats.stream()
                .map(seat -> BookingSeat.builder()
                        .booking(booking)
                        .showSeat(seat)
                        .build())
                .toList();
        bookingSeatRepository.saveAll(links);

        return toResponse(booking, show, seats);
    }

    private boolean isFree(ShowSeat seat, LocalDateTime now) {
        if (seat.getStatus() == SeatStatus.AVAILABLE) {
            return true;
        }
        return seat.getStatus() == SeatStatus.HELD
                && seat.getHeldUntil() != null
                && seat.getHeldUntil().isBefore(now);
    }

    private BookingResponse toResponse(Booking booking, Show show, List<ShowSeat> seats) {
        List<SeatResponse> seatResponses = seats.stream()
                .map(seat -> SeatResponse.builder()
                        .id(seat.getId())
                        .seatLabel(seat.getSeatLabel())
                        .price(seat.getPrice())
                        .status(seat.getStatus())
                        .build())
                .toList();

        return BookingResponse.builder()
                .id(booking.getId())
                .showId(show.getId())
                .eventTitle(show.getEvent().getTitle())
                .venueName(show.getVenue().getName())
                .city(show.getVenue().getCity())
                .startTime(show.getStartTime())
                .status(booking.getStatus())
                .totalAmount(booking.getTotalAmount())
                .expiresAt(booking.getExpiresAt())
                .createdAt(booking.getCreatedAt())
                .seats(seatResponses)
                .build();
    }
}