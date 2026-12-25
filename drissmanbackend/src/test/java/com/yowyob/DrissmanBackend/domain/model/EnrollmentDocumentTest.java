package com.yowyob.DrissmanBackend.domain.model;

import static com.yowyob.DrissmanBackend.domain.model.Fixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yowyob.DrissmanBackend.domain.model.EnrollmentDocument.Status;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** DOM-06 : empreinte SHA-256 et redépôt idempotent d'une pièce. */
class EnrollmentDocumentTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);
    private static final String HASH = EnrollmentDocument.fingerprint("photo".getBytes(StandardCharsets.UTF_8));

    private static EnrollmentDocument doc(DocumentType type, int version, String sha256, Status status,
            LocalDate expiresAt) {
        return new EnrollmentDocument(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), type, version, UUID.randomUUID(), "piece.png", sha256, status, null, expiresAt,
                NOW);
    }

    @Test
    void l_empreinte_est_le_sha256_hexadecimal_du_contenu() {
        assertThat(EnrollmentDocument.fingerprint("abc".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(HASH).hasSize(64).matches("[0-9a-f]+");
    }

    @Test
    void le_meme_fichier_que_la_derniere_version_la_renvoie() {
        EnrollmentDocument pending = doc(DocumentType.PHOTO, 1, HASH, Status.PENDING, null);
        assertThat(EnrollmentDocument.sameAsLatest(List.of(pending), DocumentType.PHOTO, HASH, TODAY))
                .contains(pending);
        EnrollmentDocument valid = doc(DocumentType.PHOTO, 2, HASH, Status.VALID, TODAY.plusYears(1));
        assertThat(EnrollmentDocument.sameAsLatest(List.of(pending, valid), DocumentType.PHOTO, HASH, TODAY))
                .contains(valid);
    }

    @Test
    void un_contenu_nouveau_ou_un_autre_type_cree_une_version() {
        EnrollmentDocument photo = doc(DocumentType.PHOTO, 1, HASH, Status.PENDING, null);
        assertThat(EnrollmentDocument.sameAsLatest(List.of(photo), DocumentType.PHOTO, "0".repeat(64), TODAY))
                .isEmpty();
        assertThat(EnrollmentDocument.sameAsLatest(List.of(photo), DocumentType.IDENTITY_DOCUMENT, HASH, TODAY))
                .isEmpty();
        // Seule la dernière version compte : revenir à un ancien fichier est un nouveau dépôt.
        EnrollmentDocument newer = doc(DocumentType.PHOTO, 2, "1".repeat(64), Status.PENDING, null);
        assertThat(EnrollmentDocument.sameAsLatest(List.of(photo, newer), DocumentType.PHOTO, HASH, TODAY))
                .isEmpty();
        // Pièce déposée avant l'empreinte.
        EnrollmentDocument legacy = doc(DocumentType.PHOTO, 1, null, Status.PENDING, null);
        assertThat(EnrollmentDocument.sameAsLatest(List.of(legacy), DocumentType.PHOTO, HASH, TODAY)).isEmpty();
    }

    @Test
    void un_fichier_refuse_ou_expire_ne_peut_pas_etre_redepose() {
        for (EnrollmentDocument rejected : List.of(doc(DocumentType.PHOTO, 1, HASH, Status.REFUSED, null),
                doc(DocumentType.PHOTO, 1, HASH, Status.VALID, TODAY.minusDays(1)))) {
            assertThatThrownBy(() -> EnrollmentDocument.sameAsLatest(List.of(rejected), DocumentType.PHOTO, HASH,
                    TODAY)).isInstanceOfSatisfying(DomainException.class,
                            e -> assertThat(e.code()).isEqualTo("SAME_FILE_ALREADY_REJECTED"));
        }
    }
}
