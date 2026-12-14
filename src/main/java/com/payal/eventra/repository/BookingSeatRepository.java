package com.payal.eventra.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.payal.eventra.entity.BookingSeat;

public interface BookingSeatRepository extends JpaRepository<BookingSeat, Long> {

    @Query("SELECT bs FROM BookingSeat bs JOIN FETCH bs.showSeat s WHERE bs.booking.id = :bookingId ORDER BY s.id")
    List<BookingSeat> findByBookingIdWithSeat(@Param("bookingId") Long bookingId);
}