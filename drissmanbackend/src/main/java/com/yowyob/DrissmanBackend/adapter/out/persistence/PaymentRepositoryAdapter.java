package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.PaymentRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.Payment;
import io.r2dbc.spi.Readable;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class PaymentRepositoryAdapter implements PaymentRepositoryPort {

    private final DatabaseClient db;

    public PaymentRepositoryAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Payment> insert(Payment p) {
        return bindNullable(db.sql("""
                INSERT INTO payments (id, organization_id, site_id, enrollment_id, installment_id, student_id, amount,
                    method, payer_phone, status, created_at)
                VALUES (:id, :org, :site, :enrollment, :installment, :student, :amount, :method, :phone, :status, :at)""")
                .bind("id", p.id()).bind("org", p.organizationId()).bind("site", p.siteId())
                .bind("enrollment", p.enrollmentId()).bind("installment", p.installmentId())
                .bind("student", p.studentId()).bind("amount", p.amount()).bind("method", p.method().name())
                .bind("status", p.status().name()).bind("at", p.createdAt()), "phone", p.payerPhone(), String.class)
                .fetch().rowsUpdated()
                .onErrorMap(DataIntegrityViolationException.class, e -> Sql.violatedConstraint(e)
                        .filter("uq_payments_pending"::equals).<Throwable>map(c -> DomainException.conflict(
                                "PAYMENT_IN_PROGRESS", "Un paiement est déjà en cours pour cette inscription."))
                        .orElse(e))
                .then(Mono.defer(() -> db.sql("INSERT INTO payment_tracking (payment_id, organization_id, checked_at)"
                                + " VALUES (:id, :org, :at)").bind("id", p.id()).bind("org", p.organizationId())
                        .bind("at", p.createdAt()).fetch().rowsUpdated()))
                .thenReturn(p);
    }

    @Override
    public Mono<Payment> update(Payment p) {
        GenericExecuteSpec spec = db.sql("""
                UPDATE payments SET status = :status, order_id = :order, provider_reference = :reference,
                    redirect_url = :redirect, failure_reason = :failure, reconciled_at = :reconciled WHERE id = :id""")
                .bind("id", p.id()).bind("status", p.status().name());
        spec = bindNullable(spec, "order", p.orderId(), String.class);
        spec = bindNullable(spec, "reference", p.providerReference(), String.class);
        spec = bindNullable(spec, "redirect", p.redirectUrl(), String.class);
        spec = bindNullable(spec, "failure", p.failureReason(), String.class);
        spec = bindNullable(spec, "reconciled", p.reconciledAt(), Instant.class);
        return spec.fetch().rowsUpdated()
                .then(Mono.defer(() -> bindNullable(db.sql("UPDATE payment_tracking SET order_id = :order,"
                                + " settled = :settled, late_until = NULL WHERE payment_id = :id").bind("id", p.id())
                        .bind("settled", !p.pending()), "order", p.orderId(), String.class).fetch().rowsUpdated()))
                .then(Mono.defer(() -> p.status() != Payment.Status.SUCCEEDED ? Mono.empty()
                        : db.sql("UPDATE installments SET paid_at = :at WHERE id = :id").bind("at", p.reconciledAt())
                                .bind("id", p.installmentId()).fetch().rowsUpdated()))
                .thenReturn(p);
    }

    @Override
    public Mono<Payment> find(UUID id) {
        return db.sql("SELECT * FROM payments WHERE id = :id").bind("id", id).map(PaymentRepositoryAdapter::map).one();
    }

    @Override
    public Mono<Payment> findForUpdate(UUID id) {
        return db.sql("SELECT * FROM payments WHERE id = :id FOR UPDATE").bind("id", id)
                .map(PaymentRepositoryAdapter::map).one();
    }

    @Override
    public Mono<Page<Payment>> byEnrollment(UUID enrollmentId, int page, int size) {
        return db.sql("SELECT count(*) FROM payments WHERE enrollment_id = :id").bind("id", enrollmentId)
                .mapValue(Long.class).one()
                .flatMap(total -> db.sql("SELECT * FROM payments WHERE enrollment_id = :id"
                                + " ORDER BY created_at DESC, id LIMIT :size OFFSET :skip").bind("id", enrollmentId)
                        .bind("size", size).bind("skip", (long) page * size).map(PaymentRepositoryAdapter::map).all()
                        .collectList().map(items -> new Page<>(items, page, size, total)));
    }

    @Override
    public Mono<Page<Payment>> bySite(UUID siteId, Payment.Status status, Instant from, Instant to, int page,
            int size) {
        String where = " FROM payments WHERE site_id = :site AND (CAST(:status AS varchar) IS NULL OR status = :status)"
                + " AND (CAST(:from AS timestamptz) IS NULL OR created_at >= :from)"
                + " AND (CAST(:to AS timestamptz) IS NULL OR created_at < :to)";
        return filtered("SELECT count(*)" + where, siteId, status, from, to).mapValue(Long.class).one()
                .flatMap(total -> filtered("SELECT *" + where + " ORDER BY created_at DESC, id LIMIT :size OFFSET :skip",
                        siteId, status, from, to).bind("size", size).bind("skip", (long) page * size)
                        .map(PaymentRepositoryAdapter::map).all().collectList()
                        .map(items -> new Page<>(items, page, size, total)));
    }

    private GenericExecuteSpec filtered(String sql, UUID siteId, Payment.Status status, Instant from, Instant to) {
        GenericExecuteSpec spec = db.sql(sql).bind("site", siteId);
        spec = bindNullable(spec, "status", status == null ? null : status.name(), String.class);
        spec = bindNullable(spec, "from", from, Instant.class);
        return bindNullable(spec, "to", to, Instant.class);
    }

    @Override
    public Mono<Boolean> hasPending(UUID enrollmentId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM payments WHERE enrollment_id = :id AND status = 'PENDING')")
                .bind("id", enrollmentId).mapValue(Boolean.class).one();
    }

    @Override
    public Mono<Tracked> trackedByOrder(String orderId) {
        return db.sql("SELECT * FROM payment_tracking WHERE order_id = :order").bind("order", orderId)
                .map(PaymentRepositoryAdapter::tracked).one();
    }

    @Override
    public Mono<Void> watchLate(UUID paymentId, Instant until) {
        return db.sql("UPDATE payment_tracking SET late_until = :until WHERE payment_id = :id").bind("until", until)
                .bind("id", paymentId).fetch().rowsUpdated().then();
    }

    /** SKIP LOCKED : deux instances de l'application ne vérifient pas le même paiement en même temps. */
    @Override
    public Mono<List<Tracked>> nextToCheck(Instant notCheckedSince, Instant lateNotCheckedSince, Instant now,
            int limit) {
        return db.sql("""
                UPDATE payment_tracking SET checked_at = :now WHERE payment_id IN (
                    SELECT payment_id FROM payment_tracking WHERE (NOT settled AND checked_at <= :since)
                        OR (late_until > :now AND checked_at <= :late)
                    ORDER BY checked_at LIMIT :limit FOR UPDATE SKIP LOCKED)
                RETURNING payment_id, organization_id""").bind("now", now).bind("since", notCheckedSince)
                .bind("late", lateNotCheckedSince).bind("limit", limit).map(PaymentRepositoryAdapter::tracked).all().collectList();
    }

    private static Tracked tracked(Readable row) {
        return new Tracked(row.get("payment_id", UUID.class), row.get("organization_id", UUID.class));
    }

    private static Payment map(Readable row) {
        return new Payment(row.get("id", UUID.class), row.get("organization_id", UUID.class),
                row.get("site_id", UUID.class), row.get("enrollment_id", UUID.class),
                row.get("installment_id", UUID.class), row.get("student_id", UUID.class),
                row.get("amount", Long.class), Payment.Method.valueOf(row.get("method", String.class)),
                row.get("payer_phone", String.class), Payment.Status.valueOf(row.get("status", String.class)),
                row.get("order_id", String.class), row.get("provider_reference", String.class),
                row.get("redirect_url", String.class), row.get("failure_reason", String.class),
                row.get("created_at", Instant.class), row.get("reconciled_at", Instant.class));
    }
}
