package com.payal.eventra.service;

import java.time.LocalDateTime;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.payal.eventra.enums.BookingStatus;
import com.payal.eventra.repository.BookingRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookingExpiryJob {

    private final BookingRepository bookingRepository;
    private final BookingExpiryService bookingExpiryService;

    @Scheduled(fixedDelayString = "${app.booking.expiry-check-ms:60000}")
    public void releaseExpiredHolds() {
        LocalDateTime now = LocalDateTime.now();
        int released = 0;

        for (Long id : bookingRepository.findExpiredIds(BookingStatus.PENDING, now)) {
            try {
                if (bookingExpiryService.expire(id, now)) {
                    released++;
                }
            } catch (RuntimeException ex) {
                // it stays PENDING, so the next run tries again
                log.warn("Could not expire booking {}", id, ex);
            }
        }

        if (released > 0) {
            log.info("Released {} expired booking(s)", released);
        }
    }
}