package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.port.out.ScheduleRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.StaffDirectoryPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Conditions pour confier un élève ou une séance à un moniteur (EF-GER-002). */
@Component
class InstructorRules {

    private final StaffDirectoryPort staff;
    private final ScheduleRepositoryPort schedule;

    InstructorRules(StaffDirectoryPort staff, ScheduleRepositoryPort schedule) {
        this.staff = staff;
        this.schedule = schedule;
    }

    /** Appel Kernel : à faire avant d'ouvrir une transaction. */
    Mono<PersonRef> at(AuthenticatedUser user, UUID siteId, UUID instructorId) {
        return staff.activeMembers(user).flatMap(members -> Mono.justOrEmpty(members.stream()
                        .filter(m -> m.userId().equals(instructorId) && m.worksAt(siteId)).findFirst()))
                .map(m -> new PersonRef(m.userId(), m.displayName()))
                .switchIfEmpty(Mono.error(() -> DomainException.rule("INSTRUCTOR_NOT_AT_SITE",
                        "Ce moniteur n'est pas affecté à ce site.")));
    }

    Mono<Void> requireQualified(Enrollment enrollment, UUID instructorId) {
        return schedule.instructorLicences(enrollment.organizationId()).flatMap(all ->
                all.getOrDefault(instructorId, Set.of()).contains(enrollment.licenceCategory()) ? Mono.empty()
                        : Mono.error(DomainException.rule("INSTRUCTOR_NOT_QUALIFIED",
                                "Ce moniteur n'est pas habilité pour le permis " + enrollment.licenceCategory()
                                        + ".")));
    }
}
