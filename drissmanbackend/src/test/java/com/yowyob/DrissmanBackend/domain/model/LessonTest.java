package com.yowyob.DrissmanBackend.domain.model;

import static com.yowyob.DrissmanBackend.domain.model.Fixtures.INSTRUCTOR;
import static com.yowyob.DrissmanBackend.domain.model.Fixtures.NOW;
import static com.yowyob.DrissmanBackend.domain.model.Fixtures.SLOT;
import static com.yowyob.DrissmanBackend.domain.model.Fixtures.START;
import static com.yowyob.DrissmanBackend.domain.model.Fixtures.enrollment;
import static com.yowyob.DrissmanBackend.domain.model.Fixtures.planned;
import static com.yowyob.DrissmanBackend.domain.model.Fixtures.vehicle;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class LessonTest {

    private static final Instant DURING = START.plusSeconds(60);
    private static final Instant AFTER = START.plusSeconds(7200);

    private static void refused(String code, ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(DomainException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void seules_les_transitions_prevues_sont_possibles() {
        Lesson started = planned().start(DURING, AFTER);
        Map<String, Lesson> states = new LinkedHashMap<>();
        states.put("PLANNED", planned());
        states.put("IN_PROGRESS", started);
        states.put("COMPLETED", started.complete(AFTER, AFTER));
        states.put("CANCELLED", planned().cancel());
        states.put("NO_SHOW", planned().declareNoShow(DURING, AFTER));

        Map<String, UnaryOperator<Lesson>> actions = new LinkedHashMap<>();
        actions.put("start", l -> l.start(DURING, AFTER));
        actions.put("complete", l -> l.complete(AFTER, AFTER));
        actions.put("noShow", l -> l.declareNoShow(DURING, AFTER));
        actions.put("cancel", l -> l.cancel());
        actions.put("reschedule", l -> l.reschedule(INSTRUCTOR, vehicle(LicenceCode.B), SLOT, NOW));

        Set<String> allowed = Set.of("PLANNED/start", "PLANNED/noShow", "PLANNED/cancel", "PLANNED/reschedule",
                "IN_PROGRESS/complete");
        states.forEach((state, lesson) -> actions.forEach((name, action) -> {
            String transition = state + "/" + name;
            if (allowed.contains(transition)) {
                assertThat(action.apply(lesson).version()).as(transition).isEqualTo(lesson.version() + 1);
            } else {
                assertThatThrownBy(() -> action.apply(lesson)).as(transition).isInstanceOfSatisfying(
                        DomainException.class, e -> assertThat(e.code()).isEqualTo("INVALID_STATUS_TRANSITION"));
            }
        }));
    }

    @Test
    void planifier_exige_inscription_active_vehicule_compatible_et_date_future() {
        refused("ENROLLMENT_NOT_ACTIVE", () -> Lesson.plan(enrollment("SUBMITTED"), INSTRUCTOR,
                vehicle(LicenceCode.B), SLOT, "Agence", NOW));
        refused("VEHICLE_NOT_COMPATIBLE", () -> Lesson.plan(enrollment("ACTIVE"), INSTRUCTOR,
                vehicle(LicenceCode.A), SLOT, "Agence", NOW));
        refused("SLOT_IN_PAST", () -> Lesson.plan(enrollment("ACTIVE"), INSTRUCTOR, vehicle(LicenceCode.B), SLOT,
                "Agence", START));
    }

    @Test
    void seules_une_seance_faite_ou_une_absence_constatee_consomment_des_minutes() {
        assertThat(planned().consumedMinutes()).isZero();
        assertThat(planned().cancel().consumedMinutes()).isZero();
        assertThat(planned().start(DURING, AFTER).consumedMinutes()).isZero();
        assertThat(planned().start(DURING, AFTER).complete(AFTER, AFTER).consumedMinutes()).isEqualTo(60);
        assertThat(planned().declareNoShow(DURING, AFTER).consumedMinutes()).isEqualTo(60);
    }

    @Test
    void un_signalement_est_possible_jusqu_au_debut_de_la_seance() {
        Lesson lesson = planned();
        AbsenceReport report = AbsenceReport.of(lesson, lesson.student().id(), " Malade ", START.minusMillis(1));
        assertThat(report.reason()).isEqualTo("Malade");
        assertThat(report.lessonStartsAt()).isEqualTo(START);
    }

    @Test
    void les_heures_declarees_doivent_etre_coherentes() {
        refused("EVENT_IN_FUTURE", () -> planned().start(AFTER, DURING));
        refused("COMPLETION_BEFORE_START", () -> planned().start(DURING, AFTER).complete(START, AFTER));
        refused("LESSON_NOT_STARTED_YET", () -> planned().declareNoShow(START.minusSeconds(1), AFTER));
        refused("LESSON_ALREADY_STARTED", () -> planned().requireReportable(START));
        refused("LESSON_NOT_PLANNED", () -> planned().cancel().requireReportable(NOW));
    }
}
