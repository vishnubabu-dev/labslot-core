package com.vishnubabu.labslot.domain;

public final class Enums {
    private Enums() {}
    public enum Role { STUDENT, FACULTY, ADMIN }
    public enum BookingStatus { CONFIRMED, CANCELLED }
    public enum WaitlistStatus { WAITING, PROMOTED, CANCELLED }
}
