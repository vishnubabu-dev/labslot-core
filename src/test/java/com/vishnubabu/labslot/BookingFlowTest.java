package com.vishnubabu.labslot;

import com.fasterxml.jackson.databind.*;
import com.vishnubabu.labslot.domain.Room;
import com.vishnubabu.labslot.repository.RoomRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class BookingFlowTest {
    @Autowired MockMvc mvc;
    @Autowired RoomRepository rooms;
    private final ObjectMapper json = new ObjectMapper();
    private static final DateTimeFormatter F = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private String uniq() { return UUID.randomUUID().toString().substring(0, 8); }
    private LocalDateTime slotStart() {
        return LocalDateTime.now().plusDays(30).withMinute(0).withSecond(0).withNano(0)
                .plusHours(Math.abs(uniq().hashCode()) % 500);
    }

    private String register(String role) throws Exception {
        String email = "u" + uniq() + "@test.demo";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password-123\",\"fullName\":\"Test User\",\"role\":\"%s\"}"
                                .formatted(email, role)))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    private Room newRoom() {
        return rooms.save(new Room("Room-" + uniq(), "Test Block", 10, "LAB"));
    }

    private String bookingJson(Long roomId, LocalDateTime s, LocalDateTime e) {
        return "{\"roomId\":%d,\"startTime\":\"%s\",\"endTime\":\"%s\"}".formatted(roomId, s.format(F), e.format(F));
    }

    @Test
    void registerLoginAndMe() throws Exception {
        String email = "u" + uniq() + "@test.demo";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password-123\",\"fullName\":\"A B\",\"role\":\"STUDENT\"}".formatted(email)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("STUDENT"));
        // duplicate email -> 409
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password-123\",\"fullName\":\"A B\",\"role\":\"STUDENT\"}".formatted(email)))
                .andExpect(status().isConflict());
        // wrong password -> 401
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"wrong-password\"}".formatted(email)))
                .andExpect(status().isUnauthorized());
        MvcResult login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"password-123\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn();
        String token = json.readTree(login.getResponse().getContentAsString()).get("token").asText();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void adminCannotSelfRegisterAndRoleGatesHold() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a%s@test.demo\",\"password\":\"password-123\",\"fullName\":\"X\",\"role\":\"ADMIN\"}".formatted(uniq())))
                .andExpect(status().isForbidden());
        String student = register("STUDENT");
        mvc.perform(post("/api/rooms").header("Authorization", "Bearer " + student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"R-%s\",\"building\":\"B\",\"capacity\":5,\"type\":\"LAB\"}".formatted(uniq())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/audit").header("Authorization", "Bearer " + student))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(1L, slotStart(), slotStart().plusHours(1))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void bookingConflictAndAdjacency() throws Exception {
        String t1 = register("STUDENT"), t2 = register("FACULTY");
        Room room = newRoom();
        LocalDateTime s = slotStart(), e = s.plusHours(2);
        mvc.perform(post("/api/bookings").header("Authorization", "Bearer " + t1)
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(room.getId(), s, e)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        // overlapping -> 409
        mvc.perform(post("/api/bookings").header("Authorization", "Bearer " + t2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(room.getId(), s.plusHours(1), e.plusHours(1))))
                .andExpect(status().isConflict());
        // adjacent (starts exactly at previous end) -> allowed
        mvc.perform(post("/api/bookings").header("Authorization", "Bearer " + t2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(room.getId(), e, e.plusHours(1))))
                .andExpect(status().isCreated());
        // invalid window -> 400
        mvc.perform(post("/api/bookings").header("Authorization", "Bearer " + t1)
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(room.getId(), e, s)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void waitlistPromotionOnCancel() throws Exception {
        String t1 = register("STUDENT"), t2 = register("STUDENT");
        Room room = newRoom();
        LocalDateTime s = slotStart(), e = s.plusHours(1);
        MvcResult booked = mvc.perform(post("/api/bookings").header("Authorization", "Bearer " + t1)
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(room.getId(), s, e)))
                .andExpect(status().isCreated()).andReturn();
        long bookingId = json.readTree(booked.getResponse().getContentAsString()).get("id").asLong();
        // t2 waitlists the taken slot
        mvc.perform(post("/api/waitlist").header("Authorization", "Bearer " + t2)
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(room.getId(), s, e)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("WAITING"));
        // t2 cannot cancel t1's booking
        mvc.perform(delete("/api/bookings/" + bookingId).header("Authorization", "Bearer " + t2))
                .andExpect(status().isForbidden());
        // t1 cancels -> t2 auto-promoted
        mvc.perform(delete("/api/bookings/" + bookingId).header("Authorization", "Bearer " + t1))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        MvcResult mine = mvc.perform(get("/api/bookings/me").header("Authorization", "Bearer " + t2))
                .andExpect(status().isOk()).andReturn();
        JsonNode arr = json.readTree(mine.getResponse().getContentAsString());
        assertThat(arr.size()).isEqualTo(1);
        assertThat(arr.get(0).get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(arr.get(0).get("roomId").asLong()).isEqualTo(room.getId());
        MvcResult wait = mvc.perform(get("/api/waitlist/me").header("Authorization", "Bearer " + t2))
                .andExpect(status().isOk()).andReturn();
        assertThat(json.readTree(wait.getResponse().getContentAsString()).get(0).get("status").asText())
                .isEqualTo("PROMOTED");
    }

    @Test
    void availabilitySearchExcludesBookedRooms() throws Exception {
        String t1 = register("STUDENT");
        Room room = newRoom();
        LocalDateTime s = slotStart(), e = s.plusHours(1);
        mvc.perform(post("/api/bookings").header("Authorization", "Bearer " + t1)
                        .contentType(MediaType.APPLICATION_JSON).content(bookingJson(room.getId(), s, e)))
                .andExpect(status().isCreated());
        MvcResult r = mvc.perform(get("/api/rooms/availability")
                        .param("start", s.format(F)).param("end", e.format(F)).param("minCapacity", "1"))
                .andExpect(status().isOk()).andReturn();
        for (JsonNode node : json.readTree(r.getResponse().getContentAsString())) {
            assertThat(node.get("id").asLong()).isNotEqualTo(room.getId());
        }
        // free window next day includes the room
        MvcResult r2 = mvc.perform(get("/api/rooms/availability")
                        .param("start", s.plusDays(1).format(F)).param("end", e.plusDays(1).format(F)))
                .andExpect(status().isOk()).andReturn();
        boolean found = false;
        for (JsonNode node : json.readTree(r2.getResponse().getContentAsString())) {
            if (node.get("id").asLong() == room.getId()) found = true;
        }
        assertThat(found).isTrue();
    }

    @Test
    void waitlistRejectedWhenSlotFree() throws Exception {
        String t1 = register("STUDENT");
        Room room = newRoom();
        LocalDateTime s = slotStart();
        mvc.perform(post("/api/waitlist").header("Authorization", "Bearer " + t1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingJson(room.getId(), s, s.plusHours(1))))
                .andExpect(status().isBadRequest());
    }
}
