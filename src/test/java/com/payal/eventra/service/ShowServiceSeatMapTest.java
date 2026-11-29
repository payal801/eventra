package com.payal.eventra.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.payal.eventra.dto.SeatMapResponse;
import com.payal.eventra.entity.Event;
import com.payal.eventra.entity.Show;
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.entity.User;
import com.payal.eventra.entity.Venue;
import com.payal.eventra.enums.Role;
import com.payal.eventra.enums.SeatStatus;
import com.payal.eventra.exception.ResourceNotFoundException;
import com.payal.eventra.repository.BookingRepository;
import com.payal.eventra.repository.EventRepository;
import com.payal.eventra.repository.ShowRepository;
import com.payal.eventra.repository.ShowSeatRepository;
import com.payal.eventra.repository.VenueRepository;

@ExtendWith(MockitoExtension.class)
class ShowServiceSeatMapTest {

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

    private Show show;

    @BeforeEach
    void setUp() {
        User rahul = User.builder()
                .id(2L)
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
                .totalRows(2)
                .seatsPerRow(2)
                .build();

        show = Show.builder()
                .id(20L)
                .event(event)
                .venue(venue)
                .startTime(LocalDateTime.of(2027, 3, 10, 19, 0))
                .basePrice(new BigDecimal("500.00"))
                .build();
    }

    private ShowSeat seat(Long id, String label, SeatStatus status, LocalDateTime heldUntil) {
        return ShowSeat.builder()
                .id(id)
                .show(show)
                .seatLabel(label)
                .price(new BigDecimal("500.00"))
                .status(status)
                .heldUntil(heldUntil)
                .build();
    }

    @Test
    void getSeatMap_groupsSeatsIntoRowsInOrder() {
        when(showRepository.findById(20L)).thenReturn(Optional.of(show));
        when(showSeatRepository.findByShowIdOrderByIdAsc(20L)).thenReturn(List.of(
                seat(1L, "A1", SeatStatus.AVAILABLE, null),
                seat(2L, "A2", SeatStatus.AVAILABLE, null),
                seat(3L, "B1", SeatStatus.AVAILABLE, null),
                seat(4L, "B2", SeatStatus.AVAILABLE, null)));

        SeatMapResponse response = showService.getSeatMap(20L);

        assertEquals(20L, response.getShowId());
        assertEquals("Standup Night", response.getEventTitle());
        assertEquals("Mini Hall", response.getVenueName());
        assertEquals("Pune", response.getCity());
        assertEquals(4L, response.getTotalSeats());
        assertEquals(4L, response.getAvailableSeats());

        assertEquals(2, response.getRows().size());
        assertEquals("A", response.getRows().get(0).getRowLabel());
        assertEquals("B", response.getRows().get(1).getRowLabel());
        assertEquals(2, response.getRows().get(0).getSeats().size());
        assertEquals("A1", response.getRows().get(0).getSeats().get(0).getSeatLabel());
        assertEquals("B2", response.getRows().get(1).getSeats().get(1).getSeatLabel());
    }

    @Test
    void getSeatMap_activeHold_staysHeldAndIsNotCountedAvailable() {
        LocalDateTime inFiveMinutes = LocalDateTime.now().plusMinutes(5);

        when(showRepository.findById(20L)).thenReturn(Optional.of(show));
        when(showSeatRepository.findByShowIdOrderByIdAsc(20L)).thenReturn(List.of(
                seat(1L, "A1", SeatStatus.HELD, inFiveMinutes),
                seat(2L, "A2", SeatStatus.AVAILABLE, null)));

        SeatMapResponse response = showService.getSeatMap(20L);

        assertEquals(SeatStatus.HELD, response.getRows().get(0).getSeats().get(0).getStatus());
        assertEquals(1L, response.getAvailableSeats());
    }

    @Test
    void getSeatMap_expiredHold_isShownAsAvailable() {
        LocalDateTime oneMinuteAgo = LocalDateTime.now().minusMinutes(1);

        when(showRepository.findById(20L)).thenReturn(Optional.of(show));
        when(showSeatRepository.findByShowIdOrderByIdAsc(20L)).thenReturn(List.of(
                seat(1L, "A1", SeatStatus.HELD, oneMinuteAgo),
                seat(2L, "A2", SeatStatus.BOOKED, null)));

        SeatMapResponse response = showService.getSeatMap(20L);

        assertEquals(SeatStatus.AVAILABLE, response.getRows().get(0).getSeats().get(0).getStatus());
        assertEquals(SeatStatus.BOOKED, response.getRows().get(0).getSeats().get(1).getStatus());
        assertEquals(1L, response.getAvailableSeats());
    }

    @Test
    void getSeatMap_missingShow_throwsNotFound() {
        when(showRepository.findById(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> showService.getSeatMap(99L));

        assertEquals("Show not found with id 99", exception.getMessage());
        verifyNoInteractions(showSeatRepository);
    }
}
