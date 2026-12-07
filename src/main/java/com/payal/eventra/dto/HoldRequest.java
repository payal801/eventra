package com.payal.eventra.dto;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class HoldRequest {

    @NotNull(message = "Show id is required")
    private Long showId;

    @NotEmpty(message = "Select at least one seat")
    @Size(max = 6, message = "You can hold at most 6 seats at a time")
    private List<@NotNull(message = "Seat id must not be null") Long> seatIds;
}