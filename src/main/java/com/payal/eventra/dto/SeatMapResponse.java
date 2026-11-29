package com.payal.eventra.dto;

import java.time.LocalDateTime;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class SeatMapResponse {

    private Long showId;
    private String eventTitle;
    private String venueName;
    private String city;
    private LocalDateTime startTime;
    private long totalSeats;
    private long availableSeats;
    private List<SeatRowResponse> rows;
}