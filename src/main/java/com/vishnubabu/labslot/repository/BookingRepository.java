package com.vishnubabu.labslot.repository;
import com.vishnubabu.labslot.domain.Booking;
import com.vishnubabu.labslot.domain.Enums.BookingStatus;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
public interface BookingRepository extends JpaRepository<Booking, Long> {
    /** Overlap predicate: existing.start < new.end AND existing.end > new.start. */
    @Query("""
        select count(b) from Booking b
        where b.room.id = :roomId and b.status = :confirmed
          and b.startTime < :end and b.endTime > :start
        """)
    long countOverlapping(@Param("roomId") Long roomId, @Param("start") LocalDateTime start,
                          @Param("end") LocalDateTime end,
                          @Param("confirmed") BookingStatus confirmed);
    List<Booking> findByUserIdOrderByStartTimeDesc(Long userId);
    List<Booking> findAllByOrderByStartTimeDesc();
}
