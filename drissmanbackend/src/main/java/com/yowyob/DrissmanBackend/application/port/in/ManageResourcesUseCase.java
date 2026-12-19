package com.yowyob.DrissmanBackend.application.port.in;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import com.yowyob.DrissmanBackend.domain.model.Unavailability;
import com.yowyob.DrissmanBackend.domain.model.Vehicle;
import com.yowyob.DrissmanBackend.domain.model.WeeklySlot;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Véhicules, personnel et indisponibilités d'un site (EF-GER-002, EF-GER-012). */
public interface ManageResourcesUseCase {
    Mono<Vehicle> createVehicle(AuthenticatedUser user, UUID siteId, VehicleCommand command);

    Mono<Vehicle> updateVehicle(AuthenticatedUser user, UUID vehicleId, int expectedVersion, VehicleCommand command);

    Mono<Vehicle> vehicle(AuthenticatedUser user, UUID vehicleId);

    Mono<List<Vehicle>> vehicles(AuthenticatedUser user, UUID siteId);

    Mono<Blocked> blockVehicle(AuthenticatedUser user, UUID vehicleId, TimeSlot slot, String reason);

    Mono<Blocked> blockInstructor(AuthenticatedUser user, UUID instructorId, TimeSlot slot, String reason);

    Mono<Void> cancelUnavailability(AuthenticatedUser user, UUID unavailabilityId);

    Mono<List<Staff>> staff(AuthenticatedUser user, UUID siteId);

    Mono<Set<LicenceCode>> setLicences(AuthenticatedUser user, UUID siteId, UUID instructorId,
            Set<LicenceCode> licences);

    Mono<Map<UUID, List<WeeklySlot>>> availability(AuthenticatedUser user, UUID instructorId);

    Mono<List<WeeklySlot>> setAvailability(AuthenticatedUser user, UUID siteId, UUID instructorId,
            List<WeeklySlot> slots);

    record VehicleCommand(String registration, String brand, String model, Set<LicenceCode> licenceCategories) {
    }

    /** Séances déjà planifiées à revoir par le gérant. */
    record Blocked(Unavailability unavailability, List<Lesson> impactedLessons) {
    }

    record Staff(UUID membershipId, PersonRef user, String roleName, Set<LicenceCode> licenceCategories) {
    }
}
