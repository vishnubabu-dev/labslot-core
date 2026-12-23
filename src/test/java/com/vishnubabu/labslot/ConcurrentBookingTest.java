package com.vishnubabu.labslot;

import com.vishnubabu.labslot.domain.Room;
import com.vishnubabu.labslot.domain.Enums.Role;
import com.vishnubabu.labslot.dto.Dtos.*;
import com.vishnubabu.labslot.repository.RoomRepository;
import com.vishnubabu.labslot.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 16 threads race for the same room+slot through BookingService (the same
 * transactional, per-room-lock code path the REST controller uses):
 * exactly one succeeds, the rest get a 409 conflict.
 * Service-level (not HTTP) so the test is hermetic; HTTP conflict mapping
 * is covered in BookingFlowTest.
 */
@SpringBootTest
@ActiveProfiles("local")
class ConcurrentBookingTest {
    @Autowired BookingService bookings;
    @Autowired AuthService auth;
    @Autowired RoomRepository rooms;

    @Test
    void concurrentSameSlotExactlyOneWins() throws Exception {
        Room room = rooms.save(new Room("Race-" + UUID.randomUUID().toString().substring(0, 8),
                "Test Block", 10, "LAB"));
        LocalDateTime s = LocalDateTime.now().plusDays(60).withMinute(0).withSecond(0).withNano(0);
        BookingRequest req = new BookingRequest(room.getId(), s, s.plusHours(1));

        int threads = 16;
        List<String> emails = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            String email = "race%d-%s@test.demo".formatted(i, UUID.randomUUID().toString().substring(0, 6));
            auth.register(new RegisterRequest(email, "password-123", "Racer", Role.STUDENT));
            emails.add(email);
        }

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger created = new AtomicInteger(), conflicts = new AtomicInteger(), other = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (String email : emails) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    bookings.book(email, req);
                    created.incrementAndGet();
                } catch (ApiException e) {
                    if (e.getStatus() == HttpStatus.CONFLICT) conflicts.incrementAndGet();
                    else other.incrementAndGet();
                }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(created.get()).isEqualTo(1);
        assertThat(conflicts.get()).isEqualTo(threads - 1);
        assertThat(other.get()).isZero();
    }
}
