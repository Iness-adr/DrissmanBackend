package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.port.in.ManageResourcesUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.ScheduleRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.StaffDirectoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.port.out.VehicleRegistryPort;
import com.yowyob.DrissmanBackend.application.port.out.VehicleRepositoryPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.application.security.SiteAccess;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import com.yowyob.DrissmanBackend.domain.model.ResourceKind;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import com.yowyob.DrissmanBackend.domain.model.Unavailability;
import com.yowyob.DrissmanBackend.domain.model.Vehicle;
import com.yowyob.DrissmanBackend.domain.model.WeeklySlot;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class ResourceService implements ManageResourcesUseCase {

    private final SiteAccess access;
    private final TransactionPort transaction;
    private final VehicleRegistryPort registry;
    private final VehicleRepositoryPort vehicles;
    private final ScheduleRepositoryPort schedule;
    private final LessonRepositoryPort lessons;
    private final StaffDirectoryPort staff;
    private final AuditPort audit;

    public ResourceService(SiteAccess access, TransactionPort transaction, VehicleRegistryPort registry,
            VehicleRepositoryPort vehicles, ScheduleRepositoryPort schedule, LessonRepositoryPort lessons,
            StaffDirectoryPort staff, AuditPort audit) {
        this.access = access;
        this.transaction = transaction;
        this.registry = registry;
        this.vehicles = vehicles;
        this.schedule = schedule;
        this.lessons = lessons;
        this.staff = staff;
        this.audit = audit;
    }

    @Override
    public Mono<Vehicle> createVehicle(AuthenticatedUser user, UUID siteId, VehicleCommand command) {
        String registration = Vehicle.normalizeRegistration(command.registration());
        String name = Stream.of(command.brand(), command.model(), registration)
                .filter(s -> s != null && !s.isBlank()).reduce((a, b) -> a + " " + b).orElse(registration);
        return access.require(user, siteId, Permission.FLEET_MANAGE)
                .then(Mono.defer(() -> transaction.execute(user,
                        () -> vehicles.registrationExists(user.organizationId(), registration))))
                .flatMap(exists -> exists ? Mono.<UUID>error(duplicate())
                        : registry.findOrRegister(user, siteId, registration, name))
                .flatMap(id -> transaction.execute(user, () -> vehicles.insert(new Vehicle(id, user.organizationId(),
                                siteId, registration, command.brand(), command.model(), command.licenceCategories(),
                                1))
                        .flatMap(v -> audited(user, "VEHICLE_CREATED", "VEHICLE", v.id(), null, null, v))));
    }

    static DomainException duplicate() {
        return DomainException.conflict("REGISTRATION_ALREADY_EXISTS", "Cette immatriculation est déjà enregistrée.");
    }

    @Override
    public Mono<Vehicle> updateVehicle(AuthenticatedUser user, UUID vehicleId, int expectedVersion,
            VehicleCommand command) {
        return vehicle(user, vehicleId).flatMap(before -> {
            if (before.version() != expectedVersion) return Mono.error(LessonService.staleVersion());
            if (!before.registration().equals(Vehicle.normalizeRegistration(command.registration()))) {
                return Mono.error(DomainException.rule("REGISTRATION_NOT_EDITABLE",
                        "Le Kernel ne permet pas de changer l'immatriculation d'une ressource."));
            }
            Vehicle after = new Vehicle(before.id(), before.organizationId(), before.siteId(), before.registration(),
                    command.brand(), command.model(), command.licenceCategories(), before.version() + 1);
            return transaction.execute(user, () -> vehicles.update(after)
                    .flatMap(v -> audited(user, "VEHICLE_UPDATED", "VEHICLE", v.id(), null, before, v)));
        });
    }

    @Override
    public Mono<Vehicle> vehicle(AuthenticatedUser user, UUID vehicleId) {
        return transaction.execute(user, () -> vehicles.find(vehicleId)
                        .switchIfEmpty(Mono.error(() -> DomainException.notFound("Véhicule"))))
                .flatMap(v -> access.require(user, v.siteId(), Permission.FLEET_MANAGE).thenReturn(v));
    }

    @Override
    public Mono<List<Vehicle>> vehicles(AuthenticatedUser user, UUID siteId) {
        return access.require(user, siteId, Permission.FLEET_MANAGE)
                .then(Mono.defer(() -> transaction.execute(user, () -> vehicles.findBySite(siteId))));
    }

    @Override
    public Mono<Blocked> blockVehicle(AuthenticatedUser user, UUID vehicleId, TimeSlot slot, String reason) {
        return vehicle(user, vehicleId).flatMap(v -> block(user, ResourceKind.VEHICLE, vehicleId, slot, reason));
    }

    @Override
    public Mono<Blocked> blockInstructor(AuthenticatedUser user, UUID instructorId, TimeSlot slot, String reason) {
        return requireManagedInstructor(user, instructorId, null)
                .then(Mono.defer(() -> block(user, ResourceKind.INSTRUCTOR, instructorId, slot, reason)));
    }

    /** Le verrou empêche une séance d'être planifiée pendant qu'on pose l'indisponibilité. */
    private Mono<Blocked> block(AuthenticatedUser user, ResourceKind kind, UUID resourceId, TimeSlot slot,
            String reason) {
        Unavailability wanted = new Unavailability(UUID.randomUUID(), user.organizationId(), kind, resourceId, slot,
                reason);
        return transaction.execute(user, () -> schedule.lock(List.of(resourceId))
                .then(Mono.defer(() -> schedule.insert(wanted)))
                .flatMap(u -> audited(user, "UNAVAILABILITY_CREATED", "UNAVAILABILITY", u.id(), reason, null, u))
                .flatMap(u -> lessons.plannedDuring(kind, resourceId, slot).map(found -> new Blocked(u, found))));
    }

    @Override
    public Mono<Void> cancelUnavailability(AuthenticatedUser user, UUID id) {
        return transaction.execute(user, () -> schedule.findUnavailability(id)
                        .switchIfEmpty(Mono.error(() -> DomainException.notFound("Indisponibilité"))))
                .flatMap(u -> (u.resourceType() == ResourceKind.VEHICLE ? vehicle(user, u.resourceId()).then()
                        : requireManagedInstructor(user, u.resourceId(), null))
                        .then(Mono.defer(() -> transaction.execute(user, () -> schedule.cancelUnavailability(id)
                                .then(Mono.defer(() -> audited(user, "UNAVAILABILITY_CANCELLED", "UNAVAILABILITY", id,
                                        null, u, u)))))))
                .then();
    }

    @Override
    public Mono<List<Staff>> staff(AuthenticatedUser user, UUID siteId) {
        return access.require(user, siteId, Permission.STAFF_MANAGE)
                .then(Mono.defer(() -> Mono.zip(staff.activeMembers(user), transaction.execute(user,
                        () -> schedule.instructorLicences(user.organizationId())))))
                .map(data -> data.getT1().stream().filter(m -> m.worksAt(siteId))
                        .map(m -> new Staff(m.membershipId(), new PersonRef(m.userId(), m.displayName()),
                                m.roleName(), data.getT2().getOrDefault(m.userId(), Set.of()))).toList());
    }

    @Override
    public Mono<Set<LicenceCode>> setLicences(AuthenticatedUser user, UUID siteId, UUID instructorId,
            Set<LicenceCode> licences) {
        return requireManagedInstructor(user, instructorId, siteId)
                .then(Mono.defer(() -> transaction.execute(user, () -> schedule
                        .instructorLicences(user.organizationId())
                        .flatMap(all -> schedule.replaceInstructorLicences(user.organizationId(), instructorId,
                                        licences)
                                .then(Mono.defer(() -> audited(user, "INSTRUCTOR_LICENCES_SET", "INSTRUCTOR",
                                        instructorId, null, all.getOrDefault(instructorId, Set.of()), licences)))))));
    }

    @Override
    public Mono<Map<UUID, List<WeeklySlot>>> availability(AuthenticatedUser user, UUID instructorId) {
        Mono<Void> allowed = user.userId().equals(instructorId) && user.organizationId() != null ? Mono.empty()
                : requireManagedInstructor(user, instructorId, null);
        return allowed.then(Mono.defer(() -> transaction.execute(user,
                () -> schedule.availabilityBySite(instructorId))));
    }

    @Override
    public Mono<List<WeeklySlot>> setAvailability(AuthenticatedUser user, UUID siteId, UUID instructorId,
            List<WeeklySlot> slots) {
        return requireManagedInstructor(user, instructorId, siteId)
                .then(Mono.defer(() -> transaction.execute(user, () -> schedule
                        .replaceAvailability(user.organizationId(), siteId, instructorId, slots)
                        .then(Mono.defer(() -> audited(user, "INSTRUCTOR_AVAILABILITY_SET", "INSTRUCTOR",
                                instructorId, null, null, slots))))));
    }

    /** @param siteId nul : le site du contexte, ou toute l'organisation pour un rôle qui la couvre */
    private Mono<Void> requireManagedInstructor(AuthenticatedUser user, UUID instructorId, UUID siteId) {
        UUID site = siteId != null ? siteId : user.siteId();
        Mono<Void> allowed = site != null ? access.require(user, site, Permission.STAFF_MANAGE)
                : Mono.fromRunnable(() -> SiteAccess.requireOrganization(user, Permission.STAFF_MANAGE));
        return allowed.then(Mono.defer(() -> staff.activeMembers(user)))
                .flatMap(members -> members.stream().anyMatch(m -> m.userId().equals(instructorId)
                        && (site == null || m.worksAt(site))) ? Mono.empty()
                        : Mono.error(DomainException.notFound("Moniteur")));
    }

    private <T> Mono<T> audited(AuthenticatedUser user, String action, String type, UUID id, String reason,
            Object before, T after) {
        return audit.record(new AuditPort.Entry(user, "GERANT", user.organizationId(), action, type, id, reason,
                before, after)).thenReturn(after);
    }
}
