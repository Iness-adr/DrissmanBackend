package com.yowyob.DrissmanBackend.domain.model;

import java.util.List;

/** Refus métier : un code stable pour les clients de l'API et un message lisible. */
public class DomainException extends RuntimeException {

    public enum Kind { INVALID, FORBIDDEN, NOT_FOUND, CONFLICT, STALE_VERSION, RULE }

    private final Kind kind;
    private final String code;
    private final transient List<SlotConflict> conflicts;
    private final transient List<AvailableSlot> alternatives;

    public DomainException(Kind kind, String code, String message) {
        this(kind, code, message, List.of(), List.of());
    }

    private DomainException(Kind kind, String code, String message, List<SlotConflict> conflicts,
            List<AvailableSlot> alternatives) {
        super(message);
        this.kind = kind;
        this.code = code;
        this.conflicts = conflicts;
        this.alternatives = alternatives;
    }

    public static DomainException rule(String code, String message) {
        return new DomainException(Kind.RULE, code, message);
    }

    public static DomainException conflict(String code, String message) {
        return new DomainException(Kind.CONFLICT, code, message);
    }

    public static DomainException notFound(String what) {
        return new DomainException(Kind.NOT_FOUND, "NOT_FOUND", what + " introuvable.");
    }

    public static DomainException forbidden(String message) {
        return new DomainException(Kind.FORBIDDEN, "ACCESS_DENIED", message);
    }

    /** RM-007 : le refus nomme la ressource occupée. */
    public static DomainException scheduleConflict(List<SlotConflict> conflicts) {
        return new DomainException(Kind.CONFLICT, "SCHEDULE_CONFLICT",
                "Le créneau est déjà occupé ou bloqué pour au moins une ressource.", conflicts, List.of());
    }

    /** RM-007 : le refus propose d'autres créneaux. */
    public DomainException withAlternatives(List<AvailableSlot> slots) {
        return new DomainException(kind, code, getMessage(), conflicts, slots);
    }

    public Kind kind() { return kind; }

    public String code() { return code; }

    public List<SlotConflict> conflicts() { return conflicts; }

    public List<AvailableSlot> alternatives() { return alternatives; }
}
