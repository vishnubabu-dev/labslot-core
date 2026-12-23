package com.vishnubabu.labslot.domain;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "rooms")
public class Room {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true) private String name;
    @Column(nullable = false) private String building;
    @Column(nullable = false) private int capacity;
    @Column(nullable = false) private String type;
    @Column(nullable = false) private boolean active = true;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt = LocalDateTime.now();

    protected Room() {}
    public Room(String name, String building, int capacity, String type) {
        this.name = name; this.building = building; this.capacity = capacity; this.type = type;
    }
    public Long getId() { return id; }
    public String getName() { return name; }
    public String getBuilding() { return building; }
    public int getCapacity() { return capacity; }
    public String getType() { return type; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
