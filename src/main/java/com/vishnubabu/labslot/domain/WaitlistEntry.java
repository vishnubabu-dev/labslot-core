package com.vishnubabu.labslot.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import com.vishnubabu.labslot.domain.Enums.WaitlistStatus;

@Entity
@Table(name = "waitlist_entries")
public class WaitlistEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id") private User user;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "room_id") private Room room;
    @Column(name = "start_time", nullable = false) private LocalDateTime startTime;
    @Column(name = "end_time", nullable = false) private LocalDateTime endTime;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private WaitlistStatus status = WaitlistStatus.WAITING;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt = LocalDateTime.now();

    protected WaitlistEntry() {}
    public WaitlistEntry(User user, Room room, LocalDateTime startTime, LocalDateTime endTime) {
        this.user = user; this.room = room; this.startTime = startTime; this.endTime = endTime;
    }
    public Long getId() { return id; }
    public User getUser() { return user; }
    public Room getRoom() { return room; }
    public LocalDateTime getStartTime() { return startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public WaitlistStatus getStatus() { return status; }
    public void setStatus(WaitlistStatus status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
