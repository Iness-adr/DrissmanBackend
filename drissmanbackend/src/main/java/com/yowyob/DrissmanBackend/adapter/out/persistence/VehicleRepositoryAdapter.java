package com.yowyob.DrissmanBackend.adapter.out.persistence;

import static com.yowyob.DrissmanBackend.adapter.out.persistence.Sql.bindNullable;

import com.yowyob.DrissmanBackend.application.port.out.VehicleRepositoryPort;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Vehicle;
import io.r2dbc.spi.Readable;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

@Repository
public class VehicleRepositoryAdapter implements VehicleRepositoryPort {

    private final DatabaseClient db;

    public VehicleRepositoryAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Vehicle> insert(Vehicle v) {
        return bind(db.sql("""
                INSERT INTO vehicles (id, organization_id, site_id, registration, brand, model, licence_categories, version)
                VALUES (:id, :org, :site, :registration, :brand, :model, :categories, :version)""")
                .bind("org", v.organizationId()).bind("site", v.siteId()).bind("registration", v.registration()), v)
                .fetch().rowsUpdated()
                .onErrorMap(DataIntegrityViolationException.class, e -> DomainException.conflict(
                        "REGISTRATION_ALREADY_EXISTS", "Cette immatriculation est déjà enregistrée."))
                .thenReturn(v);
    }

    @Override
    public Mono<Vehicle> update(Vehicle v) {
        return bind(db.sql("""
                UPDATE vehicles SET brand = :brand, model = :model, licence_categories = :categories, version = :version
                WHERE id = :id AND version = :version - 1"""), v).fetch().rowsUpdated()
                .flatMap(rows -> rows == 1 ? Mono.just(v) : Mono.error(new DomainException(
                        DomainException.Kind.STALE_VERSION, "STALE_VERSION", "Le véhicule a changé entre-temps.")));
    }

    private static GenericExecuteSpec bind(GenericExecuteSpec sql, Vehicle v) {
        GenericExecuteSpec spec = sql.bind("id", v.id()).bind("version", v.version())
                .bind("categories", v.licenceCategories().stream().map(Enum::name).sorted().toArray(String[]::new));
        return bindNullable(bindNullable(spec, "brand", v.brand(), String.class), "model", v.model(), String.class);
    }

    @Override
    public Mono<Vehicle> find(UUID id) {
        return db.sql("SELECT * FROM vehicles WHERE id = :id").bind("id", id).map(VehicleRepositoryAdapter::map).one();
    }

    @Override
    public Mono<Boolean> registrationExists(UUID organizationId, String registration) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM vehicles WHERE organization_id = :org AND registration = :r)")
                .bind("org", organizationId).bind("r", registration).mapValue(Boolean.class).one();
    }

    @Override
    public Mono<List<Vehicle>> findBySite(UUID siteId) {
        return db.sql("SELECT * FROM vehicles WHERE site_id = :site ORDER BY registration").bind("site", siteId)
                .map(VehicleRepositoryAdapter::map).all().collectList();
    }

    private static Vehicle map(Readable row) {
        return new Vehicle(row.get("id", UUID.class), row.get("organization_id", UUID.class),
                row.get("site_id", UUID.class), row.get("registration", String.class), row.get("brand", String.class),
                row.get("model", String.class), Arrays.stream(row.get("licence_categories", String[].class))
                        .map(LicenceCode::valueOf).collect(Collectors.toCollection(TreeSet::new)),
                row.get("version", Integer.class));
    }
}
