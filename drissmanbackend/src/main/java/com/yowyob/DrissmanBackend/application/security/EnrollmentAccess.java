package com.yowyob.DrissmanBackend.application.security;

import com.yowyob.DrissmanBackend.application.port.out.EnrollmentPort;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import java.util.UUID;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Qui peut lire ou gérer une inscription. Hors périmètre, elle est « introuvable ». */
@Component
public class EnrollmentAccess {

    private final SiteAccess sites;
    private final TransactionPort transaction;
    private final EnrollmentPort enrollments;
    private final LessonRepositoryPort lessons;

    public EnrollmentAccess(SiteAccess sites, TransactionPort transaction, EnrollmentPort enrollments,
            LessonRepositoryPort lessons) {
        this.sites = sites;
        this.transaction = transaction;
        this.enrollments = enrollments;
        this.lessons = lessons;
    }

    /** L'élève lui-même. */
    public Mono<Enrollment> own(AuthenticatedUser user, UUID id) {
        return load(user, id).filter(e -> e.student().id().equals(user.userId())).switchIfEmpty(notFound());
    }

    /** L'élève, ou le personnel de son site qui a cette permission. */
    public Mono<Enrollment> readable(AuthenticatedUser user, UUID id, Permission permission) {
        return load(user, id).filterWhen(e -> e.student().id().equals(user.userId()) ? Mono.just(true)
                : sites.check(user, e.siteId(), permission)).switchIfEmpty(notFound());
    }

    /** Suivi pédagogique : aussi le moniteur affecté à l'élève, ou qui lui a donné une séance. */
    public Mono<Enrollment> trainingReadable(AuthenticatedUser user, UUID id) {
        return load(user, id).filterWhen(e -> {
            if (e.student().id().equals(user.userId())) return Mono.just(true);
            return sites.check(user, e.siteId(), Permission.LESSON_READ).flatMap(ok -> ok ? Mono.just(true)
                    : teaches(user, e));
        }).switchIfEmpty(notFound());
    }

    private Mono<Boolean> teaches(AuthenticatedUser user, Enrollment e) {
        if (!e.organizationId().equals(user.organizationId()) || !user.has(Permission.LESSON_EXECUTE)) {
            return Mono.just(false);
        }
        if (e.instructor() != null && e.instructor().id().equals(user.userId())) return Mono.just(true);
        return transaction.execute(user, () -> lessons.teaches(user.userId(), e.id()));
    }

    /** Le personnel qui a cette permission : l'inscription est introuvable ailleurs, interdite sans le droit. */
    public Mono<Enrollment> managed(AuthenticatedUser user, UUID id, Permission permission) {
        return load(user, id).flatMap(e -> sites.require(user, e.siteId(), permission).thenReturn(e))
                .switchIfEmpty(notFound());
    }

    private Mono<Enrollment> load(AuthenticatedUser user, UUID id) {
        return transaction.execute(user, () -> enrollments.find(id));
    }

    private static Mono<Enrollment> notFound() {
        return Mono.error(() -> DomainException.notFound("Inscription"));
    }
}
