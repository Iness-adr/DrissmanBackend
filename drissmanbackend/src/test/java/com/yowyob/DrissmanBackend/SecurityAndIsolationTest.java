package com.yowyob.DrissmanBackend;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.yowyob.DrissmanBackend.application.port.out.LessonRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.support.Contract;
import com.yowyob.DrissmanBackend.support.FakeKernel;
import com.yowyob.DrissmanBackend.support.IntegrationTest;
import java.time.DayOfWeek;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping;
import reactor.test.StepVerifier;

class SecurityAndIsolationTest extends IntegrationTest {

    private static final Instant MONDAY = next(DayOfWeek.MONDAY, 8);

    @Autowired
    private TransactionPort transaction;
    @Autowired
    private LessonRepositoryPort lessons;
    @Autowired
    private DatabaseClient db;
    @Autowired
    private RequestMappingHandlerMapping requestMappingHandlerMapping;

    @Test
    void seul_un_jeton_valide_du_kernel_est_accepte() throws Exception {
        UUID user = UUID.randomUUID();
        Instant later = Instant.now().plusSeconds(600);
        assertThat(get("/me/lessons", KERNEL.token(user, null, null, List.of())).status()).isEqualTo(200);
        refused(get("/me/lessons", null), 401, "UNAUTHENTICATED");
        refused(get("/me/lessons", "n.importe.quoi"), 401, "UNAUTHENTICATED");
        refused(get("/me/lessons", FakeKernel.token(KERNEL.key(), "kernel-core", Instant.now().minusSeconds(300),
                user, null, null, List.of())), 401, "UNAUTHENTICATED");
        refused(get("/me/lessons", FakeKernel.token(KERNEL.key(), "autre-emetteur", later, user, null, null,
                List.of())), 401, "UNAUTHENTICATED");
        refused(get("/me/lessons", FakeKernel.token(new RSAKeyGenerator(2048).keyID("test-key").generate(),
                "kernel-core", later, user, null, null, List.of())), 401, "UNAUTHENTICATED");
    }

    @Test
    void un_gerant_n_atteint_ni_une_autre_auto_ecole_ni_un_autre_site() {
        School mine = new School();
        School other = new School();
        UUID foreign = other.plan(MONDAY, 60).id();
        refused(get("/lessons/" + foreign, mine.manager), 404, "NOT_FOUND");
        refused(get("/vehicles/" + other.vehicle, mine.manager), 404, "NOT_FOUND");
        refused(get("/enrollments/" + other.enrollment + "/quotas", mine.manager), 404, "NOT_FOUND");
        refused(get("/sites/" + other.site + "/vehicles", mine.manager), 403, "ACCESS_DENIED");
        refused(post("/sites/" + other.site + "/lessons", mine.manager, other.lesson(MONDAY, 60), "Idempotency-Key",
                UUID.randomUUID().toString()), 403, "ACCESS_DENIED");
        // Un en-tête de tenant envoyé par le client n'a aucun effet.
        refused(call(HttpMethod.GET, "/lessons/" + foreign, mine.manager, null, "X-Tenant-Id", other.org.toString(),
                "X-Organization-Id", other.org.toString()), 404, "NOT_FOUND");

        // Autre site de la même auto-école.
        UUID secondSite = UUID.randomUUID();
        KERNEL.agencies.add(Map.of("id", secondSite.toString(), "organizationId", mine.org.toString()));
        String secondManager = KERNEL.token(UUID.randomUUID(), mine.org, secondSite, MANAGER);
        UUID local = mine.plan(MONDAY, 60).id();
        refused(get("/lessons/" + local, secondManager), 404, "NOT_FOUND");
        refused(get("/vehicles/" + mine.vehicle, secondManager), 403, "ACCESS_DENIED");

        // Rôle d'organisation : tous ses sites, confirmés par le Kernel, et aucun autre.
        String chief = KERNEL.token(UUID.randomUUID(), mine.org, null, MANAGER);
        assertThat(get("/lessons/" + local, chief).status()).isEqualTo(200);
        assertThat(get("/sites/" + secondSite + "/vehicles", chief).status()).isEqualTo(200);
        refused(get("/sites/" + other.site + "/vehicles", chief), 403, "ACCESS_DENIED");
    }

    /** Auto-école à un seul site : la même personne est gérant et super-gérant. */
    @Test
    void un_super_gerant_qui_a_aussi_les_droits_de_gerant_planifie_sur_son_site() {
        School school = new School();
        String both = KERNEL.token(UUID.randomUUID(), school.org, null, MANAGER);
        assertThat(post("/sites/" + school.site + "/lessons", both, school.lesson(MONDAY, 60), "Idempotency-Key",
                UUID.randomUUID().toString()).status()).isEqualTo(201);
        String chiefOnly = KERNEL.token(UUID.randomUUID(), school.org, null, List.of("drissman:lesson:read"));
        refused(post("/sites/" + school.site + "/lessons", chiefOnly, school.lesson(MONDAY, 60), "Idempotency-Key",
                UUID.randomUUID().toString()), 403, "ACCESS_DENIED");
    }

    @Test
    void un_eleve_ne_voit_que_ses_donnees_et_ne_planifie_pas() {
        School school = new School();
        UUID lesson = school.plan(MONDAY, 60).id();
        String stranger = KERNEL.token(UUID.randomUUID(), null, null, List.of());
        refused(get("/lessons/" + lesson, stranger), 404, "NOT_FOUND");
        refused(get("/enrollments/" + school.enrollment + "/quotas", stranger), 404, "NOT_FOUND");
        refused(school.reportAbsence(lesson, stranger), 404, "NOT_FOUND");
        assertThat(get("/me/lessons", stranger).body().at("/totalItems").asInt()).isZero();
        refused(post("/sites/" + school.site + "/lessons", school.student, school.lesson(MONDAY, 60),
                "Idempotency-Key", UUID.randomUUID().toString()), 403, "ACCESS_DENIED");
    }

    @Test
    void postgresql_isole_les_lignes_meme_sans_controle_applicatif() {
        School school = new School();
        UUID lesson = school.plan(MONDAY, 60).id();
        StepVerifier.create(transaction.execute(user(UUID.randomUUID(), school.org), () -> lessons.find(lesson)))
                .expectNextCount(1).verifyComplete();
        StepVerifier.create(transaction.execute(user(UUID.randomUUID(), UUID.randomUUID()),
                () -> lessons.find(lesson))).verifyComplete();
        // Hors transaction, aucun contexte n'est posé ni hérité d'une requête précédente.
        StepVerifier.create(db.sql("SELECT count(*) FROM lessons").mapValue(Long.class).one()).expectNext(0L)
                .verifyComplete();
        StepVerifier.create(transaction.execute(user(UUID.randomUUID(), UUID.randomUUID()), () -> db.sql(
                        "INSERT INTO instructor_licences VALUES (:org, gen_random_uuid(), 'B')").bind("org", school.org)
                .fetch().rowsUpdated()))
                .expectErrorSatisfies(e -> assertThat(e).hasStackTraceContaining("row-level security")).verify();
    }

    @Test
    void le_journal_d_audit_ne_peut_pas_etre_modifie() {
        School school = new School();
        UUID lesson = school.plan(MONDAY, 60).id();
        for (String change : List.of("UPDATE audit_events SET reason = 'x' WHERE resource_id = :id",
                "DELETE FROM audit_events WHERE resource_id = :id")) {
            StepVerifier.create(transaction.execute(user(school.managerId, school.org),
                            () -> db.sql(change).bind("id", lesson).fetch().rowsUpdated()))
                    .expectErrorSatisfies(e -> assertThat(e).hasStackTraceContaining("ajout seul")).verify();
        }
    }

    private static AuthenticatedUser user(UUID id, UUID org) {
        return new AuthenticatedUser(id, org, null, Set.of(), false, "jeton-secret");
    }

    @Test
    void le_jeton_n_apparait_pas_dans_les_journaux() {
        assertThat(user(UUID.randomUUID(), null).toString()).doesNotContain("jeton-secret");
    }

    @Test
    void les_endpoints_du_code_et_du_contrat_coincident() {
        Set<String> served = new HashSet<>();
        requestMappingHandlerMapping.getHandlerMethods().keySet().forEach(info -> info.getPatternsCondition()
                .getPatterns().stream().map(Object::toString).filter(p -> p.startsWith("/api/v1"))
                .forEach(p -> info.getMethodsCondition().getMethods().forEach(m -> served.add(
                        m.name() + " " + p.replaceAll("\\{[^}]+}", "{}")))));
        Set<String> documented = new HashSet<>();
        Contract.paths().forEach((path, operations) -> ((Map<?, ?>) operations).forEach((method, operation) -> {
            if (operation instanceof Map<?, ?> o && Boolean.TRUE.equals(o.get("x-implemented"))) {
                documented.add(method.toString().toUpperCase() + " " + path.replaceAll("\\{[^}]+}", "{}"));
            }
        }));
        assertThat(served).isNotEmpty().isEqualTo(documented);
    }

    @Test
    void erreurs_http_au_format_problem_et_pages_publiques() {
        String token = KERNEL.token(UUID.randomUUID(), null, null, List.of());
        web.get().uri("/api/v1/inconnu").header("Authorization", "Bearer " + token).exchange().expectStatus()
                .isNotFound().expectBody().jsonPath("$.code").isEqualTo("NOT_FOUND");
        web.delete().uri("/api/v1/me/lessons").header("Authorization", "Bearer " + token).exchange().expectStatus()
                .isEqualTo(405).expectBody().jsonPath("$.code").isEqualTo("METHOD_NOT_ALLOWED");
        refused(get("/me/lessons?size=101", token), 400, "VALIDATION_ERROR");
        refused(get("/me/lessons?sort=nom", token), 400, "INVALID_SORT");
        refused(get("/lessons/pas-un-uuid", token), 400, "VALIDATION_ERROR");
        School school = new School();
        Reply invalid = post("/sites/" + school.site + "/lessons", school.manager, Map.of("meetingPoint", " "),
                "Idempotency-Key", UUID.randomUUID().toString());
        refused(invalid, 400, "VALIDATION_ERROR");
        assertThat(invalid.body().at("/errors")).extracting(e -> e.get("field").asString())
                .contains("enrollmentId", "startsAt", "meetingPoint");

        web.get().uri("/actuator/health/readiness").exchange().expectStatus().isOk();
        web.get().uri("/v3/api-docs").exchange().expectStatus().isOk().expectBody()
                .jsonPath("$.components.securitySchemes.kernelJwt.scheme").isEqualTo("bearer")
                .jsonPath("$.paths['/api/v1/me/lessons'].get.parameters[?(@.name == 'user')]").doesNotExist();
        web.get().uri("/actuator/metrics").exchange().expectStatus().isUnauthorized();
        web.options().uri("/api/v1/me/lessons").header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "GET").header("Access-Control-Request-Headers",
                        "Authorization").exchange().expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "http://localhost:3000");
        web.options().uri("/api/v1/me/lessons").header("Origin", "https://inconnu.example")
                .header("Access-Control-Request-Method", "GET").exchange().expectStatus().isForbidden();
    }

    @Test
    void le_profil_et_le_contexte_viennent_du_kernel() {
        School school = new School();
        Reply context = get("/me/context", school.manager);
        assertThat(context.text("/displayName")).isEqualTo("Prénom Nom");
        assertThat(context.text("/siteId")).isEqualTo(school.site.toString());
        assertThat(context.text("/memberships/0/roleCode")).isEqualTo("GERANT");
        assertThat(get("/me/profile", school.student).text("/userId")).isEqualTo(school.studentId.toString());

        Reply updated = call(HttpMethod.PATCH, "/me/profile", school.student, Map.of("phone", "+237611111111"));
        assertThat(updated.text("/phone")).isEqualTo("+237611111111");
        assertThat(KERNEL.calls("PUT", "/api/actors/me/identity")).last()
                .satisfies(r -> assertThat(r.body()).isEqualTo("{\"phoneNumber\":\"+237611111111\"}"));
        refused(call(HttpMethod.PATCH, "/me/profile", school.student, Map.of()), 400, "NOTHING_TO_UPDATE");
        refused(call(HttpMethod.PATCH, "/me/profile", school.student, Map.of("firstName", " ")), 400,
                "VALIDATION_ERROR");
    }
}
