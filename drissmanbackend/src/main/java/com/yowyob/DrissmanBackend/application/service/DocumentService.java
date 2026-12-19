package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.port.in.ReviewDocumentsUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.EnrollmentDocumentRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.EnrollmentPort;
import com.yowyob.DrissmanBackend.application.port.out.FileStoragePort;
import com.yowyob.DrissmanBackend.application.port.out.FileStoragePort.StoredFile;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.EnrollmentAccess;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Enrollment;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentDocument;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentDocument.Status;
import com.yowyob.DrissmanBackend.domain.model.FileStatus;
import com.yowyob.DrissmanBackend.domain.model.SlotFinder;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/** Pièces demandées pour présenter l'élève à l'examen national. Elles ne bloquent jamais sa formation. */
@Service
public class DocumentService implements ReviewDocumentsUseCase {

    private final EnrollmentAccess access;
    private final TransactionPort transaction;
    private final EnrollmentPort enrollments;
    private final EnrollmentDocumentRepositoryPort documents;
    private final OfferRepositoryPort offers;
    private final FileStoragePort files;
    private final AuditPort audit;
    private final Clock clock;

    public DocumentService(EnrollmentAccess access, TransactionPort transaction, EnrollmentPort enrollments,
            EnrollmentDocumentRepositoryPort documents, OfferRepositoryPort offers, FileStoragePort files,
            AuditPort audit, Clock clock) {
        this.access = access;
        this.transaction = transaction;
        this.enrollments = enrollments;
        this.documents = documents;
        this.offers = offers;
        this.files = files;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public Mono<EnrollmentDocument> upload(AuthenticatedUser user, UUID enrollmentId, DocumentType type,
            StoredFile file) {
        if (!supported(file.content())) {
            return Mono.error(DomainException.rule("UNSUPPORTED_FILE_TYPE", "Formats acceptés : PDF, JPEG ou PNG."));
        }
        return access.own(user, enrollmentId)
                .doOnNext(Enrollment::requireOpen)
                .flatMap(e -> files.store(user, file, type.name()))
                .flatMap(fileId -> transaction.execute(user, () -> enrollments.findForUpdate(enrollmentId)
                        .flatMap(e -> documents.byEnrollment(enrollmentId).flatMap(all -> {
                            int version = all.stream().filter(d -> d.documentType() == type)
                                    .mapToInt(EnrollmentDocument::versionNumber).max().orElse(0) + 1;
                            return documents.insert(new EnrollmentDocument(UUID.randomUUID(), e.organizationId(),
                                            e.siteId(), e.id(), e.student().id(), type, version, fileId, file.name(),
                                            Status.PENDING, null, null, clock.instant()))
                                    // Une nouvelle pièce doit être examinée, même si le dossier était complet.
                                    .flatMap(d -> enrollments.update(e.withFile(FileStatus.UNDER_REVIEW, null))
                                            .thenReturn(d));
                        }))
                        .flatMap(d -> audited(user, "ELEVE", "DOCUMENT_UPLOADED", null, null, d))));
    }

    /** Signature réelle du fichier : l'extension et le type annoncés par le navigateur ne prouvent rien. */
    private static boolean supported(byte[] content) {
        return startsWith(content, '%', 'P', 'D', 'F') || startsWith(content, 0xFF, 0xD8, 0xFF)
                || startsWith(content, 0x89, 'P', 'N', 'G');
    }

    private static boolean startsWith(byte[] content, int... signature) {
        if (content.length < signature.length) return false;
        for (int i = 0; i < signature.length; i++) {
            if ((content[i] & 0xFF) != signature[i]) return false;
        }
        return true;
    }

    @Override
    public Mono<EnrollmentFile> documents(AuthenticatedUser user, UUID enrollmentId) {
        return access.readable(user, enrollmentId, Permission.ENROLLMENT_READ)
                .flatMap(e -> transaction.execute(user.within(e.organizationId()), () -> file(e)));
    }

    private Mono<EnrollmentFile> file(Enrollment e) {
        return Mono.zip(documents.byEnrollment(e.id()), offers.findVersion(e.offerVersionId()),
                offers.requirements(e.licenceCategory(), clock.instant())).map(data -> {
                    Map<DocumentType, Status> current = new EnumMap<>(DocumentType.class);
                    // Versions récentes d'abord : la première rencontrée est celle qui compte.
                    data.getT1().forEach(d -> current.putIfAbsent(d.documentType(), d.statusOn(today())));
                    List<DocumentType> required = CatalogueService.required(data.getT2().terms(), data.getT3());
                    return new EnrollmentFile(data.getT1(),
                            required.stream().filter(t -> !current.containsKey(t)
                                    || current.get(t) == Status.REFUSED).toList(),
                            required.stream().filter(t -> current.get(t) == Status.EXPIRED).toList());
                });
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), SlotFinder.ZONE);
    }

    @Override
    public Mono<StoredFile> content(AuthenticatedUser user, UUID documentId) {
        return find(user, documentId).flatMap(d -> access.readable(user, d.enrollmentId(), Permission.ENROLLMENT_READ)
                .onErrorMap(DomainException.class, e -> DomainException.notFound("Pièce"))
                .flatMap(e -> files.load(user, d.fileId())));
    }

    @Override
    public Mono<EnrollmentDocument> decide(AuthenticatedUser user, UUID documentId, boolean valid, String reason,
            LocalDate expiresAt) {
        if (!valid && reason == null) return Mono.error(reasonRequired());
        if (valid && expiresAt != null && expiresAt.isBefore(today())) {
            return Mono.error(DomainException.rule("DOCUMENT_EXPIRED", "Cette pièce est déjà expirée."));
        }
        return find(user, documentId)
                .flatMap(d -> access.managed(user, d.enrollmentId(), Permission.DOCUMENT_REVIEW))
                // Le verrou sur l'inscription empêche un nouveau dépôt pendant l'examen.
                .flatMap(e -> transaction.execute(user, () -> enrollments.findForUpdate(e.id())
                        .then(Mono.defer(() -> documents.byEnrollment(e.id())))
                        .flatMap(all -> {
                            EnrollmentDocument before = all.stream().filter(d -> d.id().equals(documentId)).findFirst()
                                    .orElseThrow();
                            if (all.stream().anyMatch(d -> d.documentType() == before.documentType()
                                    && d.versionNumber() > before.versionNumber())) {
                                return Mono.error(DomainException.conflict("DOCUMENT_REPLACED",
                                        "L'élève a déposé une version plus récente."));
                            }
                            return documents.update(before.decide(valid, reason, expiresAt))
                                    .flatMap(after -> audited(user, "SECRETAIRE", "DOCUMENT_DECIDED", reason, before,
                                            after));
                        })));
    }

    @Override
    public Mono<Enrollment> decideFile(AuthenticatedUser user, UUID enrollmentId, boolean complete, String reason) {
        if (!complete && reason == null) return Mono.error(reasonRequired());
        return access.managed(user, enrollmentId, Permission.DOCUMENT_REVIEW)
                .flatMap(found -> transaction.execute(user, () -> enrollments.findForUpdate(enrollmentId)
                        .flatMap(before -> file(before).flatMap(file -> {
                            before.requireOpen();
                            if (complete && !allValid(file)) {
                                return Mono.error(DomainException.rule("DOCUMENTS_NOT_ALL_VALID",
                                        "Toutes les pièces exigées doivent être validées et non expirées."));
                            }
                            return enrollments.update(before.withFile(complete ? FileStatus.COMPLETE
                                    : FileStatus.INCOMPLETE, reason));
                        }).flatMap(after -> audit.record(new AuditPort.Entry(user, "SECRETAIRE",
                                after.organizationId(), "ENROLLMENT_FILE_DECIDED", "ENROLLMENT", enrollmentId, reason,
                                before, after)).thenReturn(after)))));
    }

    /** Aucune pièce manquante ni expirée, et plus rien en attente d'examen. */
    private static boolean allValid(EnrollmentFile file) {
        Map<DocumentType, EnrollmentDocument> latest = new EnumMap<>(DocumentType.class);
        file.documents().forEach(d -> latest.putIfAbsent(d.documentType(), d));
        return file.missing().isEmpty() && file.expired().isEmpty()
                && latest.values().stream().allMatch(d -> d.status() == Status.VALID);
    }

    private static DomainException reasonRequired() {
        return DomainException.rule("REASON_REQUIRED", "Le motif est obligatoire.");
    }

    private Mono<EnrollmentDocument> find(AuthenticatedUser user, UUID id) {
        return transaction.execute(user, () -> documents.find(id))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Pièce")));
    }

    private Mono<EnrollmentDocument> audited(AuthenticatedUser user, String role, String action, String reason,
            EnrollmentDocument before, EnrollmentDocument after) {
        return audit.record(new AuditPort.Entry(user, role, after.organizationId(), action, "ENROLLMENT_DOCUMENT",
                after.id(), reason, before, after)).thenReturn(after);
    }
}
