package com.payal.eventra.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.payal.eventra.dto.EventRequest;
import com.payal.eventra.dto.EventResponse;
import com.payal.eventra.dto.PageResponse;
import com.payal.eventra.entity.Event;
import com.payal.eventra.entity.User;
import com.payal.eventra.enums.Role;
import com.payal.eventra.exception.BadRequestException;
import com.payal.eventra.exception.ConflictException;
import com.payal.eventra.exception.ForbiddenException;
import com.payal.eventra.exception.ResourceNotFoundException;
import com.payal.eventra.exception.UnauthorizedException;
import com.payal.eventra.repository.EventRepository;
import com.payal.eventra.repository.ShowRepository;
import com.payal.eventra.repository.UserRepository;
import com.payal.eventra.security.AuthenticatedUser;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private EventRepository eventRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ShowRepository showRepository;

    @InjectMocks
    private EventService eventService;

    private User rahul;
    private Event event;
    private AuthenticatedUser rahulPrincipal;
    private AuthenticatedUser priyaPrincipal;
    private AuthenticatedUser adminPrincipal;

    @BeforeEach
    void setUp() {
        rahul = User.builder()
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
                .language("English")
                .organizer(rahul)
                .build();

        rahulPrincipal = new AuthenticatedUser(2L, "rahul@example.com", Role.ORGANIZER);
        priyaPrincipal = new AuthenticatedUser(3L, "priya@example.com", Role.ORGANIZER);
        adminPrincipal = new AuthenticatedUser(1L, "admin@example.com", Role.ADMIN);
    }

    private EventRequest eventRequest(String title) {
        EventRequest request = new EventRequest();
        request.setTitle(title);
        request.setCategory("Comedy");
        request.setLanguage("English");
        request.setDurationMinutes(120);
        return request;
    }

    private PageResponse<EventResponse> runSearch(int page, int size, String sortBy, String direction,
                                                  LocalDate from, LocalDate to) {
        return eventService.search(null, null, null, null, from, to, page, size, sortBy, direction);
    }

    // ---------- create ----------

    @Test
    void create_usesLoggedInUserAsOrganizer() {
        when(userRepository.findById(2L)).thenReturn(Optional.of(rahul));
        when(eventRepository.save(any(Event.class))).thenAnswer(invocation -> {
            Event saved = invocation.getArgument(0);
            saved.setId(11L);
            return saved;
        });

        EventResponse response = eventService.create(eventRequest("New Event"), rahulPrincipal);

        assertEquals(11L, response.getId());
        assertEquals("New Event", response.getTitle());
        assertEquals(2L, response.getOrganizerId());
        assertEquals("Rahul Organizer", response.getOrganizerName());
    }

    @Test
    void create_deletedUser_throwsUnauthorized() {
        when(userRepository.findById(2L)).thenReturn(Optional.empty());

        assertThrows(UnauthorizedException.class,
                () -> eventService.create(eventRequest("New Event"), rahulPrincipal));

        verify(eventRepository, never()).save(any());
    }

    // ---------- getById ----------

    @Test
    void getById_existingEvent_returnsEvent() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));

        EventResponse response = eventService.getById(10L);

        assertEquals("Standup Night", response.getTitle());
        assertEquals("Rahul Organizer", response.getOrganizerName());
    }

    @Test
    void getById_missingEvent_throwsNotFound() {
        when(eventRepository.findById(99L)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> eventService.getById(99L));

        assertEquals("Event not found with id 99", exception.getMessage());
    }

    // ---------- update ----------

    @Test
    void update_byOwner_changesEvent() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));

        EventResponse response = eventService.update(10L, eventRequest("Updated Title"), rahulPrincipal);

        assertEquals("Updated Title", response.getTitle());
        assertEquals("Updated Title", event.getTitle());
    }

    @Test
    void update_byAnotherOrganizer_throwsForbiddenAndChangesNothing() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> eventService.update(10L, eventRequest("Hacked Title"), priyaPrincipal));

        assertEquals("You can only manage your own events", exception.getMessage());
        assertEquals("Standup Night", event.getTitle());
    }

    @Test
    void update_byAdmin_changesEvent() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));

        EventResponse response = eventService.update(10L, eventRequest("Admin Edit"), adminPrincipal);

        assertEquals("Admin Edit", response.getTitle());
    }

    // ---------- delete ----------

    @Test
    void delete_byOwnerWithoutShows_deletesEvent() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));
        when(showRepository.existsByEventId(10L)).thenReturn(false);

        eventService.delete(10L, rahulPrincipal);

        verify(eventRepository).delete(event);
    }

    @Test
    void delete_eventWithShows_throwsConflict() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));
        when(showRepository.existsByEventId(10L)).thenReturn(true);

        ConflictException exception = assertThrows(ConflictException.class,
                () -> eventService.delete(10L, rahulPrincipal));

        assertEquals("Cannot delete an event that has shows. Delete its shows first.", exception.getMessage());
        verify(eventRepository, never()).delete(any());
    }

    @Test
    void delete_byAnotherOrganizer_throwsForbidden() {
        when(eventRepository.findById(10L)).thenReturn(Optional.of(event));

        assertThrows(ForbiddenException.class, () -> eventService.delete(10L, priyaPrincipal));

        verify(eventRepository, never()).delete(any());
        verifyNoInteractions(showRepository);
    }

    // ---------- search ----------

    @Test
    void search_returnsPageDetails() {
        Page<Event> page = new PageImpl<>(List.of(event), PageRequest.of(0, 10), 1);
        when(eventRepository.search(any(), any(), any(), any(), anyBoolean(), any(), any(), any()))
                .thenReturn(page);

        PageResponse<EventResponse> response = runSearch(0, 10, "createdAt", "desc", null, null);

        assertEquals(1, response.getContent().size());
        assertEquals("Standup Night", response.getContent().get(0).getTitle());
        assertEquals(0, response.getPage());
        assertEquals(10, response.getSize());
        assertEquals(1L, response.getTotalElements());
        assertEquals(1, response.getTotalPages());
        assertTrue(response.isFirst());
        assertTrue(response.isLast());
    }

    @Test
    void search_cleansTextFiltersAndMakesToDateInclusive() {
        when(eventRepository.search(any(), any(), any(), any(), anyBoolean(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.<Event>of(), PageRequest.of(1, 5), 0));

        eventService.search("  Comedy ", "MUSIC", " Hindi", " Pune ",
                LocalDate.of(2026, 12, 23), LocalDate.of(2026, 12, 24),
                1, 5, "title", "asc");

        ArgumentCaptor<LocalDateTime> fromCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> toCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);

        verify(eventRepository).search(eq("comedy"), eq("music"), eq("hindi"), eq("pune"), eq(true),
                fromCaptor.capture(), toCaptor.capture(), pageableCaptor.capture());

        assertEquals(LocalDateTime.of(2026, 12, 23, 0, 0), fromCaptor.getValue());
        assertEquals(LocalDateTime.of(2026, 12, 25, 0, 0), toCaptor.getValue());

        Pageable pageable = pageableCaptor.getValue();
        assertEquals(1, pageable.getPageNumber());
        assertEquals(5, pageable.getPageSize());
        assertEquals(Sort.Direction.ASC, pageable.getSort().getOrderFor("title").getDirection());
    }

    @Test
    void search_withoutFilters_passesEmptyValuesAndNoShowFilter() {
        when(eventRepository.search(any(), any(), any(), any(), anyBoolean(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.<Event>of(), PageRequest.of(0, 10), 0));

        runSearch(0, 10, "createdAt", "desc", null, null);

        verify(eventRepository).search(eq(""), eq(""), eq(""), eq(""), eq(false),
                any(), any(), any());
    }

    @Test
    void search_negativePage_throwsBadRequest() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> runSearch(-1, 10, "createdAt", "desc", null, null));

        assertEquals("Page must be 0 or more", exception.getMessage());
        verifyNoInteractions(eventRepository);
    }

    @Test
    void search_sizeZero_throwsBadRequest() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> runSearch(0, 0, "createdAt", "desc", null, null));

        assertEquals("Size must be between 1 and 50", exception.getMessage());
    }

    @Test
    void search_sizeTooLarge_throwsBadRequest() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> runSearch(0, 51, "createdAt", "desc", null, null));

        assertEquals("Size must be between 1 and 50", exception.getMessage());
    }

    @Test
    void search_unknownSortField_throwsBadRequest() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> runSearch(0, 10, "password", "desc", null, null));

        assertEquals("sortBy must be one of: createdAt, title, category, id", exception.getMessage());
    }

    @Test
    void search_unknownDirection_throwsBadRequest() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> runSearch(0, 10, "createdAt", "up", null, null));

        assertEquals("direction must be asc or desc", exception.getMessage());
    }

    @Test
    void search_fromDateAfterToDate_throwsBadRequest() {
        BadRequestException exception = assertThrows(BadRequestException.class,
                () -> runSearch(0, 10, "createdAt", "desc",
                        LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 1)));

        assertEquals("fromDate must not be after toDate", exception.getMessage());
    }
}