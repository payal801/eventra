package com.payal.eventra.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class SeatRowResponse {

    private String rowLabel;
    private List<SeatResponse> seats;
}