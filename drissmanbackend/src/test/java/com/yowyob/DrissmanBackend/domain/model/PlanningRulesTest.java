package com.yowyob.DrissmanBackend.domain.model;

import static com.yowyob.DrissmanBackend.domain.model.Fixtures.INSTRUCTOR;
import static com.yowyob.DrissmanBackend.domain.model.Fixtures.START;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yowyob.DrissmanBackend.domain.model.QuotaMovement.Training;
import com.yowyob.DrissmanBackend.domain.model.QuotaMovement.Type;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlanningRulesTest {

    @Test
    void le_solde_se_deduit_des_mouvements_et_des_seances() {
        List<QuotaMovement> movements = List.of(movement(Type.CREDIT, Training.PRACTICE, 600),
                movement(Type.CREDIT, Training.THEORY, 900), movement(Type.DEBIT, Training.PRACTICE, 60),
                movement(Type.DEBIT, Training.PRACTICE, 60));
        QuotaBalance balance = QuotaBalance.of(movements, Training.PRACTICE,
                Map.of(LessonStatus.PLANNED, 120, LessonStatus.COMPLETED, 60, LessonStatus.ABSENT, 60));
        assertThat(balance).isEqualTo(new QuotaBalance(600, 120, 60, 60, 120, 480));
        assertThat(balance.schedulable()).isEqualTo(360);
        balance.requireSchedulable(360);
        assertThatThrownBy(() -> balance.requireSchedulable(361)).isInstanceOf(DomainException.class);
    }

    private static QuotaMovement movement(Type type, Training training, int minutes) {
        return new QuotaMovement(UUID.randomUUID(), type, training, minutes, null, Instant.EPOCH);
    }

    @Test
    void un_creneau_propose_est_libre_pour_les_trois_ressources() {
        UUID student = UUID.randomUUID();
        UUID busyCar = UUID.randomUUID();
        UUID freeCar = UUID.randomUUID();
        // Jeudi 5 mars 2026, 8 h à 11 h à Douala, soit 7 h à 10 h UTC.
        Instant seven = Instant.parse("2026-03-05T07:00:00Z");
        Map<PersonRef, List<WeeklySlot>> instructors = Map.of(INSTRUCTOR,
                List.of(new WeeklySlot(DayOfWeek.THURSDAY, LocalTime.of(8, 0), LocalTime.of(11, 0))));
        Map<UUID, List<TimeSlot>> busy = Map.of(
                student, List.of(new TimeSlot(seven, seven.plusSeconds(1800))),
                INSTRUCTOR.id(), List.of(new TimeSlot(seven.plusSeconds(9000), seven.plusSeconds(10800))),
                busyCar, List.of(new TimeSlot(seven, seven.plusSeconds(10800))));
        TimeSlot window = new TimeSlot(seven.minusSeconds(86400), seven.plusSeconds(86400));

        List<AvailableSlot> found = SlotFinder.find(student, instructors, List.of(busyCar, freeCar), busy, window, 60,
                10);

        assertThat(found).extracting(AvailableSlot::startsAt).containsExactly(seven.plusSeconds(1800),
                seven.plusSeconds(3600), seven.plusSeconds(5400));
        assertThat(found).extracting(AvailableSlot::vehicleId).containsOnly(freeCar);
        assertThat(SlotFinder.find(student, instructors, List.of(freeCar), busy, window, 60, 1)).hasSize(1);
    }

    @Test
    void deux_creneaux_qui_se_suivent_ne_se_chevauchent_pas() {
        TimeSlot first = new TimeSlot(START, START.plusSeconds(3600));
        assertThat(first.overlaps(new TimeSlot(START.plusSeconds(3600), START.plusSeconds(7200)))).isFalse();
        assertThat(first.overlaps(new TimeSlot(START.plusSeconds(3540), START.plusSeconds(7200)))).isTrue();
        assertThatThrownBy(() -> new TimeSlot(START, START)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new TimeSlot(START, START.plusSeconds(90))).isInstanceOf(DomainException.class);
    }

    @Test
    void une_immatriculation_est_normalisee() {
        assertThat(Vehicle.normalizeRegistration(" lt-123 ab ")).isEqualTo("LT123AB");
        assertThatThrownBy(() -> Vehicle.normalizeRegistration(" - ")).isInstanceOf(DomainException.class);
    }
}
