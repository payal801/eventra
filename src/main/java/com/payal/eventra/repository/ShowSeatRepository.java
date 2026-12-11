package com.payal.eventra.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.enums.SeatStatus;

public interface ShowSeatRepository extends JpaRepository<ShowSeat, Long> {

    List<ShowSeat> findByShowId(Long showId);

    List<ShowSeat> findByShowIdOrderByIdAsc(Long showId);

    @Query("""
            SELECT s FROM ShowSeat s
            WHERE s.show.id = :showId AND s.id IN :ids
            ORDER BY s.id
            """)
    List<ShowSeat> findByShowIdAndIdIn(@Param("showId") Long showId,
                                       @Param("ids") Collection<Long> ids);

    long countByShowId(Long showId);

    long countByShowIdAndStatus(Long showId, SeatStatus status);

    void deleteByShowId(Long showId);
}