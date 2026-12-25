package com.yowyob.DrissmanBackend.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Application complète : HTTP, sécurité, services, PostgreSQL réel et faux Kernel HTTP. La base est
 * initialisée par le même script que docker-compose, donc avec un rôle soumis aux politiques RLS.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class IntegrationTest {

    protected static final FakeKernel KERNEL = new FakeKernel();
    protected static final JsonMapper JSON = JsonMapper.builder().build();
    private static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:16-alpine")
            .withUsername("postgres").withPassword("admin-test").withDatabaseName("postgres")
            .withEnv("APP_DB_NAME", "drissman_test").withEnv("APP_DB_USERNAME", "drissman_app")
            .withEnv("APP_DB_PASSWORD", "app-test")
            .withCopyFileToContainer(MountableFile.forHostPath("docker/postgres/01-app-role.sh", 0755),
                    "/docker-entrypoint-initdb.d/01-app-role.sh")
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2));

    static {
        DATABASE.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String address = DATABASE.getHost() + ":" + DATABASE.getMappedPort(5432) + "/drissman_test";
        registry.add("spring.r2dbc.url", () -> "r2dbc:postgresql://" + address);
        registry.add("spring.r2dbc.username", () -> "drissman_app");
        registry.add("spring.r2dbc.password", () -> "app-test");
        registry.add("spring.liquibase.url", () -> "jdbc:postgresql://" + address);
        registry.add("spring.liquibase.user", () -> "drissman_app");
        registry.add("spring.liquibase.password", () -> "app-test");
        registry.add("yowyob.kernel.base-url", KERNEL::url);
        // Les tests déclenchent eux-mêmes la vérification des paiements.
        registry.add("drissman.payment.check-delay", () -> "1h");
    }

    @LocalServerPort
    private int port;
    protected WebTestClient web;

    @BeforeEach
    void client() {
        KERNEL.failures.clear();
        web = WebTestClient.bindToServer().baseUrl("http://localhost:" + port)
                .responseTimeout(Duration.ofSeconds(20))
                .codecs(c -> c.defaultCodecs().maxInMemorySize(12 * 1024 * 1024)).build();
    }

    // ------------------------------------------------------------ appels HTTP vérifiés contre le contrat

    public record Reply(int status, JsonNode body, String etag) {
        public String text(String pointer) {
            return body.at(pointer).asString();
        }

        public UUID id() {
            return UUID.fromString(text("/id"));
        }
    }

    protected Reply call(HttpMethod method, String path, String token, Object body, String... headers) {
        var request = web.method(method).uri("/api/v1" + path);
        if (token != null) request.header("Authorization", "Bearer " + token);
        for (int i = 0; i < headers.length; i += 2) request.header(headers[i], headers[i + 1]);
        var result = (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).bodyValue(body))
                .exchange().expectBody().returnResult();
        byte[] content = result.getResponseBody();
        JsonNode json = content == null || content.length == 0 ? null : JSON.readTree(content);
        int status = result.getStatus().value();
        if (status >= 400) {
            assertThat(result.getResponseHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        }
        Contract.check(method.name(), "/api/v1" + path, status, json);
        return new Reply(status, json, result.getResponseHeaders().getETag());
    }

    protected Reply get(String path, String token) {
        return call(HttpMethod.GET, path, token, null);
    }

    protected Reply post(String path, String token, Object body, String... headers) {
        return call(HttpMethod.POST, path, token, body, headers);
    }

    protected Reply put(String path, String token, Object body, String... headers) {
        return call(HttpMethod.PUT, path, token, body, headers);
    }

    protected static void refused(Reply reply, int status, String code) {
        assertThat(reply.status()).as(String.valueOf(reply.body())).isEqualTo(status);
        assertThat(reply.text("/code")).isEqualTo(code);
    }

    // ------------------------------------------------------------ accès direct à la base (administrateur)

    protected static int sql(String sql, Object... values) {
        return with(sql, values, PreparedStatement::executeUpdate);
    }

    /** Types des événements écrits dans l'outbox pour cet agrégat, dans l'ordre d'émission. */
    protected static List<Object> events(Object aggregateId) {
        return query("SELECT event_type FROM outbox_events WHERE aggregate_id = ? ORDER BY seq", aggregateId);
    }

    protected static List<Object> query(String sql, Object... values) {
        return with(sql, values, statement -> {
            List<Object> found = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) found.add(rows.getObject(1));
            }
            return found;
        });
    }

    private interface Work<T> {
        T run(PreparedStatement statement) throws SQLException;
    }

    private static <T> T with(String sql, Object[] values, Work<T> work) {
        String url = "jdbc:postgresql://" + DATABASE.getHost() + ":" + DATABASE.getMappedPort(5432) + "/drissman_test";
        try (Connection c = DriverManager.getConnection(url, "postgres", "admin-test");
                PreparedStatement statement = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return work.run(statement);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------ une auto-école prête à planifier

    protected static final List<String> MANAGER = List.of("drissman:lesson:read", "drissman:lesson:plan",
            "drissman:fleet:manage", "drissman:staff:manage", "drissman:offer:manage", "drissman:enrollment:read",
            "drissman:enrollment:manage");
    protected static final List<String> SECRETARY = List.of("drissman:enrollment:read", "drissman:document:review");
    protected static final List<String> INSTRUCTOR = List.of("drissman:lesson:execute");

    protected class School {
        public final UUID org = UUID.randomUUID();
        public final UUID site = UUID.randomUUID();
        public final UUID managerId = UUID.randomUUID();
        public final UUID instructorId;
        public final UUID studentId;
        public final String manager = KERNEL.token(managerId, org, site, MANAGER);
        public final String instructor;
        public final String student;
        public final String secretary = KERNEL.token(UUID.randomUUID(), org, site, SECRETARY);
        public final UUID ownerId = UUID.randomUUID();
        public final UUID offerVersion = UUID.randomUUID();
        public final UUID vehicle;
        public final UUID enrollment;

        public School() {
            this(UUID.randomUUID(), UUID.randomUUID());
        }

        public School(UUID instructorId, UUID studentId) {
            this.instructorId = instructorId;
            this.studentId = studentId;
            this.instructor = KERNEL.token(instructorId, org, site, INSTRUCTOR);
            this.student = KERNEL.token(studentId, null, null, List.of());
            KERNEL.agencies.add(Map.of("id", site.toString(), "organizationId", org.toString(), "name", "Site"));
            sql("INSERT INTO auto_schools VALUES (?, ?, 'Auto-école Test', NULL, 'AGR-1', '{\"line\":\"Rue 1\",\"city\":\"Douala\"}',"
                    + " '+237600000000', 'ecole@example.org', 'ACTIVE', now())", org, ownerId);
            sql("INSERT INTO sites (id, organization_id, kernel_code, name, address, city, phone, opening_hours,"
                    + " licence_categories, status) VALUES (?, ?, 'S1', 'Site', '{\"line\":\"Rue 1\",\"city\":\"Douala\"}',"
                    + " 'Douala', '+237600000000', '[]', '{A,B}', 'ACTIVE')", site, org);
            sql("INSERT INTO offers (version_id, offer_id, organization_id, site_id, version_number, status,"
                    + " licence_category, terms, valid_until, created_at) VALUES (?, gen_random_uuid(), ?, ?, 1, 'WITHDRAWN', 'B',"
                    + " '{\"name\":\"Ancienne offre\",\"licenceCategory\":\"B\",\"trainingPrice\":1000,\"examFee\":0,"
                    + "\"examFeeIncluded\":false,\"theoryMinutes\":0,\"practicalMinutes\":600,\"includedServices\":[],"
                    + "\"excludedServices\":[],\"cancellationPolicy\":\"x\",\"additionalDocuments\":[],\"installments\":"
                    + "[{\"rank\":1,\"amount\":1000,\"dueDaysAfterSubmission\":0}],\"validFrom\":\"2026-01-01T00:00:00Z\","
                    + "\"validUntil\":\"2027-01-01T00:00:00Z\"}', '2027-01-01T00:00:00Z', now())", offerVersion, org, site);
            hire(instructorId, site);
            assertThat(put("/sites/" + site + "/instructors/" + instructorId + "/licence-categories", manager,
                    Map.of("licenceCategories", List.of("B"))).status()).isEqualTo(200);
            vehicle = vehicle("LT " + UUID.randomUUID().toString().substring(0, 8), "B");
            enrollment = enroll(studentId, "B", "ACTIVE", 600);
        }

        public void hire(UUID userId, UUID atSite) {
            KERNEL.employees.add(Map.of("id", UUID.randomUUID().toString(), "organizationId", org.toString(),
                    "userId", userId.toString(), "firstName", "Moniteur", "lastName", "Test", "agencyId",
                    atSite.toString(), "roleName", "Moniteur", "status", "ACTIVE"));
        }

        public UUID vehicle(String registration, String category) {
            Reply created = post("/sites/" + site + "/vehicles", manager,
                    Map.of("registration", registration, "licenceCategories", List.of(category)));
            assertThat(created.status()).as(String.valueOf(created.body())).isEqualTo(201);
            return created.id();
        }

        /** Inscription posée directement ; le vrai parcours est testé par EnrollmentJourneyApiTest. */
        public UUID enroll(UUID student, String category, String status, int minutes) {
            UUID id = UUID.randomUUID();
            sql("INSERT INTO enrollments (id, organization_id, site_id, student_id, student_name, licence_category,"
                    + " status, offer_version_id) VALUES (?, ?, ?, ?, 'Élève Test', ?, ?, ?)", id, org, site, student, category,
                    status, offerVersion);
            sql("INSERT INTO quota_movements (id, organization_id, enrollment_id, student_id, training, type, minutes,"
                    + " created_at) VALUES (gen_random_uuid(), ?, ?, ?, 'PRACTICE', 'CREDIT', ?, now())", org, id,
                    student, minutes);
            return id;
        }

        public Map<String, Object> lesson(Instant start, int minutes) {
            return Map.of("enrollmentId", enrollment, "instructorId", instructorId, "vehicleId", vehicle, "startsAt",
                    start.toString(), "endsAt", start.plusSeconds(minutes * 60L).toString(), "meetingPoint",
                    "Devant l'agence");
        }

        public Reply plan(Instant start, int minutes) {
            return plan(lesson(start, minutes), UUID.randomUUID());
        }

        public Reply plan(Map<String, Object> body, UUID key) {
            return post("/sites/" + site + "/lessons", manager, body, "Idempotency-Key", key.toString());
        }

        public int remaining() {
            Reply quotas = get("/enrollments/" + enrollment + "/quotas", student);
            assertThat(quotas.status()).isEqualTo(200);
            return quotas.body().at("/practice/remainingMinutes").asInt();
        }

        public Reply execute(UUID lesson, String action, Instant at, String token) {
            return post("/lessons/" + lesson + "/" + action, token, Map.of("occurredAt", at.toString()),
                    "Idempotency-Key", UUID.randomUUID().toString());
        }

        public Reply reportAbsence(UUID lesson, String token) {
            return post("/lessons/" + lesson + "/absence-reports", token, Map.of("reason", "Je suis malade"),
                    "Idempotency-Key", UUID.randomUUID().toString());
        }
    }

    /** Prochain jour donné, à l'heure UTC donnée, au moins trois jours plus tard. */
    protected static Instant next(DayOfWeek day, int hourUtc) {
        Instant at = Instant.now().truncatedTo(ChronoUnit.DAYS).plus(3, ChronoUnit.DAYS);
        while (at.atZone(java.time.ZoneOffset.UTC).getDayOfWeek() != day) at = at.plus(1, ChronoUnit.DAYS);
        return at.plus(hourUtc, ChronoUnit.HOURS);
    }
}
