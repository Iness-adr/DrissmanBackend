package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;

import com.yowyob.DrissmanBackend.application.port.out.EnrollmentDocumentRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.EnrollmentDocument;
import io.r2dbc.spi.Readable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class EnrollmentDocumentRepositoryAdapter implements EnrollmentDocumentRepositoryPort {

    private final DatabaseClient db;

    public EnrollmentDocumentRepositoryAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<EnrollmentDocument> insert(EnrollmentDocument d) {
        return db.sql("""
                INSERT INTO enrollment_documents (id, organization_id, site_id, enrollment_id, student_id,
                    document_type, version_number, file_id, file_name, sha256, status, uploaded_at)
                VALUES (:id, :org, :site, :enrollment, :student, :type, :number, :file, :name, :sha256, :status, :at)""")
                .bind("id", d.id()).bind("org", d.organizationId()).bind("site", d.siteId())
                .bind("enrollment", d.enrollmentId()).bind("student", d.studentId())
                .bind("type", d.documentType().name()).bind("number", d.versionNumber()).bind("file", d.fileId())
                .bind("name", d.fileName()).bind("sha256", d.sha256()).bind("status", d.status().name())
                .bind("at", d.uploadedAt())
                .fetch().rowsUpdated().thenReturn(d);
    }

    @Override
    public Mono<EnrollmentDocument> update(EnrollmentDocument d) {
        return bindNullable(bindNullable(db.sql("UPDATE enrollment_documents SET status = :status,"
                        + " rejection_reason = :reason, expires_at = :expires WHERE id = :id").bind("id", d.id())
                .bind("status", d.status().name()), "reason", d.rejectionReason(), String.class), "expires",
                d.expiresAt(), LocalDate.class).fetch().rowsUpdated().thenReturn(d);
    }

    @Override
    public Mono<EnrollmentDocument> find(UUID id) {
        return db.sql("SELECT * FROM enrollment_documents WHERE id = :id").bind("id", id)
                .map(EnrollmentDocumentRepositoryAdapter::map).one();
    }

    @Override
    public Mono<List<EnrollmentDocument>> byEnrollment(UUID enrollmentId) {
        return db.sql("SELECT * FROM enrollment_documents WHERE enrollment_id = :id"
                        + " ORDER BY document_type, version_number DESC").bind("id", enrollmentId)
                .map(EnrollmentDocumentRepositoryAdapter::map).all().collectList();
    }

    private static EnrollmentDocument map(Readable row) {
        return new EnrollmentDocument(row.get("id", UUID.class), row.get("organization_id", UUID.class),
                row.get("site_id", UUID.class), row.get("enrollment_id", UUID.class),
                row.get("student_id", UUID.class), DocumentType.valueOf(row.get("document_type", String.class)),
                row.get("version_number", Integer.class), row.get("file_id", UUID.class),
                row.get("file_name", String.class), row.get("sha256", String.class),
                EnrollmentDocument.Status.valueOf(row.get("status", String.class)),
                row.get("rejection_reason", String.class), row.get("expires_at", LocalDate.class),
                row.get("uploaded_at", Instant.class));
    }
}
