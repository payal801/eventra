package com.payal.eventra.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.payal.eventra.entity.Booking;
import com.payal.eventra.enums.BookingStatus;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    boolean existsByShowId(Long showId);

    @Query("SELECT b.id FROM Booking b WHERE b.status = :status AND b.expiresAt < :now ORDER BY b.id")
    List<Long> findExpiredIds(@Param("status") BookingStatus status,
                              @Param("now") LocalDateTime now);
}