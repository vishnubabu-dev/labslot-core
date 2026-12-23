package com.vishnubabu.labslot.service;

import com.vishnubabu.labslot.domain.*;
import com.vishnubabu.labslot.domain.Enums.*;
import com.vishnubabu.labslot.dto.Dtos.*;
import com.vishnubabu.labslot.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Booking core.
 *
 * Concurrency strategy: pessimistic row lock on the Room row
 * (SELECT ... FOR UPDATE) inside the booking transaction. All booking /
 * cancellation / waitlist-promotion attempts for the same room serialize on
 * that lock, so the overlap check + insert is atomic per room. Different
 * rooms proceed in parallel. This is portable (Postgres + H2) unlike a
 * Postgres exclusion constraint (EXCLUDE USING gist) — see README tradeoffs;
 * the exclusion constraint is the documented production hardening step.
 */
@Service
public class BookingService {
    static final Duration MAX_DURATION = Duration.ofHours(8);

    private final RoomRepository rooms;
    private final BookingRepository bookings;
    private final WaitlistRepository waitlist;
    private final AuditRepository audit;
    private final AuthService auth;

    public BookingService(RoomRepository rooms, BookingRepository bookings,
                          WaitlistRepository waitlist, AuditRepository audit, AuthService auth) {
        this.rooms = rooms; this.bookings = bookings; this.waitlist = waitlist;
        this.audit = audit; this.auth = auth;
    }

    static void validateWindow(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw ApiException.badRequest("endTime must be after startTime");
        }
        if (Duration.between(start, end).compareTo(MAX_DURATION) > 0) {
            throw ApiException.badRequest("Booking cannot exceed 8 hours");
        }
        if (start.isBefore(LocalDateTime.now().minusMinutes(5))) {
            throw ApiException.badRequest("startTime cannot be in the past");
        }
    }

    private Room lockRoom(Long roomId) {
        Room room = rooms.findByIdForUpdate(roomId)
                .orElseThrow(() -> ApiException.notFound("Room not found: " + roomId));
        if (!room.isActive()) throw ApiException.badRequest("Room is inactive");
        return room;
    }

    private boolean hasConflict(Long roomId, LocalDateTime start, LocalDateTime end) {
        return bookings.countOverlapping(roomId, start, end, BookingStatus.CONFIRMED) > 0;
    }

    @Transactional
    public BookingResponse book(String email, BookingRequest req) {
        validateWindow(req.startTime(), req.endTime());
        User user = auth.requireUser(email);
        Room room = lockRoom(req.roomId());
        if (hasConflict(room.getId(), req.startTime(), req.endTime())) {
            throw ApiException.conflict("Room already booked for an overlapping slot; join the waitlist");
        }
        Booking booking = bookings.save(new Booking(user, room, req.startTime(), req.endTime()));
        audit.save(new AuditLog(email, "BOOK", "Booking", booking.getId(),
                room.getName() + " " + req.startTime() + ".." + req.endTime()));
        return BookingResponse.of(booking);
    }

    @Transactional
    public BookingResponse cancel(String email, Long bookingId) {
        User user = auth.requireUser(email);
        Booking booking = bookings.findById(bookingId)
                .orElseThrow(() -> ApiException.notFound("Booking not found: " + bookingId));
        if (!booking.getUser().getId().equals(user.getId()) && user.getRole() != Role.ADMIN) {
            throw ApiException.forbidden("Cannot cancel another user's booking");
        }
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw ApiException.conflict("Booking already cancelled");
        }
        // Same per-room lock as book(): promotion below is race-free vs new bookings.
        Room room = lockRoom(booking.getRoom().getId());
        booking.setStatus(BookingStatus.CANCELLED);
        bookings.save(booking);
        audit.save(new AuditLog(email, "CANCEL", "Booking", booking.getId(), room.getName()));
        promoteWaitlist(room);
        return BookingResponse.of(booking);
    }

    /** FIFO: promote every waiting entry that now fits without conflict. */
    private void promoteWaitlist(Room room) {
        for (WaitlistEntry entry : waitlist.findByRoomIdAndStatusOrderByCreatedAtAsc(room.getId(), WaitlistStatus.WAITING)) {
            if (entry.getEndTime().isBefore(LocalDateTime.now())) {
                entry.setStatus(WaitlistStatus.CANCELLED);
                waitlist.save(entry);
                continue;
            }
            if (!hasConflict(room.getId(), entry.getStartTime(), entry.getEndTime())) {
                Booking promoted = bookings.save(new Booking(entry.getUser(), room,
                        entry.getStartTime(), entry.getEndTime()));
                entry.setStatus(WaitlistStatus.PROMOTED);
                waitlist.save(entry);
                audit.save(new AuditLog("system", "WAITLIST_PROMOTED", "Booking", promoted.getId(),
                        entry.getUser().getEmail() + " " + room.getName()));
            }
        }
    }

    @Transactional
    public WaitlistResponse joinWaitlist(String email, BookingRequest req) {
        validateWindow(req.startTime(), req.endTime());
        User user = auth.requireUser(email);
        Room room = lockRoom(req.roomId());
        if (!hasConflict(room.getId(), req.startTime(), req.endTime())) {
            throw ApiException.badRequest("Slot is available; book it directly instead of waitlisting");
        }
        if (waitlist.existsByUserIdAndRoomIdAndStartTimeAndEndTimeAndStatus(
                user.getId(), room.getId(), req.startTime(), req.endTime(), WaitlistStatus.WAITING)) {
            throw ApiException.conflict("Already on the waitlist for this slot");
        }
        WaitlistEntry entry = waitlist.save(new WaitlistEntry(user, room, req.startTime(), req.endTime()));
        audit.save(new AuditLog(email, "WAITLIST_JOIN", "WaitlistEntry", entry.getId(), room.getName()));
        return WaitlistResponse.of(entry);
    }

    @Transactional
    public WaitlistResponse leaveWaitlist(String email, Long entryId) {
        User user = auth.requireUser(email);
        WaitlistEntry entry = waitlist.findById(entryId)
                .orElseThrow(() -> ApiException.notFound("Waitlist entry not found: " + entryId));
        if (!entry.getUser().getId().equals(user.getId()) && user.getRole() != Role.ADMIN) {
            throw ApiException.forbidden("Cannot remove another user's waitlist entry");
        }
        entry.setStatus(WaitlistStatus.CANCELLED);
        waitlist.save(entry);
        audit.save(new AuditLog(email, "WAITLIST_LEAVE", "WaitlistEntry", entry.getId(), entry.getRoom().getName()));
        return WaitlistResponse.of(entry);
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> myBookings(String email) {
        return bookings.findByUserIdOrderByStartTimeDesc(auth.requireUser(email).getId())
                .stream().map(BookingResponse::of).toList();
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> allBookings() {
        return bookings.findAllByOrderByStartTimeDesc().stream().map(BookingResponse::of).toList();
    }

    @Transactional(readOnly = true)
    public List<WaitlistResponse> myWaitlist(String email) {
        return waitlist.findByUserIdOrderByCreatedAtDesc(auth.requireUser(email).getId())
                .stream().map(WaitlistResponse::of).toList();
    }
}
