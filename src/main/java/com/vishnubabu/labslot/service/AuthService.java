package com.vishnubabu.labslot.service;

import com.vishnubabu.labslot.domain.*;
import com.vishnubabu.labslot.domain.Enums.Role;
import com.vishnubabu.labslot.dto.Dtos.*;
import com.vishnubabu.labslot.repository.*;
import com.vishnubabu.labslot.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final UserRepository users;
    private final AuditRepository audit;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    public AuthService(UserRepository users, AuditRepository audit, PasswordEncoder encoder, JwtService jwt) {
        this.users = users; this.audit = audit; this.encoder = encoder; this.jwt = jwt;
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        Role role = req.role() == null ? Role.STUDENT : req.role();
        if (role == Role.ADMIN) throw ApiException.forbidden("ADMIN accounts cannot self-register");
        String email = req.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) throw ApiException.conflict("Email already registered");
        User user = users.save(new User(email, encoder.encode(req.password()), req.fullName().trim(), role));
        audit.save(new AuditLog(email, "REGISTER", "User", user.getId(), "role=" + role));
        return new AuthResponse(jwt.issue(user), user.getEmail(), user.getFullName(), user.getRole());
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        User user = users.findByEmailIgnoreCase(req.email().trim())
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));
        if (!encoder.matches(req.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid email or password");
        }
        return new AuthResponse(jwt.issue(user), user.getEmail(), user.getFullName(), user.getRole());
    }

    @Transactional(readOnly = true)
    public User requireUser(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> ApiException.unauthorized("Unknown user"));
    }
}
