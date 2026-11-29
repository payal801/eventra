package com.payal.eventra.dto;

import java.math.BigDecimal;

import com.payal.eventra.enums.SeatStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class SeatResponse {

    private Long id;
    private String seatLabel;
    private BigDecimal price;
    private SeatStatus status;
}