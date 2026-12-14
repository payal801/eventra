package com.payal.eventra.service;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.payal.eventra.dto.HoldRequest;
import com.payal.eventra.entity.Event;
import com.payal.eventra.entity.Show;
import com.payal.eventra.entity.ShowSeat;
import com.payal.eventra.entity.User;
import com.payal.eventra.entity.Venue;
import com.payal.eventra.enums.Role;
import com.payal.eventra.enums.SeatStatus;
import com.payal.eventra.exception.ConflictException;
import com.payal.eventra.repository.EventRepository;
import com.payal.eventra.repository.ShowRepository;
import com.payal.eventra.repository.ShowSeatRepository;
import com.payal.eventra.repository.UserRepository;
import com.payal.eventra.repository.VenueRepository;
import com.payal.eventra.security.AuthenticatedUser;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/eventra_test",
        "spring.jpa.hibernate.ddl-auto=update"
})
class BookingConcurrencyTest {

    private static final String TEST_DATABASE = "eventra_test";
    private static final int BOOKERS = 8;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private VenueRepository venueRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private ShowRepository showRepository;

    @Autowired
    private ShowSeatRepository showSeatRepository;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private final List<Long> userIds = new ArrayList<>();
    private final List<AuthenticatedUser> bookers = new ArrayList<>();
    private final List<Long> seatIds = new ArrayList<>();
    private Long venueId;
    private Long eventId;
    private Long showId;

    // ---------- set up and clean up ----------

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);

        // safety check: never run on the real database
        String database = jdbc.queryForObject("select current_database()", String.class);
        assertEquals(TEST_DATABASE, database,
                "This test must run on the eventra_test database, but it is connected to: " + database);

        User organizer = createUser("Test Organizer", Role.ORGANIZER);
        for (int i = 0; i < BOOKERS; i++) {
            User user = createUser("Booker " + i, Role.USER);
            bookers.add(new AuthenticatedUser(user.getId(), user.getEmail(), Role.USER));
        }

        Venue venue = venueRepository.save(Venue.builder()
                .name("Concurrency Hall")
                .city("Pune")
                .address("Test Road")
                .totalRows(1)
                .seatsPerRow(4)
                .build());
        venueId = venue.getId();

        Event event = eventRepository.save(Event.builder()
                .title("Concurrency Test Event")
                .category("Test")
                .organizer(organizer)
                .build());
        eventId = event.getId();

        Show show = showRepository.save(Show.builder()
                .event(event)
                .venue(venue)
                .startTime(LocalDateTime.now().plusDays(30))
                .basePrice(new BigDecimal("500.00"))
                .build());
        showId = show.getId();

        List<ShowSeat> seats = new ArrayList<>();
        for (int number = 1; number <= 4; number++) {
            seats.add(ShowSeat.builder()
                    .show(show)
                    .seatLabel("A" + number)
                    .price(new BigDecimal("500.00"))
                    .status(SeatStatus.AVAILABLE)
                    .build());
        }
        for (ShowSeat saved : showSeatRepository.saveAll(seats)) {
            seatIds.add(saved.getId());
        }
        Collections.sort(seatIds);
    }

    @AfterEach
    void cleanUp() {
        // deletes only the rows this test created
        if (showId != null) {
            jdbc.update("delete from booking_seats where booking_id in "
                    + "(select id from bookings where show_id = ?)", showId);
            jdbc.update("delete from bookings where show_id = ?", showId);
            jdbc.update("delete from show_seats where show_id = ?", showId);
            jdbc.update("delete from shows where id = ?", showId);
        }
        if (eventId != null) {
            jdbc.update("delete from events where id = ?", eventId);
        }
        if (venueId != null) {
            jdbc.update("delete from venues where id = ?", venueId);
        }
        for (Long userId : userIds) {
            jdbc.update("delete from users where id = ?", userId);
        }
    }

    // ---------- the tests ----------

    @Test
    void staleSeatSave_isRejectedByTheVersionCheck() {
        Long seatId = seatIds.get(0);

        // two users load the same seat. Both copies have the same version.
        ShowSeat copyOfUserA = showSeatRepository.findById(seatId).orElseThrow();
        ShowSeat copyOfUserB = showSeatRepository.findById(seatId).orElseThrow();

        // user A saves first. This works, and the version goes from 0 to 1.
        copyOfUserA.setStatus(SeatStatus.HELD);
        showSeatRepository.save(copyOfUserA);

        // user B saves second with the old version. This must be rejected.
        copyOfUserB.setStatus(SeatStatus.HELD);
        assertThrows(OptimisticLockingFailureException.class,
                () -> showSeatRepository.save(copyOfUserB));

        assertEquals(1L, showSeatRepository.findById(seatId).orElseThrow().getVersion());
    }

    @RepeatedTest(5)
    void twoUsersSameSeat_onlyOneWins() throws Exception {
        Long seat = seatIds.get(0);

        List<Throwable> results = holdAtTheSameTime(
                bookers.subList(0, 2),
                Collections.nCopies(2, List.of(seat)));

        printSummary("2 users, same seat", results);

        assertEquals(1L, countSuccesses(results));
        assertOnlySeatTakenFailures(results);
        assertEquals(SeatStatus.HELD, statusOf(seat));
        assertEquals(1L, count("select count(*) from bookings where show_id = ?", showId));
        assertEquals(1L, count("select count(*) from booking_seats where booking_id in "
                + "(select id from bookings where show_id = ?)", showId));
    }

    @RepeatedTest(5)
    void eightUsersSameSeat_onlyOneWins() throws Exception {
        Long seat = seatIds.get(0);

        List<Throwable> results = holdAtTheSameTime(
                bookers,
                Collections.nCopies(BOOKERS, List.of(seat)));

        printSummary("8 users, same seat", results);

        assertEquals(1L, countSuccesses(results));
        assertOnlySeatTakenFailures(results);
        assertEquals(SeatStatus.HELD, statusOf(seat));
        assertEquals(1L, count("select count(*) from bookings where show_id = ?", showId));
    }

    @Test
    void overlappingSeatSets_onlyOneWins_andTheLoserHoldsNothing() throws Exception {
        Long seat0 = seatIds.get(0);
        Long seat1 = seatIds.get(1);
        Long seat2 = seatIds.get(2);

        // user 0 wants seats 0 and 1. User 1 wants seats 1 and 2. Seat 1 is shared.
        List<Throwable> results = holdAtTheSameTime(
                bookers.subList(0, 2),
                List.of(List.of(seat0, seat1), List.of(seat1, seat2)));

        printSummary("overlapping seats", results);

        assertEquals(1L, countSuccesses(results));
        assertOnlySeatTakenFailures(results);

        boolean firstUserWon = results.get(0) == null;
        Long losersOtherSeat = firstUserWon ? seat2 : seat0;

        assertEquals(SeatStatus.HELD, statusOf(seat1));
        assertEquals(SeatStatus.AVAILABLE, statusOf(losersOtherSeat));
        assertEquals(2L, count("select count(*) from show_seats where show_id = ? and status = 'HELD'", showId));
        assertEquals(1L, count("select count(*) from bookings where show_id = ?", showId));
    }

    @Test
    void differentSeats_bothUsersSucceed() throws Exception {
        List<Throwable> results = holdAtTheSameTime(
                bookers.subList(0, 2),
                List.of(List.of(seatIds.get(0)), List.of(seatIds.get(1))));

        printSummary("different seats", results);

        assertEquals(2L, countSuccesses(results));
        assertEquals(2L, count("select count(*) from bookings where show_id = ?", showId));
        assertEquals(SeatStatus.HELD, statusOf(seatIds.get(0)));
        assertEquals(SeatStatus.HELD, statusOf(seatIds.get(1)));
    }

    // ---------- helpers ----------

    private User createUser(String name, Role role) {
        User user = userRepository.save(User.builder()
                .name(name)
                .email(UUID.randomUUID() + "@test.com")
                .passwordHash("not-used")
                .role(role)
                .build());
        userIds.add(user.getId());
        return user;
    }

    private HoldRequest holdRequest(List<Long> seats) {
        HoldRequest request = new HoldRequest();
        request.setShowId(showId);
        request.setSeatIds(new ArrayList<>(seats));
        return request;
    }

    // Starts one worker per user, holds them at a starting line,
    // releases them together, and returns what each one got (null = success).
    private List<Throwable> holdAtTheSameTime(List<AuthenticatedUser> users,
                                              List<List<Long>> seatChoices) throws Exception {
        int count = users.size();
        ExecutorService pool = Executors.newFixedThreadPool(count);
        CountDownLatch allReady = new CountDownLatch(count);
        CountDownLatch startSignal = new CountDownLatch(1);

        try {
            List<Future<Throwable>> futures = new ArrayList<>();

            for (int i = 0; i < count; i++) {
                AuthenticatedUser user = users.get(i);
                HoldRequest request = holdRequest(seatChoices.get(i));

                Callable<Throwable> task = () -> {
                    allReady.countDown();
                    startSignal.await();
                    try {
                        bookingService.hold(request, user);
                        return null;
                    } catch (Throwable error) {
                        return error;
                    }
                };
                futures.add(pool.submit(task));
            }

            allReady.await();
            startSignal.countDown();

            List<Throwable> results = new ArrayList<>();
            for (Future<Throwable> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private long countSuccesses(List<Throwable> results) {
        return results.stream().filter(Objects::isNull).count();
    }

    private void assertOnlySeatTakenFailures(List<Throwable> results) {
        for (Throwable error : results) {
            if (error != null) {
                assertTrue(error instanceof ConflictException
                                || error instanceof OptimisticLockingFailureException,
                        "Unexpected failure: " + error);
            }
        }
    }

    private SeatStatus statusOf(Long seatId) {
        return showSeatRepository.findById(seatId).orElseThrow().getStatus();
    }

    private long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private void printSummary(String title, List<Throwable> results) {
        long successes = countSuccesses(results);
        System.out.println(">>> " + title + ": " + successes + " succeeded, "
                + (results.size() - successes) + " failed");
        for (Throwable error : results) {
            if (error != null) {
                System.out.println(">>>    loser got: " + error.getClass().getSimpleName());
            }
        }
    }
}