package com.vishnubabu.labslot.config;

import com.vishnubabu.labslot.domain.*;
import com.vishnubabu.labslot.domain.Enums.Role;
import com.vishnubabu.labslot.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Demo seed, only when app.seed-demo=true (local profile / SEED_DEMO env).
 * Demo passwords below are public demo credentials, NOT real secrets.
 * Never enable seed-demo in production.
 */
@Component
public class SeedData implements CommandLineRunner {
    private final UserRepository users;
    private final RoomRepository rooms;
    private final PasswordEncoder encoder;
    private final boolean enabled;

    public SeedData(UserRepository users, RoomRepository rooms, PasswordEncoder encoder,
                    @Value("${app.seed-demo:false}") boolean enabled) {
        this.users = users; this.rooms = rooms; this.encoder = encoder; this.enabled = enabled;
    }

    @Override
    public void run(String... args) {
        if (!enabled || users.count() > 0) return;
        users.save(new User("admin@labslot.demo", encoder.encode("admin-demo-pass"), "Demo Admin", Role.ADMIN));
        users.save(new User("faculty@labslot.demo", encoder.encode("faculty-demo-pass"), "Demo Faculty", Role.FACULTY));
        users.save(new User("student@labslot.demo", encoder.encode("student-demo-pass"), "Demo Student", Role.STUDENT));
        rooms.save(new Room("CS Lab 1", "Tech Park", 60, "LAB"));
        rooms.save(new Room("CS Lab 2", "Tech Park", 60, "LAB"));
        rooms.save(new Room("AIoT Lab", "Tech Park", 40, "LAB"));
        rooms.save(new Room("Study Room A", "Library", 8, "STUDY"));
        rooms.save(new Room("Study Room B", "Library", 12, "STUDY"));
        rooms.save(new Room("Seminar Hall", "Main Block", 120, "SEMINAR"));
    }
}
