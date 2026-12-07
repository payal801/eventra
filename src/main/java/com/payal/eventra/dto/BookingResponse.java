package com.payal.eventra.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.payal.eventra.enums.BookingStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class BookingResponse {

    private Long id;
    private Long showId;
    private String eventTitle;
    private String venueName;
    private String city;
    private LocalDateTime startTime;
    private BookingStatus status;
    private BigDecimal totalAmount;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private List<SeatResponse> seats;
}