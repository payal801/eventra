package com.payal.eventra.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.payal.eventra.dto.EventRequest;
import com.payal.eventra.dto.EventResponse;
import com.payal.eventra.dto.PageResponse;
import com.payal.eventra.entity.Event;
import com.payal.eventra.entity.User;
import com.payal.eventra.exception.BadRequestException;
import com.payal.eventra.exception.ConflictException;
import com.payal.eventra.exception.ForbiddenException;
import com.payal.eventra.exception.ResourceNotFoundException;
import com.payal.eventra.exception.UnauthorizedException;
import com.payal.eventra.repository.EventRepository;
import com.payal.eventra.repository.ShowRepository;
import com.payal.eventra.repository.UserRepository;
import com.payal.eventra.security.AuthenticatedUser;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final Set<String> SORT_FIELDS = Set.of("createdAt", "title", "category", "id");

    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final ShowRepository showRepository;

    @Transactional
    public EventResponse create(EventRequest request, AuthenticatedUser principal) {
        User organizer = userRepository.findById(principal.getId())
                .orElseThrow(() -> new UnauthorizedException("User no longer exists"));

        Event event = Event.builder()
                .title(request.getTitle())
                .description(request.getDescription())
                .category(request.getCategory())
                .language(request.getLanguage())
                .durationMinutes(request.getDurationMinutes())
                .posterUrl(request.getPosterUrl())
                .organizer(organizer)
                .build();

        return toResponse(eventRepository.save(event));
    }

    public PageResponse<EventResponse> search(String q, String category, String language, String city,
                                              LocalDate fromDate, LocalDate toDate,
                                              int page, int size, String sortBy, String direction) {

        if (page < 0) {
            throw new BadRequestException("Page must be 0 or more");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("Size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (!SORT_FIELDS.contains(sortBy)) {
            throw new BadRequestException("sortBy must be one of: createdAt, title, category, id");
        }
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BadRequestException("fromDate must not be after toDate");
        }

        Sort.Direction sortDirection;
        if ("asc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.ASC;
        } else if ("desc".equalsIgnoreCase(direction)) {
            sortDirection = Sort.Direction.DESC;
        } else {
            throw new BadRequestException("direction must be asc or desc");
        }

        Sort sort = Sort.by(sortDirection, sortBy);
        if (!sortBy.equals("id")) {
            sort = sort.and(Sort.by(Sort.Direction.ASC, "id"));
        }
        Pageable pageable = PageRequest.of(page, size, sort);

        String cityValue = clean(city);
        boolean filterShows = !cityValue.isEmpty() || fromDate != null || toDate != null;

        LocalDateTime fromTime = (fromDate == null)
                ? LocalDateTime.of(1900, 1, 1, 0, 0)
                : fromDate.atStartOfDay();
        LocalDateTime toTime = (toDate == null)
                ? LocalDateTime.of(9999, 1, 1, 0, 0)
                : toDate.plusDays(1).atStartOfDay();

        Page<Event> result = eventRepository.search(
                clean(q), clean(category), clean(language), cityValue,
                filterShows, fromTime, toTime, pageable);

        List<EventResponse> content = result.getContent().stream()
                .map(this::toResponse)
                .toList();

        return PageResponse.<EventResponse>builder()
                .content(content)
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .first(result.isFirst())
                .last(result.isLast())
                .build();
    }

    public EventResponse getById(Long id) {
        return toResponse(findOrThrow(id));
    }

    @Transactional
    public EventResponse update(Long id, EventRequest request, AuthenticatedUser principal) {
        Event event = findOrThrow(id);
        checkCanManage(event, principal);

        event.setTitle(request.getTitle());
        event.setDescription(request.getDescription());
        event.setCategory(request.getCategory());
        event.setLanguage(request.getLanguage());
        event.setDurationMinutes(request.getDurationMinutes());
        event.setPosterUrl(request.getPosterUrl());

        return toResponse(event);
    }

    @Transactional
    public void delete(Long id, AuthenticatedUser principal) {
        Event event = findOrThrow(id);
        checkCanManage(event, principal);

        if (showRepository.existsByEventId(id)) {
            throw new ConflictException("Cannot delete an event that has shows. Delete its shows first.");
        }

        eventRepository.delete(event);
    }

    private String clean(String value) {
        return (value == null) ? "" : value.trim().toLowerCase();
    }

    private void checkCanManage(Event event, AuthenticatedUser principal) {
        if (!principal.canManage(event.getOrganizer().getId())) {
            throw new ForbiddenException("You can only manage your own events");
        }
    }

    private Event findOrThrow(Long id) {
        return eventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id " + id));
    }

    private EventResponse toResponse(Event event) {
        return EventResponse.builder()
                .id(event.getId())
                .title(event.getTitle())
                .description(event.getDescription())
                .category(event.getCategory())
                .language(event.getLanguage())
                .durationMinutes(event.getDurationMinutes())
                .posterUrl(event.getPosterUrl())
                .organizerId(event.getOrganizer().getId())
                .organizerName(event.getOrganizer().getName())
                .createdAt(event.getCreatedAt())
                .build();
    }
}