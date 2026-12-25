package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.Address;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.OpeningHours;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.SchoolStatus;
import com.yowyob.DrissmanBackend.domain.model.Site;
import io.r2dbc.spi.Readable;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class SchoolRepositoryAdapter implements SchoolRepositoryPort {

    private static final String SCHOOL = "SELECT *, address::text AS address_json FROM auto_schools";
    private static final String SITE = "SELECT s.*, s.address::text AS address_json, s.opening_hours::text AS hours_json";
    /** Comparaison d'une ville saisie à la main : sans casse ni accents. */
    private static final String PLAIN = "translate(lower(%s), 'àâäçéèêëîïôöùûü', 'aaaceeeeiioouuu')";
    /** Distance à vol d'oiseau en mètres (haversine) ; nulle sans position demandée ou connue. */
    private static final String DISTANCE = """
            (2 * 6371000 * asin(least(1, sqrt(power(sin(radians(s.latitude - :lat) / 2), 2)
                + cos(radians(:lat)) * cos(radians(s.latitude)) * power(sin(radians(s.longitude - :lng) / 2), 2)))))
            """;

    /** Prix total d'une offre, comme {@code OfferTerms.totalPrice()} : formation, plus l'examen s'il est inclus. */
    private static final String TOTAL_PRICE = "((f.terms ->> 'trainingPrice')::bigint + CASE WHEN"
            + " (f.terms ->> 'examFeeIncluded')::boolean THEN (f.terms ->> 'examFee')::bigint ELSE 0 END)";

    private final DatabaseClient db;
    private final Json json;

    public SchoolRepositoryAdapter(DatabaseClient db, Json json) {
        this.db = db;
        this.json = json;
    }

    @Override
    public Mono<List<UUID>> ownedBy(UUID userId) {
        return db.sql("SELECT id FROM auto_schools WHERE owner_id = :user ORDER BY created_at").bind("user", userId)
                .mapValue(UUID.class).all().collectList();
    }

    @Override
    public Mono<School> insert(School s) {
        return bindNullable(db.sql("""
                INSERT INTO auto_schools (id, owner_id, legal_name, trade_name, approval_number, address, phone, email,
                    status, created_at)
                VALUES (:id, :owner, :legalName, :tradeName, :approval, CAST(:address AS jsonb), :phone, :email, :status,
                    :at)""")
                .bind("id", s.id()).bind("owner", s.ownerId()).bind("legalName", s.legalName())
                .bind("approval", s.approvalNumber()).bind("address", json.write(s.address())).bind("phone", s.phone())
                .bind("email", s.email()).bind("status", s.status().name()).bind("at", s.createdAt()), "tradeName",
                s.tradeName(), String.class).fetch().rowsUpdated().thenReturn(s);
    }

    @Override
    public Mono<School> updateStatus(School s) {
        return db.sql("UPDATE auto_schools SET status = :status WHERE id = :id").bind("status", s.status().name())
                .bind("id", s.id()).fetch().rowsUpdated().thenReturn(s);
    }

    @Override
    public Mono<School> find(UUID id) {
        return db.sql(SCHOOL + " WHERE id = :id").bind("id", id).map(this::school).one();
    }

    @Override
    public Mono<School> findForUpdate(UUID id) {
        return db.sql(SCHOOL + " WHERE id = :id FOR UPDATE").bind("id", id).map(this::school).one();
    }

    @Override
    public Mono<Page<School>> search(SchoolStatus status, int page, int size) {
        String where = " WHERE (CAST(:status AS varchar) IS NULL OR status = :status)";
        return bindNullable(db.sql("SELECT count(*) FROM auto_schools" + where), "status", Sql.name(status),
                String.class).mapValue(Long.class).one()
                .flatMap(total -> bindNullable(db.sql(SCHOOL + where
                        + " ORDER BY created_at, id LIMIT :size OFFSET :skip"), "status", Sql.name(status), String.class)
                        .bind("size", size).bind("skip", (long) page * size).map(this::school).all().collectList()
                        .map(items -> new Page<>(items, page, size, total)));
    }

    @Override
    public Mono<Site> insert(Site s) {
        return write(db.sql("""
                INSERT INTO sites (id, organization_id, kernel_code, name, address, city, district, latitude, longitude,
                    phone, email, opening_hours, licence_categories, status, version)
                VALUES (:id, :org, :code, :name, CAST(:address AS jsonb), :city, :district, :lat, :lng, :phone, :email,
                    CAST(:hours AS jsonb), :categories, :status, :version)""")
                .bind("org", s.organizationId()).bind("code", s.kernelCode()), s).thenReturn(s);
    }

    @Override
    public Mono<Site> update(Site s) {
        return write(db.sql("""
                UPDATE sites SET name = :name, address = CAST(:address AS jsonb), city = :city, district = :district,
                    latitude = :lat, longitude = :lng, phone = :phone, email = :email,
                    opening_hours = CAST(:hours AS jsonb), licence_categories = :categories, status = :status,
                    version = :version
                WHERE id = :id AND version = :version - 1"""), s)
                .flatMap(rows -> rows == 1 ? Mono.just(s) : Mono.error(new DomainException(
                        DomainException.Kind.STALE_VERSION, "STALE_VERSION", "Le site a changé entre-temps.")));
    }

    private Mono<Long> write(GenericExecuteSpec sql, Site s) {
        Address.GeoPoint point = s.address().location();
        GenericExecuteSpec spec = sql.bind("id", s.id()).bind("name", s.name())
                .bind("address", json.write(s.address())).bind("city", s.address().city()).bind("phone", s.phone())
                .bind("hours", json.write(s.openingHours())).bind("status", s.active() ? "ACTIVE" : "INACTIVE")
                .bind("categories", Sql.names(s.licenceCategories())).bind("version", s.version());
        spec = bindNullable(spec, "district", s.address().district(), String.class);
        spec = bindNullable(spec, "lat", point == null ? null : point.latitude(), Double.class);
        spec = bindNullable(spec, "lng", point == null ? null : point.longitude(), Double.class);
        return bindNullable(spec, "email", s.email(), String.class).fetch().rowsUpdated();
    }

    @Override
    public Mono<Site> findSite(UUID id) {
        return db.sql(SITE + " FROM sites s WHERE id = :id").bind("id", id).map(this::site).one();
    }

    @Override
    public Mono<Page<Site>> sites(UUID organizationId, int page, int size) {
        return db.sql("SELECT count(*) FROM sites WHERE organization_id = :org").bind("org", organizationId)
                .mapValue(Long.class).one()
                .flatMap(total -> db.sql(SITE + " FROM sites s WHERE organization_id = :org"
                                + " ORDER BY name, id LIMIT :size OFFSET :skip").bind("org", organizationId)
                        .bind("size", size).bind("skip", (long) page * size).map(this::site).all().collectList()
                        .map(items -> new Page<>(items, page, size, total)));
    }

    @Override
    public Mono<Page<PublicSite>> publicSites(SiteSearch c, Instant now, int page, int size) {
        boolean located = c.latitude() != null;
        boolean priced = c.minPrice() != null || c.maxPrice() != null;
        // Offre ouverte la moins chère du site, mêmes conditions que la vitrine des offres (DOM-03).
        String lowest = " LEFT JOIN LATERAL (SELECT min(" + TOTAL_PRICE + ") AS lowest_price FROM offers f"
                + " WHERE f.site_id = s.id AND f.status = 'PUBLISHED' AND f.valid_until > :now"
                + " AND (f.terms ->> 'validFrom')::timestamptz <= :now"
                + " AND (f.capacity IS NULL OR f.seats_taken < f.capacity)"
                + " AND (CAST(:category AS varchar) IS NULL OR f.licence_category = :category)"
                + " AND (CAST(:minPrice AS bigint) IS NULL OR " + TOTAL_PRICE + " >= :minPrice)"
                + " AND (CAST(:maxPrice AS bigint) IS NULL OR " + TOTAL_PRICE + " <= :maxPrice)) p ON true";
        String from = " FROM sites s JOIN auto_schools o ON o.id = s.organization_id AND o.status = 'ACTIVE'"
                + lowest
                + " WHERE s.status = 'ACTIVE'"
                + (priced ? " AND p.lowest_price IS NOT NULL" : "")
                + " AND (CAST(:site AS uuid) IS NULL OR s.id = :site)"
                + " AND (CAST(:org AS uuid) IS NULL OR s.organization_id = :org)"
                + " AND (CAST(:category AS varchar) IS NULL OR :category = ANY (s.licence_categories))"
                + " AND (CAST(:city AS varchar) IS NULL OR " + PLAIN.formatted("s.city") + " = "
                + PLAIN.formatted(":city") + ")"
                + " AND (CAST(:district AS varchar) IS NULL OR " + PLAIN.formatted("s.district") + " = "
                + PLAIN.formatted(":district") + ")"
                + (located ? " AND " + DISTANCE + " <= :radius" : "");
        String order = c.sort() == SiteSort.PRICE ? "p.lowest_price NULLS LAST, " + (located ? "distance, " : "")
                : located ? "distance, " : "";
        String select = SITE + ", coalesce(o.trade_name, o.legal_name) AS organization_name, p.lowest_price, "
                + (located ? DISTANCE + "::int" : "NULL::int") + " AS distance" + from + " ORDER BY "
                + order + "s.name, s.id LIMIT :size OFFSET :skip";
        return bind(db.sql("SELECT count(*)" + from), c, now).mapValue(Long.class).one()
                .flatMap(total -> bind(db.sql(select), c, now).bind("size", size).bind("skip", (long) page * size)
                        .map(row -> new PublicSite(site(row), row.get("organization_name", String.class),
                                row.get("distance", Integer.class), row.get("lowest_price", Long.class)))
                        .all().collectList()
                        .map(items -> new Page<>(items, page, size, total)));
    }

    private static GenericExecuteSpec bind(GenericExecuteSpec sql, SiteSearch c, Instant now) {
        GenericExecuteSpec spec = bindNullable(sql.bind("now", now), "site", c.siteId(), UUID.class);
        spec = bindNullable(spec, "minPrice", c.minPrice(), Long.class);
        spec = bindNullable(spec, "maxPrice", c.maxPrice(), Long.class);
        spec = bindNullable(spec, "org", c.organizationId(), UUID.class);
        spec = bindNullable(spec, "category", Sql.name(c.licenceCategory()), String.class);
        spec = bindNullable(spec, "city", c.city(), String.class);
        spec = bindNullable(spec, "district", c.district(), String.class);
        return c.latitude() == null ? spec : spec.bind("lat", c.latitude()).bind("lng", c.longitude())
                .bind("radius", (double) c.radiusMeters());
    }

    private School school(Readable row) {
        return new School(row.get("id", UUID.class), row.get("owner_id", UUID.class),
                row.get("legal_name", String.class), row.get("trade_name", String.class),
                row.get("approval_number", String.class), json.read(row.get("address_json", String.class),
                        Address.class), row.get("phone", String.class), row.get("email", String.class),
                SchoolStatus.valueOf(row.get("status", String.class)), row.get("created_at", Instant.class));
    }

    private Site site(Readable row) {
        return new Site(row.get("id", UUID.class), row.get("organization_id", UUID.class),
                row.get("kernel_code", String.class), row.get("name", String.class),
                json.read(row.get("address_json", String.class), Address.class), row.get("phone", String.class),
                row.get("email", String.class), json.readList(row.get("hours_json", String.class), OpeningHours.class),
                Sql.enums(LicenceCode.class, row.get("licence_categories", String[].class)),
                "ACTIVE".equals(row.get("status", String.class)), row.get("version", Integer.class));
    }
}
