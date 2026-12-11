package com.payal.eventra.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.payal.eventra.dto.BookingResponse;
import com.payal.eventra.dto.HoldRequest;
import com.payal.eventra.entity.Booking;
import com.payal.eventra.entity.BookingSeat;
import com.payal.eventra.entity.Event;
import com.payal.eventra.entity.Show;
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.entity.User;
import com.payal.eventra.entity.Venue;
import com.payal.eventra.enums.BookingStatus;
import com.payal.eventra.enums.Role;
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

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @Mock
    private ShowRepository showRepository;

    @Mock
    private ShowSeatRepository showSeatRepository;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private BookingSeatRepository bookingSeatRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private BookingService bookingService;

    @Captor
    private ArgumentCaptor<List<BookingSeat>> linksCaptor;

    private User payal;
    private Show show;
    private AuthenticatedUser principal;

    @BeforeEach
    void setUp() {
        payal = User.builder()
                .id(2L)
                .name("Payal Khot")
                .email("payal@example.com")
                .passwordHash("hash")
                .role(Role.USER)
                .build();

        User rahul = User.builder()
                .id(3L)
                .name("Rahul Organizer")
                .email("rahul@example.com")
                .passwordHash("hash")
                .role(Role.ORGANIZER)
                .build();

        Event event = Event.builder()
                .id(10L)
                .title("Standup Night")
                .category("Comedy")
                .organizer(rahul)
                .build();

        Venue venue = Venue.builder()
                .id(3L)
                .name("Mini Hall")
                .city("Pune")
                .address("FC Road, Pune")
                .totalRows(3)
                .seatsPerRow(4)
                .build();

        show = Show.builder()
                .id(20L)
                .event(event)
                .venue(venue)
                .startTime(LocalDateTime.now().plusDays(10))
                .basePrice(new BigDecimal("500.00"))
                .build();

        principal = new AuthenticatedUser(2L, "payal@example.com", Role.USER);
    }

    private HoldRequest request(Long showId, Long... seatIds) {
        HoldRequest request = new HoldRequest();
        request.setShowId(showId);
        request.setSeatIds(new ArrayList<>(Arrays.asList(seatIds)));
        return request;
    }

    private ShowSeat seat(Long id, String label, SeatStatus status, LocalDateTime heldUntil, String price) {
        return ShowSeat.builder()
                .id(id)
                .show(show)
                .seatLabel(label)
                .price(new BigDecimal(price))
                .status(status)
                .heldUntil(heldUntil)
                .build();
    }

    private void showAndUserExist() {
        when(showRepository.findById(20L)).thenReturn(Optional.of(show));
        when(userRepository.findById(2L)).thenReturn(Optional.of(payal));
    }

    private void bookingSaveAssignsId() {
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> {
            Booking saved = invocation.getArgument(0);
            saved.setId(100L);
            return saved;
        });
    }

    @Test
    void hold_availableSeats_holdsThemAndCreatesPendingBooking() {
        ShowSeat a1 = seat(1L, "A1", SeatStatus.AVAILABLE, null, "500.00");
        ShowSeat a2 = seat(2L, "A2", SeatStatus.AVAILABLE, null, "500.00");

        showAndUserExist();
        when(showSeatRepository.findByShowIdAndIdIn(eq(20L), any())).thenReturn(List.of(a1, a2));
        bookingSaveAssignsId();

        LocalDateTime before = LocalDateTime.now();
        BookingResponse response = bookingService.hold(request(20L, 1L, 2L), principal);
        LocalDateTime after = LocalDateTime.now();

        assertEquals(100L, response.getId());
        assertEquals(BookingStatus.PENDING, response.getStatus());
        assertEquals(new BigDecimal("1000.00"), response.getTotalAmount());
        assertEquals("Standup Night", response.getEventTitle());
        assertEquals("Mini Hall", response.getVenueName());

        assertFalse(response.getExpiresAt().isBefore(before.plusMinutes(5)));
        assertFalse(response.getExpiresAt().isAfter(after.plusMinutes(5)));

        assertEquals(SeatStatus.HELD, a1.getStatus());
        assertEquals(SeatStatus.HELD, a2.getStatus());
        assertEquals(response.getExpiresAt(), a1.getHeldUntil());
        assertEquals(response.getExpiresAt(), a2.getHeldUntil());

        assertEquals(2, response.getSeats().size());
        assertEquals("A1", response.getSeats().get(0).getSeatLabel());
        assertEquals(SeatStatus.HELD, response.getSeats().get(0).getStatus());

        verify(bookingSeatRepository).saveAll(linksCaptor.capture());
        assertEquals(2, linksCaptor.getValue().size());
    }

    @Test
    void hold_seatWithExpiredHold_canBeTakenOver() {
        ShowSeat a1 = seat(1L, "A1", SeatStatus.HELD, LocalDateTime.now().minusMinutes(1), "500.00");

        showAndUserExist();
        when(showSeatRepository.findByShowIdAndIdIn(eq(20L), any())).thenReturn(List.of(a1));
        bookingSaveAssignsId();

        BookingResponse response = bookingService.hold(request(20L, 1L), principal);

        assertEquals(BookingStatus.PENDING, response.getStatus());
        assertEquals(SeatStatus.HELD, a1.getStatus());
        assertTrue(a1.getHeldUntil().isAfter(LocalDateTime.now()));
    }

    @Test
    void hold_seatHeldBySomeoneElse_throwsConflictAndChangesNothing() {
        LocalDateTime originalHold = LocalDateTime.now().plusMinutes(3);
        ShowSeat a1 = seat(1L, "A1", SeatStatus.HELD, originalHold, "500.00");
        ShowSeat a2 = seat(2L, "A2", SeatStatus.AVAILABLE, null, "500.00");

        showAndUserExist();
        when(showSeatRepository.findByShowIdAndIdIn(eq(20L), any())).thenReturn(List.of(a1, a2));

        ConflictException exception = assertThrows(ConflictException.class,
                () -> bookingService.hold(request(20L, 1L, 2L), principal));

        assertEquals("These seats are not available: A1", exception.getMessage());

        // all or nothing: the free seat must stay free
        assertEquals(SeatStatus.AVAILABLE, a2.getStatus());
        assertNull(a2.getHeldUntil());
        assertEquals(originalHold, a1.getHeldUntil());

        verify(bookingRepository, never()).save(any());
        verify(bookingSeatRepository, never()).saveAll(any());
    }

    @Test
    void hold_bookedSeat_throwsConflict() {
        ShowSeat a1 = seat(1L, "A1", SeatStatus.BOOKED, null, "500.00");

        showAndUserExist();
        when(showSeatRepository.findByShowIdAndIdIn(eq(20L), any())).thenReturn(List.of(a1));

        ConflictException exception = assertThrows(ConflictException.class,
                () -> bookingService.hold(request(20L, 1L), principal));

        assertEquals("These seats are not available: A1", exception.getMessage());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void hold_severalUnavailableSeats_listsThemAllInOrder() {
        ShowSeat a1 = seat(1L, "A1", SeatStatus.BOOKED, null, "500.00");
        ShowSeat a2 = seat(2L, "A2", SeatStatus.HELD, LocalDateTime.now().plusMinutes(2), "500.00");
        ShowSeat a3 = seat(3L, "A3", SeatStatus.AVAILABLE, null, "500.00");

        showAndUserExist();
        when(showSeatRepository.findByShowIdAndIdIn(eq(20L), any())).thenReturn(List.of(a3, a2, a1));

        ConflictException exception = assertThrows(ConflictException.class,
                () -> bookingService.hold(request(20L, 1L, 2L, 3L), principal));

        assertEquals("These seats are not available: A1, A2", exception.getMessage());
    }

    @Test
    void hold_missingShow_throwsNotFound() {
        when(showRepository.findById(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> bookingService.hold(request(99L, 1L), principal));

        assertEquals("Show not found with id 99", exception.getMessage());
        verifyNoInteractions(userRepository, showSeatRepository);
    }

    @Test
    void hold_showAlreadyStarted_throwsConflict() {
        show.setStartTime(LocalDateTime.now().minusHours(1));
        when(showRepository.findById(20L)).thenReturn(Optional.of(show));

        ConflictException exception = assertThrows(ConflictException.class,
                () -> bookingService.hold(request(20L, 1L), principal));

        assertEquals("This show has already started", exception.getMessage());
        verifyNoInteractions(showSeatRepository);
    }

    @Test
    void hold_deletedUser_throwsUnauthorized() {
        when(showRepository.findById(20L)).thenReturn(Optional.of(show));
        when(userRepository.findById(2L)).thenReturn(Optional.empty());

        assertThrows(UnauthorizedException.class,
                () -> bookingService.hold(request(20L, 1L), principal));

        verify(bookingRepository, never()).save(any());
    }

    @Test
    void hold_seatFromAnotherShow_throwsBadRequest() {
        ShowSeat a1 = seat(1L, "A1", SeatStatus.AVAILABLE, null, "500.00");

        showAndUserExist();
        // two ids were requested, but only one belongs to this show
        when(showSeatRepository.findByShowIdAndIdIn(eq(20L), any())).thenReturn(List.of(a1));

        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> bookingService.hold(request(20L, 1L, 777L), principal));

        assertEquals("One or more seats do not belong to this show", exception.getMessage());
        assertEquals(SeatStatus.AVAILABLE, a1.getStatus());
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void hold_duplicateSeatIds_throwsBadRequest() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> bookingService.hold(request(20L, 1L, 1L), principal));

        assertEquals("Duplicate seat ids are not allowed", exception.getMessage());
        verifyNoInteractions(showRepository, showSeatRepository, bookingRepository);
    }

    @Test
    void hold_seatsWithDifferentPrices_addsUpTheTotal() {
        ShowSeat a1 = seat(1L, "A1", SeatStatus.AVAILABLE, null, "500.00");
        ShowSeat a2 = seat(2L, "A2", SeatStatus.AVAILABLE, null, "700.50");

        showAndUserExist();
        when(showSeatRepository.findByShowIdAndIdIn(eq(20L), any())).thenReturn(List.of(a1, a2));
        bookingSaveAssignsId();

        BookingResponse response = bookingService.hold(request(20L, 1L, 2L), principal);

        assertEquals(new BigDecimal("1200.50"), response.getTotalAmount());
    }
}
