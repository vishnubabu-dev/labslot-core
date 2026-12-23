package com.vishnubabu.labslot.service;

import com.vishnubabu.labslot.domain.*;
import com.vishnubabu.labslot.domain.Enums.BookingStatus;
import com.vishnubabu.labslot.dto.Dtos.*;
import com.vishnubabu.labslot.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class RoomService {
    private final RoomRepository rooms;
    private final AuditRepository audit;

    public RoomService(RoomRepository rooms, AuditRepository audit) {
        this.rooms = rooms; this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<RoomResponse> list() {
        return rooms.findByActiveTrueOrderByNameAsc().stream().map(RoomResponse::of).toList();
    }

    @Transactional(readOnly = true)
    public List<RoomResponse> availability(LocalDateTime start, LocalDateTime end,
                                           int minCapacity, String type, String building) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw ApiException.badRequest("end must be after start");
        }
        return rooms.findAvailable(start, end, Math.max(1, minCapacity),
                        blankToNull(type), blankToNull(building), BookingStatus.CONFIRMED)
                .stream().map(RoomResponse::of).toList();
    }

    @Transactional
    public RoomResponse create(String actorEmail, RoomRequest req) {
        Room room = rooms.save(new Room(req.name().trim(), req.building().trim(), req.capacity(), req.type().trim()));
        audit.save(new AuditLog(actorEmail, "ROOM_CREATE", "Room", room.getId(), room.getName()));
        return RoomResponse.of(room);
    }

    @Transactional
    public RoomResponse deactivate(String actorEmail, Long roomId) {
        Room room = rooms.findById(roomId)
                .orElseThrow(() -> ApiException.notFound("Room not found: " + roomId));
        room.setActive(false);
        rooms.save(room);
        audit.save(new AuditLog(actorEmail, "ROOM_DEACTIVATE", "Room", room.getId(), room.getName()));
        return RoomResponse.of(room);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
