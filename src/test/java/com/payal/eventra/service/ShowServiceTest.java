package com.payal.eventra.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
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

import com.payal.eventra.dto.ShowRequest;
import com.payal.eventra.dto.ShowResponse;
import com.payal.eventra.dto.ShowUpdateRequest;
import com.payal.eventra.entity.Event;
import com.payal.eventra.entity.Show;
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.entity.User;
import com.payal.eventra.entity.Venue;
import com.payal.eventra.enums.Role;
import com.payal.eventra.enums.SeatStatus;
import com.payal.eventra.exception.ConflictException;
import com.payal.eventra.exception.ForbiddenException;
import com.payal.eventra.exception.ResourceNotFoundException;
import com.payal.eventra.repository.BookingRepository;
import com.payal.eventra.repository.EventRepository;
import com.payal.eventra.repository.ShowRepository;
import com.payal.eventra.repository.ShowSeatRepository;
import com.payal.eventra.repository.VenueRepository;
import com.payal.eventra.security.AuthenticatedUser;

@ExtendWith(MockitoExtension.class)
class ShowServiceTest {

    private static final LocalDateTime START_TIME = LocalDateTime.of(2026, 12, 20, 19, 0);

    @Mock
    private ShowRepository showRepository;

    @Mock
    private ShowSeatRepository showSeatRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private VenueRepository venueRepository;

    @Mock
    private BookingRepository bookingRepository;

    @InjectMocks
    private ShowService showService;

    @Captor
    private ArgumentCaptor<List<ShowSeat>> seatsCaptor;

    private Event event;
    private Venue miniHall;
    private AuthenticatedUser rahulPrincipal;
    private AuthenticatedUser priyaPrincipal;

    @BeforeEach
    void setUp() {
        User rahul = User.builder()
                .id(2L)
                .name("Rahul Organizer")
                .email("rahul@example.com")
                .passwordHash("hash")
                .role(Role.ORGANIZER)
                .build();

        event = Event.builder()
                .id(10L)
                .title("Standup Night")
                .category("Comedy")
                .organizer(rahul)
                .build();

        miniHall = Venue.builder()
                .id(3L)
                .name("Mini Hall")
                .city("Pune")
                .address("FC Road, Pune")
                .totalRows(3)
                .seatsPerRow(4)
                .build();

        rahulPrincipal = new AuthenticatedUser(2L, "rahul@example.com", Role.ORGANIZER);
        priyaPrincipal = new AuthenticatedUser(3L, "priya@example.com", Role.ORGANIZER);
    }

    private ShowRequest showRequest(Long eventId, Long venueId) {
        ShowRequest request = new ShowRequest();
        request.setEventId(eventId);
        request.setVenueId(venueId);
        request.setStartTime(START_TIME);
        request.setBasePrice(new BigDecimal("500.00"));
        return request;
    }

    private Show existingShow() {
        return Show.builder()
                .id(20L)
                .event(event)
                .venue(miniHall)
                .startTime(START_TIME)
                .basePrice(new BigDecimal("500.00"))
                .build();
    }

    @Test
    void create_generatesOneSeatPerVenueSeat() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));
        when(venueRepository.findById(3L)).thenReturn(Optional.of(miniHall));
        when(showRepository.existsByVenueIdAndStartTime(3L, START_TIME)).thenReturn(false);
        when(showRepository.save(any(Show.class))).thenAnswer(invocation -> {
            Show saved = invocation.getArgument(0);
            saved.setId(20L);
            return saved;
        });
        when(showSeatRepository.countByShowId(20L)).thenReturn(12L);
        when(showSeatRepository.countByShowIdAndStatus(20L, SeatStatus.AVAILABLE)).thenReturn(12L);

        ShowResponse response = showService.create(showRequest(10L, 3L), rahulPrincipal);

        verify(showSeatRepository).saveAll(seatsCaptor.capture());
        List<ShowSeat> seats = seatsCaptor.getValue();

        assertEquals(12, seats.size());
        assertEquals("A1", seats.get(0).getSeatLabel());
        assertEquals("A4", seats.get(3).getSeatLabel());
        assertEquals("B1", seats.get(4).getSeatLabel());
        assertEquals("C4", seats.get(11).getSeatLabel());

        for (ShowSeat seat : seats) {
            assertEquals(SeatStatus.AVAILABLE, seat.getStatus());
            assertEquals(new BigDecimal("500.00"), seat.getPrice());
        }

        assertEquals(20L, response.getId());
        assertEquals("Standup Night", response.getEventTitle());
        assertEquals("Mini Hall", response.getVenueName());
        assertEquals(12L, response.getTotalSeats());
        assertEquals(12L, response.getAvailableSeats());
    }

    @Test
    void create_manyRows_continuesLabelsWithDoubleLetters() {
        Venue tallHall = Venue.builder()
                .id(4L)
                .name("Tall Hall")
                .city("Pune")
                .address("Somewhere")
                .totalRows(27)
                .seatsPerRow(1)
                .build();

        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));
        when(venueRepository.findById(4L)).thenReturn(Optional.of(tallHall));
        when(showRepository.save(any(Show.class))).thenAnswer(invocation -> {
            Show saved = invocation.getArgument(0);
            saved.setId(21L);
            return saved;
        });

        showService.create(showRequest(10L, 4L), rahulPrincipal);

        verify(showSeatRepository).saveAll(seatsCaptor.capture());
        List<ShowSeat> seats = seatsCaptor.getValue();

        assertEquals(27, seats.size());
        assertEquals("A1", seats.get(0).getSeatLabel());
        assertEquals("Z1", seats.get(25).getSeatLabel());
        assertEquals("AA1", seats.get(26).getSeatLabel());
    }

    @Test
    void create_sameVenueAndTime_throwsConflictAndSavesNothing() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));
        when(venueRepository.findById(3L)).thenReturn(Optional.of(miniHall));
        when(showRepository.existsByVenueIdAndStartTime(3L, START_TIME)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> showService.create(showRequest(10L, 3L), rahulPrincipal));

        assertEquals("This venue already has a show at that time", exception.getMessage());
        verify(showRepository, never()).save(any());
        verify(showSeatRepository, never()).saveAll(any());
    }

    @Test
    void create_byAnotherOrganizer_throwsForbidden() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> showService.create(showRequest(10L, 3L), priyaPrincipal));

        assertEquals("You can only manage shows of your own events", exception.getMessage());
        verifyNoInteractions(venueRepository);
        verify(showRepository, never()).save(any());
    }

    @Test
    void create_missingEvent_throwsNotFound() {
        when(eventRepository.findById(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> showService.create(showRequest(99L, 3L), rahulPrincipal));

        assertEquals("Event not found with id 99", exception.getMessage());
    }

    @Test
    void update_repricesOnlyAvailableSeats() {
        Show show = existingShow();

        ShowSeat availableSeat = ShowSeat.builder()
                .id(1L).show(show).seatLabel("A1")
                .price(new BigDecimal("500.00")).status(SeatStatus.AVAILABLE).build();
        ShowSeat bookedSeat = ShowSeat.builder()
                .id(2L).show(show).seatLabel("A2")
                .price(new BigDecimal("500.00")).status(SeatStatus.BOOKED).build();

        LocalDateTime newTime = LocalDateTime.of(2026, 12, 22, 20, 0);

        ShowUpdateRequest request = new ShowUpdateRequest();
        request.setStartTime(newTime);
        request.setBasePrice(new BigDecimal("600.00"));

        when(showRepository.findById(20L)).thenReturn(Optional.of(show));
        when(showRepository.existsByVenueIdAndStartTimeAndIdNot(3L, newTime, 20L)).thenReturn(false);
        when(showSeatRepository.findByShowId(20L)).thenReturn(List.of(availableSeat, bookedSeat));

        showService.update(20L, request, rahulPrincipal);

        assertEquals(newTime, show.getStartTime());
        assertEquals(new BigDecimal("600.00"), show.getBasePrice());
        assertEquals(new BigDecimal("600.00"), availableSeat.getPrice());
        assertEquals(new BigDecimal("500.00"), bookedSeat.getPrice());
    }

    @Test
    void delete_showWithBookings_throwsConflict() {
        when(showRepository.findById(20L)).thenReturn(Optional.of(existingShow()));
        when(bookingRepository.existsByShowId(20L)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> showService.delete(20L, rahulPrincipal));

        assertEquals("Cannot delete a show that already has bookings", exception.getMessage());
        verify(showSeatRepository, never()).deleteByShowId(any());
        verify(showRepository, never()).delete(any());
    }

    @Test
    void delete_showWithoutBookings_deletesSeatsAndShow() {
        Show show = existingShow();

        when(showRepository.findById(20L)).thenReturn(Optional.of(show));
        when(bookingRepository.existsByShowId(20L)).thenReturn(false);

        showService.delete(20L, rahulPrincipal);

        verify(showSeatRepository).deleteByShowId(20L);
        verify(showRepository).delete(show);
    }
}