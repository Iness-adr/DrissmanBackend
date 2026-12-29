package com.yowyob.DrissmanBackend;

import static org.assertj.core.api.Assertions.assertThat;

import com.yowyob.DrissmanBackend.support.Contract;
import com.yowyob.DrissmanBackend.support.Journey;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.reactive.function.BodyInserters;

class DocumentAndEvaluationApiTest extends Journey {

    private Reply upload(School school, String token, String type, String content) {
        return upload(school.enrollment, token, type, content);
    }

    private Reply upload(UUID enrollment, String token, String type, String content) {
        MultipartBodyBuilder form = new MultipartBodyBuilder();
        form.part("file", new ByteArrayResource(content.getBytes(StandardCharsets.ISO_8859_1)) {
            @Override
            public String getFilename() {
                return "piece.pdf";
            }
        });
        form.part("documentType", type);
        String path = "/api/v1/enrollments/" + enrollment + "/documents";
        var result = web.post().uri(path).header("Authorization", "Bearer " + token)
                .body(BodyInserters.fromMultipartData(form.build())).exchange().expectBody().returnResult();
        var json = JSON.readTree(result.getResponseBody());
        Contract.check("POST", path, result.getStatus().value(), json);
        return new Reply(result.getStatus().value(), json, null);
    }

    private Reply decide(UUID document, String token, Map<String, Object> decision) {
        return post("/enrollment-documents/" + document + "/decisions", token, decision);
    }

    @Test
    void la_secretaire_valide_les_pieces_puis_declare_le_dossier_complet() {
        School school = new School();
        String file = "/enrollments/" + school.enrollment + "/documents";
        String complete = "/enrollments/" + school.enrollment + "/file-decisions";
        assertThat(get(file, school.student).body().at("/missing").size()).isEqualTo(3);

        UUID identity = upload(school, school.student, "IDENTITY_DOCUMENT", "%PDF-1.7 identité").id();
        assertThat(KERNEL.calls("POST", "/api/files")).last().satisfies(request -> {
            assertThat(request.uri().getQuery()).contains("documentType=IDENTITY_DOCUMENT", "public=false");
            assertThat(request.headers().get("Authorization")).containsExactly("Bearer " + school.student);
        });
        assertThat(get("/sites/" + school.site + "/enrollments?fileStatus=UNDER_REVIEW", school.secretary)
                .body().at("/totalItems").asInt()).isEqualTo(1);
        refused(decide(identity, school.manager, Map.of("decision", "VALIDATE")), 403, "ACCESS_DENIED");
        refused(decide(identity, school.student, Map.of("decision", "VALIDATE")), 403, "ACCESS_DENIED");
        refused(decide(identity, school.secretary, Map.of("decision", "REJECT")), 422, "REASON_REQUIRED");
        assertThat(decide(identity, school.secretary, Map.of("decision", "REJECT", "reason", "Illisible"))
                .text("/rejectionReason")).isEqualTo("Illisible");
        assertThat(events(identity)).containsExactly("PieceRejetee");
        refused(decide(identity, school.secretary, Map.of("decision", "VALIDATE")), 409, "DOCUMENT_ALREADY_DECIDED");
        assertThat(get(file, school.student).body().at("/missing").size()).isEqualTo(3);

        // Nouvelle version : l'ancienne reste dans l'historique.
        Reply replaced = upload(school, school.student, "IDENTITY_DOCUMENT", "%PDF-1.7 nouvelle");
        assertThat(replaced.body().at("/versionNumber").asInt()).isEqualTo(2);
        UUID medical = upload(school, school.student, "MEDICAL_CERTIFICATE", "\u00FF\u00D8\u00FF jpeg").id();
        UUID photo = upload(school, school.student, "PHOTO", "\u0089PNG image").id();
        String later = LocalDate.now().plusYears(1).toString();
        decide(replaced.id(), school.secretary, Map.of("decision", "VALIDATE", "expiresAt", later));
        decide(medical, school.secretary, Map.of("decision", "VALIDATE"));
        refused(post(complete, school.secretary, Map.of("decision", "COMPLETE")), 422, "DOCUMENTS_NOT_ALL_VALID");
        refused(decide(photo, school.secretary, Map.of("decision", "VALIDATE", "expiresAt", "2020-01-01")), 422,
                "DOCUMENT_EXPIRED");
        decide(photo, school.secretary, Map.of("decision", "VALIDATE"));
        assertThat(get(file, school.secretary).body().at("/documents").size()).isEqualTo(4);
        assertThat(post(complete, school.secretary, Map.of("decision", "COMPLETE")).text("/fileStatus"))
                .isEqualTo("COMPLETE");
        assertThat(events(school.enrollment)).containsExactly("DossierComplet");

        // Une pièce expirée ou une nouvelle version remet le dossier en question.
        sql("UPDATE enrollment_documents SET expires_at = '2020-01-01' WHERE id = ?", replaced.id());
        assertThat(get(file, school.student).text("/expired/0")).isEqualTo("IDENTITY_DOCUMENT");
        refused(post(complete, school.secretary, Map.of("decision", "COMPLETE")), 422, "DOCUMENTS_NOT_ALL_VALID");
        upload(school, school.student, "PHOTO", "\u0089PNG autre");
        assertThat(get("/enrollments/" + school.enrollment, school.student).text("/fileStatus"))
                .isEqualTo("UNDER_REVIEW");
        refused(decide(photo, school.secretary, Map.of("decision", "VALIDATE")), 409, "DOCUMENT_REPLACED");
        // Le dossier ne bloque pas les cours.
        assertThat(school.plan(next(DayOfWeek.MONDAY, 8), 60).status()).isEqualTo(201);
    }

    /** DOM-06 : l'empreinte SHA-256 rend le dépôt idempotent. */
    @Test
    void redeposer_le_meme_fichier_ne_cree_pas_de_nouvelle_version() {
        School school = new School();
        Reply first = upload(school, school.student, "PHOTO", "\u0089PNG même photo");
        int stored = KERNEL.calls("POST", "/api/files").size();

        Reply again = upload(school, school.student, "PHOTO", "\u0089PNG même photo");
        assertThat(again.status()).isEqualTo(201);
        assertThat(again.id()).isEqualTo(first.id());
        assertThat(again.body().at("/versionNumber").asInt()).isEqualTo(1);
        assertThat(KERNEL.calls("POST", "/api/files")).hasSize(stored);

        // Refusé, le même fichier ne revient pas ; un autre fichier crée la version 2.
        decide(first.id(), school.secretary, Map.of("decision", "REJECT", "reason", "Floue"));
        refused(upload(school, school.student, "PHOTO", "\u0089PNG même photo"), 409, "SAME_FILE_ALREADY_REJECTED");
        assertThat(upload(school, school.student, "PHOTO", "\u0089PNG nette").body().at("/versionNumber").asInt())
                .isEqualTo(2);
    }

    /** EF-ELV-004 et EF-SEC-004 : « Incomplet / Non conforme » avec motif, visible par l'élève. */
    @Test
    void un_dossier_incomplet_montre_son_motif_a_l_eleve_sans_bloquer_l_inscription() {
        School school = new School();
        String enrollment = "/enrollments/" + school.enrollment;
        String decision = enrollment + "/file-decisions";
        assertThat(get(enrollment, school.student).text("/progress")).isEqualTo("ACTIVE");

        refused(post(decision, school.secretary, Map.of("decision", "INCOMPLETE")), 422, "REASON_REQUIRED");
        refused(post(decision, school.secretary, Map.of("decision", "INCOMPLETE", "reason", "  ")), 422,
                "REASON_REQUIRED");
        post(decision, school.secretary, Map.of("decision", "INCOMPLETE", "reason", "Certificat médical manquant"));

        Reply seen = get(enrollment, school.student);
        assertThat(seen.text("/status")).isEqualTo("ACTIVE");
        assertThat(seen.text("/fileStatus")).isEqualTo("INCOMPLETE");
        assertThat(seen.text("/progress")).isEqualTo("INCOMPLETE");
        assertThat(seen.text("/fileDecisionReason")).isEqualTo("Certificat médical manquant");
        assertThat(get("/sites/" + school.site + "/enrollments?fileStatus=INCOMPLETE", school.secretary)
                .body().at("/totalItems").asInt()).isEqualTo(1);

        // Une nouvelle pièce relance la vérification : l'élève redevient « Actif ».
        upload(school, school.student, "MEDICAL_CERTIFICATE", "%PDF-1.7 certificat");
        Reply after = get(enrollment, school.student);
        assertThat(after.text("/fileStatus")).isEqualTo("UNDER_REVIEW");
        assertThat(after.text("/progress")).isEqualTo("ACTIVE");
    }

    /** Décision d'équipe : le dossier se dépose une fois l'inscription active et toutes les tranches payées. */
    @Test
    void le_dossier_se_depose_une_fois_l_inscription_active_et_toutes_les_tranches_payees() {
        String student = person();
        OwnedSchool school = new OwnedSchool();
        UUID offer = school.publish(5);
        UUID enrollment = submitted(student, offer);
        refused(upload(enrollment, student, "PHOTO", "%PDF photo"), 422, "ENROLLMENT_NOT_ACTIVE");

        operator(pay(student, enrollment, 1).id(), "SUCCEEDED");
        assertThat(status(student, enrollment)).isEqualTo("ACTIVE");
        refused(upload(enrollment, student, "PHOTO", "%PDF photo"), 422, "INSTALLMENTS_NOT_PAID");

        operator(pay(student, enrollment, 2).id(), "SUCCEEDED");
        assertThat(upload(enrollment, student, "PHOTO", "%PDF photo").body().at("/versionNumber").asInt())
                .isEqualTo(1);

        // Événements des contextes 3, 4 et 5, écrits dans l'outbox avec la donnée qu'ils décrivent.
        assertThat(events(offer)).containsExactly("OffrePubliee");
        assertThat(events(enrollment)).containsExactly("ContratSigne", "InscriptionValidee", "CreanceSoldee");
        assertThat(query("SELECT payload->>'termsVersion' FROM outbox_events WHERE aggregate_id = ?"
                + " AND event_type = 'ContratSigne'", enrollment)).containsExactly("2026-01");
    }

    @Test
    void une_piece_est_controlee_et_reste_privee() {
        School school = new School();
        int stored = KERNEL.calls("POST", "/api/files").size();
        refused(upload(school, school.student, "PHOTO", "<script>alert(1)</script>"), 422, "UNSUPPORTED_FILE_TYPE");
        refused(upload(school, school.student, "PHOTO", ""), 400, "EMPTY_FILE");
        refused(upload(school, school.student, "PERMIS", "%PDF"), 400, "INVALID_DOCUMENT_TYPE");
        refused(upload(school, school.student, "PHOTO", "%PDF" + "x".repeat(10 * 1024 * 1024)), 413,
                "FILE_TOO_LARGE");
        refused(upload(school, school.manager, "PHOTO", "%PDF"), 404, "NOT_FOUND");
        assertThat(KERNEL.calls("POST", "/api/files")).hasSize(stored);

        // Fichier de 5 Mo : au-delà de la limite par défaut de 256 Ko de WebClient.
        String content = "%PDF" + "x".repeat(5 * 1024 * 1024);
        UUID document = upload(school, school.student, "PHOTO", content).id();
        String path = "/enrollment-documents/" + document + "/content";
        web.get().uri("/api/v1" + path).header("Authorization", "Bearer " + school.secretary).exchange()
                .expectStatus().isOk().expectHeader().contentType(MediaType.APPLICATION_OCTET_STREAM)
                .expectHeader().value("Content-Disposition", v -> assertThat(v).startsWith("attachment"))
                .expectBody(String.class).isEqualTo(content);
        refused(get(path, school.instructor), 404, "NOT_FOUND");
        refused(get(path, new School().secretary), 404, "NOT_FOUND");
    }

    @Test
    void le_moniteur_evalue_une_seance_terminee_et_rectifie_avec_motif() {
        School school = new School();
        UUID lesson = school.plan(next(DayOfWeek.MONDAY, 8), 60).id();
        String path = "/lessons/" + lesson + "/evaluation";
        Map<String, Object> marks = Map.of("vehicleKnowledge", 4, "traffic", 5.5, "parking", 3, "observations",
                "Créneau à revoir");
        refused(post(path, school.instructor, marks, "Idempotency-Key", UUID.randomUUID().toString()), 409,
                "LESSON_NOT_COMPLETED");
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        sql("UPDATE lessons SET starts_at = now() - interval '2 hours', ends_at = now() - interval '1 hour'"
                + " WHERE id = ?", lesson);
        school.execute(lesson, "start", now.minusSeconds(7000), school.instructor);
        school.execute(lesson, "completion", now.minusSeconds(3000), school.instructor);

        refused(post(path, school.manager, marks, "Idempotency-Key", UUID.randomUUID().toString()), 404, "NOT_FOUND");
        refused(post(path, school.instructor, Map.of("vehicleKnowledge", 6, "traffic", 1, "parking", 1),
                "Idempotency-Key", UUID.randomUUID().toString()), 400, "VALIDATION_ERROR");
        Reply evaluation = post(path, school.instructor, marks, "Idempotency-Key", UUID.randomUUID().toString());
        assertThat(evaluation.status()).isEqualTo(201);
        assertThat(evaluation.body().at("/total").asDouble()).isEqualTo(12.5);
        // 12,5/20 mais créneau sous 3,5/7 : note éliminatoire.
        assertThat(evaluation.body().at("/thresholdsMet").asBoolean()).isFalse();
        refused(post(path, school.instructor, marks, "Idempotency-Key", UUID.randomUUID().toString()), 409,
                "EVALUATION_ALREADY_EXISTS");

        String corrections = "/evaluations/" + evaluation.id() + "/corrections";
        refused(post(corrections, school.instructor, marks), 400, "VALIDATION_ERROR");
        assertThat(post(corrections, school.instructor, Map.of("vehicleKnowledge", 4, "traffic", 5.5, "parking", 4,
                "reason", "Erreur de saisie")).body().at("/versionNumber").asInt()).isEqualTo(2);
        Reply history = get("/enrollments/" + school.enrollment + "/evaluations", school.student);
        assertThat(history.body().at("/totalItems").asInt()).isEqualTo(1);
        assertThat(history.body().at("/items/0/thresholdsMet").asBoolean()).isTrue();
        assertThat(get("/enrollments/" + school.enrollment + "/evaluations", school.instructor).status())
                .isEqualTo(200);
        assertThat(query("SELECT count(*) FROM evaluations WHERE id = ?", evaluation.id())).containsExactly(2L);
        refused(get("/enrollments/" + school.enrollment + "/evaluations", KERNEL.token(UUID.randomUUID(), school.org,
                school.site, INSTRUCTOR)), 404, "NOT_FOUND");
    }
}
