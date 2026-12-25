package com.yowyob.DrissmanBackend.domain.model;

import static com.yowyob.DrissmanBackend.domain.model.EnrollmentProgress.ACTIVE;
import static com.yowyob.DrissmanBackend.domain.model.EnrollmentProgress.COMPLETED;
import static com.yowyob.DrissmanBackend.domain.model.EnrollmentProgress.DRAFT;
import static com.yowyob.DrissmanBackend.domain.model.EnrollmentProgress.INCOMPLETE;
import static com.yowyob.DrissmanBackend.domain.model.EnrollmentProgress.SUBMITTED;
import static com.yowyob.DrissmanBackend.domain.model.EnrollmentProgress.TERMINATED;
import static com.yowyob.DrissmanBackend.domain.model.EnrollmentProgress.VALIDATED;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** EF-ELV-004 : état d'avancement calculé à partir du statut de l'inscription et de celui du dossier. */
class EnrollmentProgressTest {

    /** Attendu pour chaque statut de dossier, dans l'ordre PENDING, UNDER_REVIEW, INCOMPLETE, COMPLETE. */
    private static final Map<EnrollmentStatus, EnrollmentProgress[]> EXPECTED = new EnumMap<>(Map.of(
            EnrollmentStatus.DRAFT, new EnrollmentProgress[] {DRAFT, DRAFT, DRAFT, DRAFT},
            EnrollmentStatus.SUBMITTED, new EnrollmentProgress[] {SUBMITTED, SUBMITTED, INCOMPLETE, VALIDATED},
            EnrollmentStatus.ACTIVE, new EnrollmentProgress[] {ACTIVE, ACTIVE, INCOMPLETE, ACTIVE},
            EnrollmentStatus.TERMINATED, new EnrollmentProgress[] {TERMINATED, TERMINATED, TERMINATED, TERMINATED},
            EnrollmentStatus.COMPLETED, new EnrollmentProgress[] {COMPLETED, COMPLETED, COMPLETED, COMPLETED}));

    @Test
    void chaque_combinaison_a_un_etat_et_un_seul() {
        assertThat(EXPECTED).containsOnlyKeys(EnrollmentStatus.values());
        for (EnrollmentStatus status : EnrollmentStatus.values()) {
            for (FileStatus file : FileStatus.values()) {
                assertThat(EnrollmentProgress.of(status, file)).as(status + " / " + file)
                        .isEqualTo(EXPECTED.get(status)[file.ordinal()]);
            }
        }
    }

    @Test
    void un_dossier_incomplet_passe_devant_l_activation_car_il_demande_une_action() {
        assertThat(EnrollmentProgress.of(EnrollmentStatus.ACTIVE, FileStatus.INCOMPLETE)).isEqualTo(INCOMPLETE);
    }

    @Test
    void valide_signifie_dossier_complet_en_attente_du_premier_paiement() {
        assertThat(EnrollmentProgress.of(EnrollmentStatus.SUBMITTED, FileStatus.COMPLETE)).isEqualTo(VALIDATED);
        assertThat(EnrollmentProgress.of(EnrollmentStatus.ACTIVE, FileStatus.COMPLETE)).isEqualTo(ACTIVE);
    }

    @Test
    void il_n_existe_pas_d_etat_refuse() {
        assertThat(EnrollmentProgress.values()).extracting(Enum::name).doesNotContain("REFUSED");
        assertThat(FileStatus.values()).extracting(Enum::name).doesNotContain("REFUSED");
    }
}
