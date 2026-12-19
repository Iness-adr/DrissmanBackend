package com.yowyob.DrissmanBackend;

import static org.assertj.core.api.Assertions.assertThat;

import com.yowyob.DrissmanBackend.support.IntegrationTest;
import java.time.DayOfWeek;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class LessonPlanningApiTest extends IntegrationTest {

    private static final Instant MONDAY = next(DayOfWeek.MONDAY, 8);

    private static Map<String, Object> with(Map<String, Object> body, String key, Object value) {
        Map<String, Object> copy = new HashMap<>(body);
        copy.put(key, value);
        return copy;
    }

    @Test
    void une_seance_planifiee_est_visible_de_ses_participants_et_tracee() {
        School school = new School();
        Reply planned = school.plan(MONDAY, 60);
        assertThat(planned.status()).as(String.valueOf(planned.body())).isEqualTo(201);
        assertThat(planned.etag()).isEqualTo("\"1\"");
        assertThat(planned.text("/status")).isEqualTo("PLANNED");
        assertThat(planned.body().at("/durationMinutes").asInt()).isEqualTo(60);

        for (String token : List.of(school.student, school.instructor)) {
            assertThat(get("/me/lessons", token).body().at("/items/0/id").asString())
                    .isEqualTo(planned.id().toString());
            assertThat(get("/lessons/" + planned.id(), token).body()).isEqualTo(planned.body());
        }
        assertThat(get("/sites/" + school.site + "/lessons?from=" + MONDAY + "&to=" + MONDAY.plusSeconds(60)
                + "&status=PLANNED&sort=-startsAt", school.manager).body().at("/totalItems").asInt()).isEqualTo(1);
        Reply quotas = get("/enrollments/" + school.enrollment + "/quotas", school.student);
        assertThat(quotas.body().at("/practice/plannedMinutes").asInt()).isEqualTo(60);
        assertThat(quotas.body().at("/practice/remainingMinutes").asInt()).isEqualTo(600);
        assertThat(query("SELECT action FROM audit_events WHERE resource_id = ? AND actor_id = ?", planned.id(),
                school.managerId)).containsExactly("LESSON_PLANNED");
    }

    @Test
    void chaque_ressource_occupee_est_refusee_avec_des_alternatives() {
        School school = new School();
        assertThat(put("/instructors/" + school.instructorId + "/availability", school.manager,
                Map.of("siteId", school.site, "slots", List.of(Map.of("day", "MONDAY", "startsAt", "08:00", "endsAt",
                        "12:00")))).status()).isEqualTo(200);
        assertThat(school.plan(MONDAY, 60).status()).isEqualTo(201);

        Reply conflict = school.plan(MONDAY.plusSeconds(1800), 60);
        refused(conflict, 409, "SCHEDULE_CONFLICT");
        assertThat(conflict.body().at("/conflicts")).extracting(c -> c.get("resource").asString())
                .containsExactly("INSTRUCTOR", "STUDENT", "VEHICLE");
        // 12 h à Douala = 11 h UTC ; 9 h UTC suit la séance existante.
        assertThat(conflict.text("/alternatives/0/startsAt")).isEqualTo(MONDAY.plusSeconds(3600).toString());

        // Le créneau proposé est réellement réservable, et deux séances peuvent se suivre.
        assertThat(school.plan(MONDAY.plusSeconds(3600), 60).status()).isEqualTo(201);
    }

    @Test
    void la_recherche_de_creneaux_respecte_plages_occupation_et_permis() {
        School school = new School();
        String url = "/sites/" + school.site + "/available-slots?enrollmentId=" + school.enrollment + "&from="
                + MONDAY.minusSeconds(7200) + "&to=" + MONDAY.plusSeconds(86400) + "&durationMinutes=60";
        assertThat(get(url, school.manager).body()).isEmpty();
        put("/instructors/" + school.instructorId + "/availability", school.manager, Map.of("siteId", school.site,
                "slots", List.of(Map.of("day", "MONDAY", "startsAt", "09:00", "endsAt", "11:00"))));
        Reply free = get(url, school.manager);
        assertThat(free.body()).hasSize(3);
        assertThat(free.text("/0/startsAt")).isEqualTo(MONDAY.toString());
        school.plan(MONDAY, 60);
        assertThat(get(url, school.manager).body()).hasSize(1);
        put("/sites/" + school.site + "/instructors/" + school.instructorId + "/licence-categories", school.manager,
                Map.of("licenceCategories", List.of("A")));
        assertThat(get(url, school.manager).body()).isEmpty();
        refused(get(url.replaceAll("to=[^&]+", "to=" + MONDAY.plusSeconds(86400L * 40)), school.manager), 400,
                "SEARCH_WINDOW_TOO_LONG");
    }

    @Test
    void les_regles_metier_sont_appliquees() {
        School school = new School();
        Map<String, Object> body = school.lesson(MONDAY, 60);
        UUID other = UUID.randomUUID();

        refused(school.plan(with(body, "instructorId", other), UUID.randomUUID()), 422, "INSTRUCTOR_NOT_AT_SITE");
        school.hire(other, school.site);
        refused(school.plan(with(body, "instructorId", other), UUID.randomUUID()), 422, "INSTRUCTOR_NOT_QUALIFIED");
        refused(school.plan(with(body, "vehicleId", school.vehicle("MOTO 1", "A")), UUID.randomUUID()), 422,
                "VEHICLE_NOT_COMPATIBLE");
        refused(school.plan(with(body, "enrollmentId", school.enroll(UUID.randomUUID(), "B", "SUBMITTED", 600)),
                UUID.randomUUID()), 422, "ENROLLMENT_NOT_ACTIVE");
        refused(school.plan(Instant.now().minusSeconds(7200), 60), 422, "SLOT_IN_PAST");
        refused(school.plan(MONDAY, 601), 422, "INSUFFICIENT_QUOTA");
        // Les minutes déjà planifiées ne peuvent pas être réservées deux fois.
        assertThat(school.plan(MONDAY, 540).status()).isEqualTo(201);
        refused(school.plan(MONDAY.plusSeconds(86400), 61), 422, "INSUFFICIENT_QUOTA");
        assertThat(school.plan(MONDAY.plusSeconds(86400), 60).status()).isEqualTo(201);
    }

    @Test
    void rejouer_la_meme_demande_ne_cree_qu_une_seance() {
        School school = new School();
        UUID key = UUID.randomUUID();
        Reply first = school.plan(school.lesson(MONDAY, 60), key);
        Reply replay = school.plan(school.lesson(MONDAY, 60), key);
        assertThat(replay.status()).isEqualTo(201);
        assertThat(replay.id()).isEqualTo(first.id());
        refused(school.plan(school.lesson(MONDAY, 90), key), 409, "IDEMPOTENCY_KEY_REUSED");
        assertThat(query("SELECT count(*) FROM lessons WHERE organization_id = ?", school.org)).containsExactly(1L);
    }

    @Test
    void des_demandes_simultanees_ne_reservent_jamais_deux_fois() {
        School school = new School();
        List<Integer> statuses = IntStream.range(0, 8)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> school.plan(MONDAY, 60).status())).toList()
                .stream().map(CompletableFuture::join).sorted().toList();
        assertThat(statuses).containsExactly(201, 409, 409, 409, 409, 409, 409, 409);

        // Même clé envoyée en parallèle : une seule séance, même réponse pour tous.
        UUID key = UUID.randomUUID();
        Map<String, Object> body = school.lesson(MONDAY.plusSeconds(86400), 60);
        assertThat(IntStream.range(0, 5).mapToObj(i -> CompletableFuture.supplyAsync(() -> school.plan(body, key)))
                .toList().stream().map(CompletableFuture::join).map(Reply::id).distinct()).hasSize(1);
    }

    @Test
    void le_moniteur_partage_entre_deux_auto_ecoles_n_est_pas_reserve_deux_fois() {
        UUID instructor = UUID.randomUUID();
        School first = new School(instructor, UUID.randomUUID());
        School second = new School(instructor, UUID.randomUUID());
        assertThat(first.plan(MONDAY, 60).status()).isEqualTo(201);
        Reply conflict = second.plan(MONDAY.plusSeconds(1800), 60);
        refused(conflict, 409, "SCHEDULE_CONFLICT");
        assertThat(conflict.text("/conflicts/0/resource")).isEqualTo("INSTRUCTOR");
        // Seul le créneau demandé est répété : l'horaire réel de l'autre auto-école n'est pas révélé.
        assertThat(conflict.text("/conflicts/0/startsAt")).isEqualTo(MONDAY.plusSeconds(1800).toString());
    }

    @Test
    void replanifier_et_annuler_exigent_la_version_courante() {
        School school = new School();
        Reply lesson = school.plan(MONDAY, 60);
        String path = "/lessons/" + lesson.id();
        Map<String, Object> move = Map.of("instructorId", school.instructorId, "vehicleId", school.vehicle,
                "startsAt", MONDAY.plusSeconds(1800).toString(), "endsAt", MONDAY.plusSeconds(5400).toString(),
                "reason", "Demande de l'élève");
        String key = UUID.randomUUID().toString();
        // Déplacer une séance sur un créneau qui chevauche l'ancien n'est pas un conflit avec elle-même.
        Reply moved = post(path + "/rescheduling", school.manager, move, "If-Match", "\"1\"", "Idempotency-Key", key);
        assertThat(moved.status()).as(String.valueOf(moved.body())).isEqualTo(200);
        assertThat(moved.etag()).isEqualTo("\"2\"");
        assertThat(moved.text("/startsAt")).isEqualTo(MONDAY.plusSeconds(1800).toString());
        // Rejeu réseau : même réponse, bien que la version lue soit désormais ancienne.
        assertThat(post(path + "/rescheduling", school.manager, move, "If-Match", "\"1\"", "Idempotency-Key", key)
                .etag()).isEqualTo("\"2\"");

        Map<String, String> reason = Map.of("reason", "Véhicule en panne");
        refused(post(path + "/cancellation", school.manager, reason, "If-Match", "\"1\""), 412, "STALE_VERSION");
        refused(post(path + "/cancellation", school.manager, reason, "If-Match", "2"), 400, "INVALID_IF_MATCH");
        refused(post(path + "/cancellation", school.manager, reason), 400, "VALIDATION_ERROR");
        assertThat(post(path + "/cancellation", school.manager, reason, "If-Match", "\"2\"").text("/status"))
                .isEqualTo("CANCELLED");
        refused(post(path + "/cancellation", school.manager, reason, "If-Match", "\"3\""), 409,
                "INVALID_STATUS_TRANSITION");
        assertThat(school.remaining()).isEqualTo(600);
        assertThat(school.plan(MONDAY.plusSeconds(1800), 60).status()).isEqualTo(201);
        assertThat(query("SELECT reason FROM audit_events WHERE resource_id = ? AND reason IS NOT NULL"
                + " ORDER BY occurred_at", lesson.id())).containsExactly("Demande de l'élève", "Véhicule en panne");
    }

    @Test
    void une_indisponibilite_bloque_la_planification_et_signale_les_seances_touchees() {
        School school = new School();
        Reply lesson = school.plan(MONDAY, 60);
        Map<String, String> day = Map.of("startsAt", MONDAY.minusSeconds(3600).toString(), "endsAt",
                MONDAY.plusSeconds(36000).toString(), "reason", "Congé");
        Reply blocked = post("/instructors/" + school.instructorId + "/unavailabilities", school.manager, day);
        assertThat(blocked.status()).isEqualTo(201);
        assertThat(blocked.text("/impactedLessons/0/id")).isEqualTo(lesson.id().toString());
        Reply refusedPlan = school.plan(MONDAY.plusSeconds(7200), 60);
        refused(refusedPlan, 409, "SCHEDULE_CONFLICT");
        assertThat(refusedPlan.body().at("/conflicts")).hasSize(1);

        assertThat(call(org.springframework.http.HttpMethod.DELETE, "/unavailabilities/" + blocked.id(),
                school.manager, null).status()).isEqualTo(204);
        assertThat(school.plan(MONDAY.plusSeconds(7200), 60).status()).isEqualTo(201);

        assertThat(post("/vehicles/" + school.vehicle + "/unavailabilities", school.manager, day).body()
                .at("/impactedLessons")).hasSize(2);
        assertThat(school.plan(MONDAY.plusSeconds(14400), 60).text("/conflicts/0/resource")).isEqualTo("VEHICLE");
    }

    @Test
    void une_panne_du_kernel_est_signalee_sans_rien_enregistrer() {
        School school = new School();
        KERNEL.failures.put("/api/employees", 500);
        refused(school.plan(MONDAY, 60), 502, "KERNEL_ERROR");
        KERNEL.failures.put("/api/employees", 403);
        refused(school.plan(MONDAY, 60), 403, "KERNEL_ACCESS_DENIED");
        assertThat(query("SELECT count(*) FROM lessons WHERE organization_id = ?", school.org)).containsExactly(0L);
    }
}
