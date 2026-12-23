package com.vishnubabu.labslot.controller;

import com.vishnubabu.labslot.dto.Dtos.*;
import com.vishnubabu.labslot.repository.AuditRepository;
import com.vishnubabu.labslot.service.*;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** REST controllers grouped in one file for a compact, readable API surface. */
public final class Controllers {
    private Controllers() {}

    @RestController
    @RequestMapping("/api")
    public static class HealthController {
        @GetMapping("/health")
        public Map<String, String> health() { return Map.of("status", "UP", "service", "labslot-core"); }
    }

    @RestController
    @RequestMapping("/api/auth")
    public static class AuthController {
        private final AuthService auth;
        public AuthController(AuthService auth) { this.auth = auth; }

        @PostMapping("/register")
        public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest req) {
            return ResponseEntity.status(HttpStatus.CREATED).body(auth.register(req));
        }
        @PostMapping("/login")
        public AuthResponse login(@Valid @RequestBody LoginRequest req) { return auth.login(req); }
        @GetMapping("/me")
        public UserResponse me(Authentication authentication) {
            return UserResponse.of(auth.requireUser(authentication.getName()));
        }
    }

    @RestController
    @RequestMapping("/api/rooms")
    public static class RoomController {
        private final RoomService rooms;
        public RoomController(RoomService rooms) { this.rooms = rooms; }

        @GetMapping
        public List<RoomResponse> list() { return rooms.list(); }

        @GetMapping("/availability")
        public List<RoomResponse> availability(
                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end,
                @RequestParam(defaultValue = "1") int minCapacity,
                @RequestParam(required = false) String type,
                @RequestParam(required = false) String building) {
            return rooms.availability(start, end, minCapacity, type, building);
        }

        @PostMapping
        public ResponseEntity<RoomResponse> create(Authentication a, @Valid @RequestBody RoomRequest req) {
            return ResponseEntity.status(HttpStatus.CREATED).body(rooms.create(a.getName(), req));
        }

        @DeleteMapping("/{id}")
        public RoomResponse deactivate(Authentication a, @PathVariable Long id) {
            return rooms.deactivate(a.getName(), id);
        }
    }

    @RestController
    @RequestMapping("/api")
    public static class BookingController {
        private final BookingService bookings;
        public BookingController(BookingService bookings) { this.bookings = bookings; }

        @PostMapping("/bookings")
        public ResponseEntity<BookingResponse> book(Authentication a, @Valid @RequestBody BookingRequest req) {
            return ResponseEntity.status(HttpStatus.CREATED).body(bookings.book(a.getName(), req));
        }
        @GetMapping("/bookings/me")
        public List<BookingResponse> mine(Authentication a) { return bookings.myBookings(a.getName()); }
        @GetMapping("/bookings")
        public List<BookingResponse> all() { return bookings.allBookings(); }
        @DeleteMapping("/bookings/{id}")
        public BookingResponse cancel(Authentication a, @PathVariable Long id) {
            return bookings.cancel(a.getName(), id);
        }
        @PostMapping("/waitlist")
        public ResponseEntity<WaitlistResponse> joinWaitlist(Authentication a, @Valid @RequestBody BookingRequest req) {
            return ResponseEntity.status(HttpStatus.CREATED).body(bookings.joinWaitlist(a.getName(), req));
        }
        @GetMapping("/waitlist/me")
        public List<WaitlistResponse> myWaitlist(Authentication a) { return bookings.myWaitlist(a.getName()); }
        @DeleteMapping("/waitlist/{id}")
        public WaitlistResponse leaveWaitlist(Authentication a, @PathVariable Long id) {
            return bookings.leaveWaitlist(a.getName(), id);
        }
    }

    @RestController
    @RequestMapping("/api/audit")
    public static class AuditController {
        private final AuditRepository audit;
        public AuditController(AuditRepository audit) { this.audit = audit; }
        @GetMapping
        public List<AuditResponse> list() {
            return audit.findTop200ByOrderByCreatedAtDesc().stream().map(AuditResponse::of).toList();
        }
    }

    @RestControllerAdvice
    public static class ErrorHandler {
        @ExceptionHandler(ApiException.class)
        public ResponseEntity<ErrorResponse> api(ApiException e) {
            return ResponseEntity.status(e.getStatus())
                    .body(new ErrorResponse(e.getStatus().name().toLowerCase(), e.getMessage()));
        }
        @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
        public ResponseEntity<ErrorResponse> validation(
                org.springframework.web.bind.MethodArgumentNotValidException e) {
            String msg = e.getBindingResult().getFieldErrors().stream()
                    .map(f -> f.getField() + ": " + f.getDefaultMessage())
                    .reduce((x, y) -> x + "; " + y).orElse("Validation failed");
            return ResponseEntity.badRequest().body(new ErrorResponse("bad_request", msg));
        }
        @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
        public ResponseEntity<ErrorResponse> integrity(
                org.springframework.dao.DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorResponse("conflict", "Uniqueness or constraint violation"));
        }
    }
}
