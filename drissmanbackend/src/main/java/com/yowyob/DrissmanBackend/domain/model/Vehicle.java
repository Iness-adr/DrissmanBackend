package com.yowyob.DrissmanBackend.domain.model;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Véhicule d'un site. {@code id} est l'identifiant de la ressource Kernel. */
public record Vehicle(UUID id, UUID organizationId, UUID siteId, String registration, String brand, String model,
        Set<LicenceCode> licenceCategories, int version) {

    /** « lt-123 ab » et « LT 123 AB » désignent le même véhicule. */
    public static String normalizeRegistration(String value) {
        String normalized = value == null ? "" : value.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (normalized.isEmpty()) {
            throw new DomainException(DomainException.Kind.INVALID, "INVALID_REGISTRATION",
                    "L'immatriculation est obligatoire.");
        }
        return normalized;
    }

    public void requireCompatible(LicenceCode category) {
        if (!licenceCategories.contains(category)) {
            throw DomainException.rule("VEHICLE_NOT_COMPATIBLE",
                    "Ce véhicule ne convient pas au permis " + category + ".");
        }
    }
}
