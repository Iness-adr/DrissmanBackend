package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.EvaluateLessonsUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.EvaluationRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.EnrollmentAccess;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Evaluation;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class EvaluationService implements EvaluateLessonsUseCase {

    private final EnrollmentAccess access;
    private final TransactionPort transaction;
    private final IdempotencyGuard idempotency;
    private final LessonRepositoryPort lessons;
    private final EvaluationRepositoryPort evaluations;
    private final AuditPort audit;
    private final Clock clock;

    public EvaluationService(EnrollmentAccess access, TransactionPort transaction, IdempotencyGuard idempotency,
            LessonRepositoryPort lessons, EvaluationRepositoryPort evaluations, AuditPort audit, Clock clock) {
        this.access = access;
        this.transaction = transaction;
        this.idempotency = idempotency;
        this.lessons = lessons;
        this.evaluations = evaluations;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public Mono<Evaluation> evaluate(AuthenticatedUser user, UUID key, UUID lessonId, Evaluation.Marks marks,
            String observations) {
        return transaction.execute(user, () -> idempotency.once(user.userId(), key,
                List.of("evaluation", lessonId, marks, String.valueOf(observations)), evaluations::find,
                Evaluation::id, () -> lessons.find(lessonId)
                        .filter(l -> isInstructor(user, l.instructor().id(), l.organizationId()))
                        .switchIfEmpty(Mono.error(() -> DomainException.notFound("Séance")))
                        .flatMap(l -> evaluations.insert(Evaluation.of(l, marks, observations, clock.instant())))
                        .flatMap(e -> audited(user, "EVALUATION_CREATED", null, null, e))));
    }

    @Override
    public Mono<Evaluation> correct(AuthenticatedUser user, UUID evaluationId, Evaluation.Marks marks,
            String observations, String reason) {
        return transaction.execute(user, () -> evaluations.find(evaluationId)
                .filter(e -> isInstructor(user, e.instructorId(), e.organizationId()))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Évaluation")))
                .flatMap(before -> evaluations.insert(before.correct(marks, observations, clock.instant()))
                        .flatMap(after -> audited(user, "EVALUATION_CORRECTED", reason, before, after))));
    }

    private static boolean isInstructor(AuthenticatedUser user, UUID instructorId, UUID organizationId) {
        return user.userId().equals(instructorId) && organizationId.equals(user.organizationId())
                && user.has(Permission.LESSON_EXECUTE);
    }

    @Override
    public Mono<Page<Evaluation>> evaluations(AuthenticatedUser user, UUID enrollmentId, int page, int size) {
        return access.trainingReadable(user, enrollmentId).flatMap(e -> transaction.execute(user,
                () -> evaluations.byEnrollment(enrollmentId, page, size)));
    }

    private Mono<Evaluation> audited(AuthenticatedUser user, String action, String reason, Evaluation before,
            Evaluation after) {
        return audit.record(new AuditPort.Entry(user, "MONITEUR", after.organizationId(), action, "EVALUATION",
                after.id(), reason, before, after)).thenReturn(after);
    }
}
