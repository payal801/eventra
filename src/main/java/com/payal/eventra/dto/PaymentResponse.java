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
public class PaymentResponse {

    private Long bookingId;
    private BookingStatus bookingStatus;
    private BigDecimal amount;
    private String transactionRef;
    private LocalDateTime paidAt;
    private List<String> seats;
}