package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.OfferRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.OfferTerms;
import com.yowyob.DrissmanBackend.domain.model.Quote;
import io.r2dbc.spi.Readable;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class OfferRepositoryAdapter implements OfferRepositoryPort {

    private static final String SELECT = "SELECT f.*, f.terms::text AS terms_json ";
    private static final String LATEST = " AND f.version_number = (SELECT max(v.version_number) FROM offers v"
            + " WHERE v.offer_id = f.offer_id)";

    private final DatabaseClient db;
    private final Json json;

    public OfferRepositoryAdapter(DatabaseClient db, Json json) {
        this.db = db;
        this.json = json;
    }

    @Override
    public Mono<Offer> insert(Offer o) {
        return terms(db.sql("""
                INSERT INTO offers (version_id, offer_id, organization_id, site_id, version_number, status,
                    licence_category, terms, valid_until, capacity, created_at, version)
                VALUES (:id, :offer, :org, :site, :number, :status, :category, CAST(:terms AS jsonb), :until, :capacity,
                    :at, :version)""")
                .bind("offer", o.id()).bind("org", o.organizationId()).bind("site", o.siteId())
                .bind("number", o.versionNumber()).bind("at", o.createdAt()), o).fetch().rowsUpdated().thenReturn(o);
    }

    @Override
    public Mono<Offer> update(Offer o) {
        return bindNullable(terms(db.sql("""
                UPDATE offers SET status = :status, licence_category = :category, terms = CAST(:terms AS jsonb),
                    valid_until = :until, capacity = :capacity, published_at = :published, version = :version
                WHERE version_id = :id AND version = :version - 1"""), o), "published", o.publishedAt(), Instant.class)
                .fetch().rowsUpdated()
                .flatMap(rows -> rows == 1 ? Mono.just(o) : Mono.error(new DomainException(
                        DomainException.Kind.STALE_VERSION, "STALE_VERSION", "L'offre a changé entre-temps.")));
    }

    private GenericExecuteSpec terms(GenericExecuteSpec sql, Offer o) {
        return bindNullable(sql.bind("id", o.versionId()).bind("status", o.status().name())
                .bind("category", o.terms().licenceCategory().name()).bind("terms", json.write(o.terms()))
                .bind("until", o.terms().validUntil()).bind("version", o.version()), "capacity", o.terms().capacity(),
                Integer.class);
    }

    @Override
    public Mono<Offer> findVersion(UUID versionId) {
        return db.sql(SELECT + "FROM offers f WHERE version_id = :id").bind("id", versionId).map(this::map).one();
    }

    @Override
    public Mono<Offer> findLatest(UUID offerId) {
        return db.sql(SELECT + "FROM offers f WHERE offer_id = :id" + LATEST).bind("id", offerId).map(this::map).one();
    }

    @Override
    public Mono<Offer> findLatestForUpdate(UUID offerId) {
        return db.sql(SELECT + "FROM offers f WHERE offer_id = :id" + LATEST + " FOR UPDATE OF f").bind("id", offerId)
                .map(this::map).one();
    }

    @Override
    public Mono<Page<Offer>> versions(UUID offerId, int page, int size) {
        return page("FROM offers f WHERE offer_id = :id", "version_number DESC", s -> s.bind("id", offerId), page, size);
    }

    @Override
    public Mono<Page<Offer>> bySite(UUID siteId, Offer.Status status, LicenceCode category, Instant now, int page,
            int size) {
        return page("FROM offers f WHERE site_id = :site" + LATEST
                        + " AND (CAST(:category AS varchar) IS NULL OR licence_category = :category)"
                        + " AND (CAST(:status AS varchar) IS NULL OR :status = CASE WHEN status = 'PUBLISHED'"
                        + " AND valid_until <= :now THEN 'EXPIRED' ELSE status END)",
                "created_at DESC, version_id", s -> bindNullable(bindNullable(s.bind("site", siteId).bind("now", now),
                        "category", Sql.name(category), String.class), "status", Sql.name(status), String.class), page,
                size);
    }

    @Override
    public Mono<Page<Offer>> open(UUID siteId, List<UUID> offerIds, LicenceCode category, Instant now, int page,
            int size) {
        return page("FROM offers f JOIN sites s ON s.id = f.site_id AND s.status = 'ACTIVE'"
                        + " JOIN auto_schools o ON o.id = f.organization_id AND o.status = 'ACTIVE'"
                        + " WHERE f.status = 'PUBLISHED' AND f.valid_until > :now"
                        + " AND (f.terms ->> 'validFrom')::timestamptz <= :now"
                        + " AND (f.capacity IS NULL OR f.seats_taken < f.capacity)"
                        + " AND (CAST(:site AS uuid) IS NULL OR f.site_id = :site)"
                        + " AND (CAST(:ids AS uuid[]) IS NULL OR f.offer_id = ANY (:ids))"
                        + " AND (CAST(:category AS varchar) IS NULL OR f.licence_category = :category)",
                "(f.terms ->> 'trainingPrice')::bigint, f.version_id", s -> bindNullable(bindNullable(bindNullable(
                        s.bind("now", now), "site", siteId, UUID.class), "ids", offerIds == null ? null
                                : offerIds.toArray(UUID[]::new), UUID[].class), "category", Sql.name(category),
                        String.class), page, size);
    }

    private Mono<Page<Offer>> page(String from, String order, UnaryOperator<GenericExecuteSpec> bind, int page,
            int size) {
        return bind.apply(db.sql("SELECT count(*) " + from)).mapValue(Long.class).one()
                .flatMap(total -> bind.apply(db.sql(SELECT + from + " ORDER BY " + order
                        + " LIMIT :size OFFSET :skip")).bind("size", size).bind("skip", (long) page * size)
                        .map(this::map).all().collectList().map(items -> new Page<>(items, page, size, total)));
    }

    @Override
    public Mono<Boolean> takeSeat(UUID versionId) {
        return db.sql("UPDATE offers SET seats_taken = seats_taken + 1 WHERE version_id = :id"
                        + " AND (capacity IS NULL OR seats_taken < capacity)").bind("id", versionId).fetch()
                .rowsUpdated().map(rows -> rows == 1);
    }

    @Override
    public Mono<Void> releaseSeat(UUID versionId) {
        return db.sql("UPDATE offers SET seats_taken = seats_taken - 1 WHERE version_id = :id").bind("id", versionId)
                .fetch().rowsUpdated().then();
    }

    @Override
    public Mono<Quote> insert(Quote q) {
        return db.sql("INSERT INTO quotes (id, student_id, offer_version_id, created_at) VALUES (:id, :student, :offer, :at)")
                .bind("id", q.id()).bind("student", q.studentId()).bind("offer", q.offerVersionId())
                .bind("at", q.createdAt()).fetch().rowsUpdated().thenReturn(q);
    }

    @Override
    public Mono<Quote> findQuote(UUID id) {
        return db.sql("SELECT * FROM quotes WHERE id = :id").bind("id", id)
                .map(row -> new Quote(row.get("id", UUID.class), row.get("student_id", UUID.class),
                        row.get("offer_version_id", UUID.class), row.get("created_at", Instant.class))).one();
    }

    @Override
    public Mono<List<Requirement>> requirements(LicenceCode category, Instant now) {
        return bindNullable(db.sql("""
                SELECT DISTINCT ON (licence_category) * FROM document_requirements
                WHERE effective_from <= :now AND (CAST(:category AS varchar) IS NULL OR licence_category = :category)
                ORDER BY licence_category, version_number DESC""").bind("now", now), "category", Sql.name(category),
                String.class)
                .map(row -> new Requirement(LicenceCode.valueOf(row.get("licence_category", String.class)),
                        List.copyOf(Sql.enums(DocumentType.class, row.get("documents", String[].class))),
                        row.get("version_number", Integer.class), row.get("effective_from", Instant.class),
                        row.get("minimum_age", Integer.class)))
                .all().collectList();
    }

    private Offer map(Readable row) {
        return new Offer(row.get("offer_id", UUID.class), row.get("version_id", UUID.class),
                row.get("organization_id", UUID.class), row.get("site_id", UUID.class),
                row.get("version_number", Integer.class), Offer.Status.valueOf(row.get("status", String.class)),
                json.read(row.get("terms_json", String.class), OfferTerms.class), row.get("seats_taken", Integer.class),
                row.get("published_at", Instant.class), row.get("created_at", Instant.class),
                row.get("version", Integer.class));
    }
}
