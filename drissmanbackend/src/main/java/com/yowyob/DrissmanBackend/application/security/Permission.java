package com.yowyob.DrissmanBackend.application.security;

import com.yowyob.DrissmanBackend.domain.model.StaffRole;
import java.util.List;
import java.util.stream.Stream;

/** Permissions DRISSMAN, à déclarer dans le Kernel qui les place dans le jeton. */
public enum Permission {
    LESSON_READ("drissman:lesson:read"),
    LESSON_PLAN("drissman:lesson:plan"),
    LESSON_EXECUTE("drissman:lesson:execute"),
    FLEET_MANAGE("drissman:fleet:manage"),
    STAFF_MANAGE("drissman:staff:manage"),
    OFFER_MANAGE("drissman:offer:manage"),
    ENROLLMENT_READ("drissman:enrollment:read"),
    ENROLLMENT_MANAGE("drissman:enrollment:manage"),
    DOCUMENT_REVIEW("drissman:document:review"),
    PLATFORM_MANAGE("drissman:platform:manage");

    private final String code;

    Permission(String code) { this.code = code; }

    public String code() { return code; }

    /** Droits envoyés au Kernel avec l'invitation d'un collaborateur. */
    public static List<String> of(StaffRole role) {
        return switch (role) {
            case MONITEUR -> codes(LESSON_EXECUTE);
            case SECRETAIRE -> codes(ENROLLMENT_READ, DOCUMENT_REVIEW);
            case GERANT -> codes(LESSON_READ, LESSON_PLAN, FLEET_MANAGE, STAFF_MANAGE, OFFER_MANAGE,
                    ENROLLMENT_READ, ENROLLMENT_MANAGE);
        };
    }

    private static List<String> codes(Permission... all) {
        return Stream.of(all).map(Permission::code).toList();
    }
}
