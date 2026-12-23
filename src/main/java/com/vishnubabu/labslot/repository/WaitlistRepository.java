package com.vishnubabu.labslot.repository;
import com.vishnubabu.labslot.domain.WaitlistEntry;
import com.vishnubabu.labslot.domain.Enums.WaitlistStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.List;
public interface WaitlistRepository extends JpaRepository<WaitlistEntry, Long> {
    List<WaitlistEntry> findByRoomIdAndStatusOrderByCreatedAtAsc(Long roomId, WaitlistStatus status);
    List<WaitlistEntry> findByUserIdOrderByCreatedAtDesc(Long userId);
    boolean existsByUserIdAndRoomIdAndStartTimeAndEndTimeAndStatus(
            Long userId, Long roomId, LocalDateTime start, LocalDateTime end, WaitlistStatus status);
}
