package com.payal.eventra.repository;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.payal.eventra.entity.Event;

public interface EventRepository extends JpaRepository<Event, Long> {

    @EntityGraph(attributePaths = "organizer")
    @Query("""
            SELECT e FROM Event e
            WHERE (:keyword = '' OR LOWER(e.title) LIKE CONCAT('%', :keyword, '%'))
              AND (:category = '' OR LOWER(e.category) = :category)
              AND (:language = '' OR LOWER(e.language) = :language)
              AND (:filterShows = false OR EXISTS (
                    SELECT s.id FROM Show s
                    WHERE s.event = e
                      AND (:city = '' OR LOWER(s.venue.city) = :city)
                      AND s.startTime >= :fromTime
                      AND s.startTime < :toTime))
            """)
    Page<Event> search(@Param("keyword") String keyword,
                       @Param("category") String category,
                       @Param("language") String language,
                       @Param("city") String city,
                       @Param("filterShows") boolean filterShows,
                       @Param("fromTime") LocalDateTime fromTime,
                       @Param("toTime") LocalDateTime toTime,
                       Pageable pageable);
}