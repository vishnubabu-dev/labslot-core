package com.vishnubabu.labslot.repository;
import com.vishnubabu.labslot.domain.Room;
import com.vishnubabu.labslot.domain.Enums.BookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
public interface RoomRepository extends JpaRepository<Room, Long> {
    List<Room> findByActiveTrueOrderByNameAsc();

    /** Row lock serializes booking attempts per room (see BookingService). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Room r where r.id = :id")
    Optional<Room> findByIdForUpdate(@Param("id") Long id);

    /**
     * Availability search: active rooms matching filters with NO overlapping
     * confirmed booking. NOT EXISTS + composite index (room_id,start,end)
     * keeps this an index probe per room instead of a full bookings scan.
     */
    @Query("""
        select r from Room r
        where r.active = true
          and r.capacity >= :minCapacity
          and (:type is null or lower(r.type) = lower(:type))
          and (:building is null or lower(r.building) like lower(concat('%', :building, '%')))
          and not exists (
                select b.id from Booking b
                where b.room = r and b.status = :confirmed
                  and b.startTime < :end and b.endTime > :start)
        order by r.capacity asc, r.name asc
        """)
    List<Room> findAvailable(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
                             @Param("minCapacity") int minCapacity,
                             @Param("type") String type, @Param("building") String building,
                             @Param("confirmed") BookingStatus confirmed);
}
