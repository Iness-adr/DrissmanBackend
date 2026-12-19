package com.yowyob.DrissmanBackend;

import static org.assertj.core.api.Assertions.assertThat;

import com.yowyob.DrissmanBackend.support.IntegrationTest;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LessonExecutionApiTest extends IntegrationTest {

    private static final Instant MONDAY = next(DayOfWeek.MONDAY, 8);

    /** Séance de 60 minutes déplacée dans le temps pour simuler l'arrivée de son heure. */
    private static UUID lessonStarting(School school, Instant start) {
        UUID id = school.plan(MONDAY, 60).id();
        sql("UPDATE lessons SET starts_at = ?::timestamptz, ends_at = ?::timestamptz WHERE id = ?", start.toString(),
                start.plusSeconds(3600).toString(), id);
        return id;
    }

    private static Instant ago(int minutes) {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(minutes * 60L);
    }

    @Test
    void demarrer_puis_cloturer_decompte_une_seule_fois() {
        School school = new School();
        UUID id = lessonStarting(school, ago(90));
        assertThat(school.execute(id, "start", ago(88), school.instructor).text("/status")).isEqualTo("IN_PROGRESS");
        assertThat(school.remaining()).isEqualTo(600);
        refused(school.execute(id, "start", ago(87), school.instructor), 409, "INVALID_STATUS_TRANSITION");
        refused(school.execute(id, "completion", ago(89), school.instructor), 422, "COMPLETION_BEFORE_START");

        String key = UUID.randomUUID().toString();
        Map<String, String> body = Map.of("occurredAt", ago(20).toString());
        for (int i = 0; i < 2; i++) {
            Reply done = post("/lessons/" + id + "/completion", school.instructor, body, "Idempotency-Key", key);
            assertThat(done.text("/status")).isEqualTo("COMPLETED");
        }
        // Durée prévue (60 min), même si la séance a réellement duré 68 min.
        assertThat(school.remaining()).isEqualTo(540);
        refused(school.execute(id, "completion", ago(19), school.instructor), 409, "INVALID_STATUS_TRANSITION");
        assertThat(query("SELECT count(*) FROM quota_movements WHERE lesson_id = ?", id)).containsExactly(1L);
    }

    @Test
    void seul_le_moniteur_de_la_seance_peut_l_executer() {
        School school = new School();
        UUID id = lessonStarting(school, ago(30));
        String colleague = KERNEL.token(UUID.randomUUID(), school.org, school.site,
                List.of("drissman:lesson:execute"));
        String withoutPermission = KERNEL.token(school.instructorId, school.org, school.site, List.of());
        for (String token : List.of(colleague, withoutPermission, school.manager, school.student)) {
            refused(school.execute(id, "start", ago(1), token), 404, "NOT_FOUND");
        }
    }

    @Test
    void une_absence_constatee_decompte_toute_la_seance() {
        School school = new School();
        UUID future = school.plan(MONDAY, 60).id();
        refused(school.execute(future, "no-show", ago(1), school.instructor), 422, "LESSON_NOT_STARTED_YET");
        UUID id = school.plan(MONDAY.plusSeconds(7200), 60).id();
        sql("UPDATE lessons SET starts_at = now() - interval '20 minutes', ends_at = now() + interval '40 minutes'"
                + " WHERE id = ?", id);
        Reply absent = school.execute(id, "no-show", ago(5), school.instructor);
        assertThat(absent.text("/status")).isEqualTo("ABSENT");
        assertThat(school.remaining()).isEqualTo(540);
    }

    /** L'annulation est la décision du gérant, quel que soit le signalement. */
    private Reply cancel(School school, UUID lesson) {
        return post("/lessons/" + lesson + "/cancellation", school.manager, Map.of("reason", "Élève absent"),
                "If-Match", get("/lessons/" + lesson, school.manager).etag());
    }

    @Test
    void prevenir_informe_le_gerant_et_c_est_lui_qui_annule() {
        School school = new School();
        UUID id = school.plan(MONDAY, 60).id();
        Reply report = school.reportAbsence(id, school.student);
        assertThat(report.status()).isEqualTo(201);

        // Rien n'a bougé : la séance est toujours planifiée et le créneau toujours réservé.
        assertThat(get("/lessons/" + id, school.student).text("/status")).isEqualTo("PLANNED");
        // Le moniteur et le gérant le voient directement dans leur planning.
        assertThat(get("/me/lessons", school.instructor).text("/items/0/absenceReportedAt"))
                .isEqualTo(report.text("/reportedAt"));
        assertThat(get("/lessons/" + id, school.manager).body().has("absenceReportedAt")).isTrue();
        refused(school.plan(MONDAY, 60), 409, "SCHEDULE_CONFLICT");
        refused(school.reportAbsence(id, school.student), 409, "ABSENCE_ALREADY_REPORTED");
        refused(post("/lessons/" + id + "/cancellation", school.student, Map.of("reason", "Je suis malade"),
                "If-Match", "\"1\""), 403, "ACCESS_DENIED");
        assertThat(get("/sites/" + school.site + "/absence-reports", school.manager).text("/items/0/lessonId"))
                .isEqualTo(id.toString());

        Reply cancelled = cancel(school, id);
        assertThat(cancelled.text("/status")).isEqualTo("CANCELLED");
        assertThat(school.remaining()).isEqualTo(600);
        assertThat(school.plan(MONDAY, 60).status()).isEqualTo(201);
        refused(school.reportAbsence(id, school.student), 409, "LESSON_NOT_PLANNED");
    }

    @Test
    void le_gerant_peut_replanifier_au_lieu_d_annuler() {
        School school = new School();
        UUID id = school.plan(MONDAY, 60).id();
        school.reportAbsence(id, school.student);
        Instant tuesday = MONDAY.plusSeconds(86400);
        assertThat(post("/lessons/" + id + "/rescheduling", school.manager, Map.of("instructorId",
                school.instructorId, "vehicleId", school.vehicle, "startsAt", tuesday.toString(), "endsAt",
                tuesday.plusSeconds(3600).toString(), "reason", "Élève absent lundi"), "If-Match", "\"1\"",
                "Idempotency-Key", UUID.randomUUID().toString()).status()).isEqualTo(200);
        // L'ancien signalement ne vaut pas pour le nouveau créneau : l'élève peut prévenir à nouveau.
        assertThat(get("/lessons/" + id, school.instructor).body().has("absenceReportedAt")).isFalse();
        assertThat(cancel(school, id).text("/status")).isEqualTo("CANCELLED");
        // Annulée par l'auto-école sur un créneau que l'élève n'avait pas refusé : ce n'est pas une absence.
        assertThat(counts(school)).isEqualTo("{\"planned\":0,\"completed\":0,\"absences\":0,\"reportedAbsences\":0}");
        UUID other = school.plan(MONDAY, 60).id();
        assertThat(school.reportAbsence(other, school.student).status()).isEqualTo(201);
    }

    private String counts(School school) {
        return get("/enrollments/" + school.enrollment + "/quotas", school.student).body().at("/lessons").toString();
    }

    @Test
    void prevenir_ne_change_pas_les_minutes_et_l_eleve_voit_ses_seances_et_ses_absences() {
        School school = new School();
        UUID done = lessonStarting(school, ago(400));
        school.execute(done, "start", ago(398), school.instructor);
        school.execute(done, "completion", ago(340), school.instructor);

        // Prévenu et annulé par le gérant : compté comme absence, aucune minute perdue.
        UUID cancelled = school.plan(MONDAY, 60).id();
        school.reportAbsence(cancelled, school.student);
        cancel(school, cancelled);
        assertThat(school.remaining()).isEqualTo(540);

        // Prévenu mais non annulé : la séance a eu lieu sans l'élève, elle est consommée.
        UUID missed = school.plan(MONDAY.plusSeconds(7200), 60).id();
        school.reportAbsence(missed, school.student);
        sql("UPDATE lessons SET starts_at = now() - interval '20 minutes', ends_at = now() + interval '40 minutes'"
                + " WHERE id = ?", missed);
        sql("UPDATE absence_reports SET lesson_starts_at = (SELECT starts_at FROM lessons WHERE id = ?)"
                + " WHERE lesson_id = ?", missed, missed);
        assertThat(school.execute(missed, "no-show", ago(5), school.instructor).text("/status")).isEqualTo("ABSENT");
        assertThat(school.remaining()).isEqualTo(480);

        school.plan(MONDAY.plusSeconds(14400), 60);
        assertThat(counts(school)).isEqualTo(
                "{\"planned\":1,\"completed\":1,\"absences\":2,\"reportedAbsences\":2}");
    }

    @Test
    void l_absence_du_moniteur_informe_le_gerant_sans_penaliser_l_eleve() {
        School school = new School();
        UUID lesson = school.plan(MONDAY, 60).id();
        Reply report = school.reportAbsence(lesson, school.instructor);
        assertThat(report.status()).isEqualTo(201);
        assertThat(get("/lessons/" + lesson, school.student).text("/status")).isEqualTo("PLANNED");
        assertThat(school.remaining()).isEqualTo(600);
        assertThat(get("/sites/" + school.site + "/absence-reports", school.manager).text("/items/0/id"))
                .isEqualTo(report.id().toString());
        refused(get("/sites/" + school.site + "/absence-reports", school.instructor), 403, "ACCESS_DENIED");
    }
}
