package com.vishnubabu.labslot.dto;

import com.vishnubabu.labslot.domain.*;
import com.vishnubabu.labslot.domain.Enums.Role;
import jakarta.validation.constraints.*;

import java.time.LocalDateTime;

public final class Dtos {
    private Dtos() {}

    public record RegisterRequest(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 120) String fullName,
            Role role) {}

    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {}

    public record AuthResponse(String token, String email, String fullName, Role role) {}
    public record UserResponse(Long id, String email, String fullName, Role role) {
        public static UserResponse of(User u) { return new UserResponse(u.getId(), u.getEmail(), u.getFullName(), u.getRole()); }
    }

    public record RoomRequest(@NotBlank String name, @NotBlank String building,
                              @Min(1) @Max(1000) int capacity, @NotBlank String type) {}
    public record RoomResponse(Long id, String name, String building, int capacity, String type, boolean active) {
        public static RoomResponse of(Room r) {
            return new RoomResponse(r.getId(), r.getName(), r.getBuilding(), r.getCapacity(), r.getType(), r.isActive());
        }
    }

    public record BookingRequest(@NotNull Long roomId, @NotNull LocalDateTime startTime, @NotNull LocalDateTime endTime) {}
    public record BookingResponse(Long id, Long roomId, String roomName, String userEmail,
                                  LocalDateTime startTime, LocalDateTime endTime, String status) {
        public static BookingResponse of(Booking b) {
            return new BookingResponse(b.getId(), b.getRoom().getId(), b.getRoom().getName(),
                    b.getUser().getEmail(), b.getStartTime(), b.getEndTime(), b.getStatus().name());
        }
    }

    public record WaitlistResponse(Long id, Long roomId, String roomName, String userEmail,
                                   LocalDateTime startTime, LocalDateTime endTime, String status) {
        public static WaitlistResponse of(WaitlistEntry w) {
            return new WaitlistResponse(w.getId(), w.getRoom().getId(), w.getRoom().getName(),
                    w.getUser().getEmail(), w.getStartTime(), w.getEndTime(), w.getStatus().name());
        }
    }

    public record AuditResponse(Long id, String actorEmail, String action, String entityType,
                                Long entityId, String details, LocalDateTime createdAt) {
        public static AuditResponse of(AuditLog a) {
            return new AuditResponse(a.getId(), a.getActorEmail(), a.getAction(), a.getEntityType(),
                    a.getEntityId(), a.getDetails(), a.getCreatedAt());
        }
    }

    public record ErrorResponse(String error, String message) {}
}
