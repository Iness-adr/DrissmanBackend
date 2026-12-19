package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.DocumentView;
import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.DocumentsView;
import com.yowyob.DrissmanBackend.adapter.in.web.EnrollmentViews.EnrollmentView;
import com.yowyob.DrissmanBackend.application.port.in.ReviewDocumentsUseCase;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentDocument;
import com.yowyob.DrissmanBackend.domain.model.SlotFinder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Pièces du dossier d'examen. */
@RestController
@RequestMapping("/api/v1")
public class DocumentController {

    private final ReviewDocumentsUseCase documents;
    private final Clock clock;

    public DocumentController(ReviewDocumentsUseCase documents, Clock clock) {
        this.documents = documents;
        this.clock = clock;
    }

    @PostMapping(path = "/enrollments/{enrollmentId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<DocumentView> upload(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId,
            @RequestPart("file") FilePart file, @RequestPart("documentType") String documentType) {
        DocumentType type = type(documentType);
        return WebRequests.read(file).flatMap(stored -> documents.upload(user, enrollmentId, type, stored))
                .map(this::view);
    }

    private static DocumentType type(String value) {
        try {
            return DocumentType.valueOf(value.trim());
        } catch (IllegalArgumentException unknown) {
            throw new DomainException(DomainException.Kind.INVALID, "INVALID_DOCUMENT_TYPE", "Type de pièce inconnu.");
        }
    }

    @GetMapping("/enrollments/{enrollmentId}/documents")
    public Mono<DocumentsView> documents(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId) {
        return documents.documents(user, enrollmentId).map(file -> new DocumentsView(file.documents().stream()
                .map(this::view).toList(), file.missing(), file.expired()));
    }

    /** Toujours en pièce jointe : un fichier déposé ne doit pas s'exécuter dans le navigateur. */
    @GetMapping("/enrollment-documents/{documentId}/content")
    public Mono<ResponseEntity<byte[]>> content(@CurrentUser AuthenticatedUser user, @PathVariable UUID documentId) {
        return documents.content(user, documentId).map(file -> ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .headers(h -> h.setContentDisposition(ContentDisposition.attachment()
                        .filename(file.name(), StandardCharsets.UTF_8).build()))
                .body(file.content()));
    }

    @PostMapping("/enrollment-documents/{documentId}/decisions")
    public Mono<DocumentView> decide(@CurrentUser AuthenticatedUser user, @PathVariable UUID documentId,
            @Valid @RequestBody DocumentDecision body) {
        return documents.decide(user, documentId, body.decision() == Decision.VALIDATE, reason(body.reason()),
                body.expiresAt()).map(this::view);
    }

    @PostMapping("/enrollments/{enrollmentId}/file-decisions")
    public Mono<EnrollmentView> decideFile(@CurrentUser AuthenticatedUser user, @PathVariable UUID enrollmentId,
            @Valid @RequestBody FileDecision body) {
        return documents.decideFile(user, enrollmentId, body.decision() == FileResult.COMPLETE, reason(body.reason()))
                .map(EnrollmentView::of);
    }

    private static String reason(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private DocumentView view(EnrollmentDocument document) {
        return DocumentView.of(document, LocalDate.ofInstant(clock.instant(), SlotFinder.ZONE));
    }

    enum Decision { VALIDATE, REJECT }

    enum FileResult { COMPLETE, INCOMPLETE }

    record DocumentDecision(@NotNull Decision decision, @Size(max = 1000) String reason, LocalDate expiresAt) {
    }

    record FileDecision(@NotNull FileResult decision, @Size(max = 1000) String reason) {
    }
}
