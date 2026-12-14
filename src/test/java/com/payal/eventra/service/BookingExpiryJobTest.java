package com.payal.eventra.service;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;

import com.payal.eventra.enums.BookingStatus;
import com.payal.eventra.repository.BookingRepository;

@ExtendWith(MockitoExtension.class)
class BookingExpiryJobTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private BookingExpiryService bookingExpiryService;

    @InjectMocks
    private BookingExpiryJob job;

    @Test
    void oneFailure_doesNotStopTheOthers() {
        when(bookingRepository.findExpiredIds(eq(BookingStatus.PENDING), any()))
                .thenReturn(List.of(1L, 2L));
        when(bookingExpiryService.expire(eq(1L), any()))
                .thenThrow(new OptimisticLockingFailureException("seat changed"));
        when(bookingExpiryService.expire(eq(2L), any())).thenReturn(true);

        job.releaseExpiredHolds();

        verify(bookingExpiryService).expire(eq(2L), any());
    }
}