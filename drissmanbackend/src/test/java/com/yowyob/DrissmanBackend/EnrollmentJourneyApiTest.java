package com.yowyob.DrissmanBackend;

import static org.assertj.core.api.Assertions.assertThat;

import com.yowyob.DrissmanBackend.application.port.in.PayUseCase;
import com.yowyob.DrissmanBackend.support.Journey;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

class EnrollmentJourneyApiTest extends Journey {

    @Autowired
    private PayUseCase payments;

    /** Tout le parcours, sans aucune écriture directe en base. */
    @Test
    void de_la_creation_de_l_auto_ecole_a_la_premiere_seance() {
        OwnedSchool school = new OwnedSchool();
        UUID offer = school.publish(10);

        // Visiteur, sans jeton.
        Reply seen = get("/public/offers/" + offer, null);
        assertThat(seen.body().at("/totalPrice/amount").asLong()).isEqualTo(120_000);
        assertThat(seen.text("/requiredDocuments/0")).isEqualTo("IDENTITY_DOCUMENT");
        assertThat(seen.text("/refundPolicy")).contains("Aucun remboursement");

        // Élève : devis, inscription, confirmation.
        String student = person();
        Reply quote = post("/quotes", student, Map.of("offerId", offer), key());
        assertThat(quote.body().at("/total/amount").asLong()).isEqualTo(120_000);
        UUID enrollment = post("/enrollments", student, Map.of("quoteId", quote.id()), key()).id();
        assertThat(get("/me/enrollments", student).text("/items/0/status")).isEqualTo("DRAFT");
        // Brouillon : pas encore d'échéance, donc pas d'état de règlement.
        assertThat(get("/enrollments/" + enrollment + "/account", student).body().has("settlementStatus")).isFalse();
        assertThat(submit(student, enrollment).text("/status")).isEqualTo("SUBMITTED");
        Reply account = get("/enrollments/" + enrollment + "/account", student);
        assertThat(account.body().at("/balance/amount").asLong()).isEqualTo(120_000);
        assertThat(account.text("/settlementStatus")).isEqualTo("INITIATED");
        assertThat(account.text("/installments/0/status")).isEqualTo("DUE");

        // Le paiement est en cours : rien n'est encore ouvert.
        Reply payment = pay(student, enrollment, 1);
        assertThat(payment.status()).isEqualTo(201);
        assertThat(payment.text("/status")).isEqualTo("PENDING");
        assertThat(order(payment.id())).containsEntry("amount", 70_000).containsEntry("currency", "XAF")
                .containsEntry("provider", "MYCOOLPAY").containsEntry("payerReference", "+237690000000");
        assertThat(status(student, enrollment)).isEqualTo("SUBMITTED");

        // Confirmation : activation immédiate, sans action du gérant ni pièce déposée.
        operator(payment.id(), "SUCCEEDED");
        Reply active = get("/enrollments/" + enrollment, student);
        assertThat(active.text("/status")).isEqualTo("ACTIVE");
        assertThat(active.text("/fileStatus")).isEqualTo("PENDING");
        Reply quotas = get("/enrollments/" + enrollment + "/quotas", student);
        assertThat(quotas.body().at("/practice/remainingMinutes").asInt()).isEqualTo(1200);
        assertThat(quotas.body().at("/theory/remainingMinutes").asInt()).isEqualTo(600);
        Reply partial = get("/enrollments/" + enrollment + "/account", student);
        assertThat(partial.body().at("/paid/amount").asLong()).isEqualTo(70_000);
        assertThat(partial.body().at("/balance/amount").asLong()).isEqualTo(50_000);
        assertThat(partial.text("/settlementStatus")).isEqualTo("PARTIALLY_SETTLED");
        assertThat(query("SELECT count(*) FROM lessons WHERE enrollment_id = ?", enrollment)).containsExactly(0L);

        // Le propriétaire gère lui-même : moniteur, véhicule, séance.
        UUID instructor = UUID.randomUUID();
        KERNEL.employees.add(Map.of("id", UUID.randomUUID().toString(), "organizationId", school.org.toString(),
                "userId", instructor.toString(), "firstName", "Moniteur", "lastName", "Un", "agencyId",
                school.site.toString(), "status", "ACTIVE"));
        refused(put("/enrollments/" + enrollment + "/instructor", school.owner, Map.of("instructorId", instructor)),
                422, "INSTRUCTOR_NOT_QUALIFIED");
        put("/sites/" + school.site + "/instructors/" + instructor + "/licence-categories", school.owner,
                Map.of("licenceCategories", List.of("B")));
        assertThat(put("/enrollments/" + enrollment + "/instructor", school.owner, Map.of("instructorId", instructor))
                .text("/instructor/displayName")).isEqualTo("Moniteur Un");
        UUID vehicle = post("/sites/" + school.site + "/vehicles", school.owner, Map.of("registration",
                "LT" + UUID.randomUUID().toString().substring(0, 8), "licenceCategories", List.of("B"))).id();
        Instant monday = next(DayOfWeek.MONDAY, 8);
        Reply lesson = post("/sites/" + school.site + "/lessons", school.owner, Map.of("enrollmentId", enrollment,
                "instructorId", instructor, "vehicleId", vehicle, "startsAt", monday.toString(), "endsAt",
                monday.plusSeconds(3600).toString(), "meetingPoint", "Agence"), key());
        assertThat(lesson.status()).isEqualTo(201);
        assertThat(query("SELECT actor_role FROM audit_events WHERE resource_id = ?", lesson.id()))
                .containsExactly("SUPER_GERANT");
        // Le moniteur affecté suit les minutes de son élève.
        String teacher = KERNEL.token(instructor, school.org, school.site, INSTRUCTOR);
        assertThat(get("/enrollments/" + enrollment + "/quotas", teacher).status()).isEqualTo(200);

        // Deuxième tranche : soldé, sans second crédit de minutes.
        operator(pay(student, enrollment, 2).id(), "SUCCEEDED");
        Reply settled = get("/enrollments/" + enrollment + "/account", student);
        assertThat(settled.body().at("/balance/amount").asLong()).isZero();
        assertThat(settled.text("/settlementStatus")).isEqualTo("SETTLED");
        assertThat(query("SELECT count(*) FROM quota_movements WHERE enrollment_id = ?", enrollment))
                .containsExactly(2L);
    }

    @Test
    void une_confirmation_rejouee_ou_simultanee_n_active_qu_une_fois() {
        String student = person();
        UUID enrollment = submitted(student, new OwnedSchool().publish(5));
        UUID payment = pay(student, enrollment, 1).id();
        order(payment).put("status", "PAID");
        List<CompletableFuture<Void>> calls = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            calls.add(CompletableFuture.runAsync(() -> assertThat(post("/integrations/payment-notifications", null,
                    Map.of("orderId", order(payment).get("id"))).status()).isEqualTo(202)));
        }
        calls.forEach(CompletableFuture::join);
        assertThat(status(student, enrollment)).isEqualTo("ACTIVE");
        assertThat(query("SELECT count(*) FROM quota_movements WHERE enrollment_id = ?", enrollment))
                .containsExactly(2L);
        assertThat(events(payment)).containsExactly("PaiementConfirme");
        refused(pay(student, enrollment, 1), 409, "INSTALLMENT_ALREADY_PAID");
    }

    /** Contexte 5 : chaque encaissement est annoncé une fois, la créance soldée seulement après la dernière tranche. */
    @Test
    void les_evenements_de_paiement_suivent_l_echeancier() {
        OwnedSchool school = new OwnedSchool();
        UUID studentId = UUID.randomUUID();
        String student = KERNEL.token(studentId, null, null, List.of());
        UUID enrollment = submitted(student, school.publish(5));
        String installment = installment(student, enrollment, 1);
        UUID first = pay(student, enrollment, 1).id();
        assertThat(events(first)).isEmpty();
        operator(first, "SUCCEEDED");
        assertThat(events(first)).containsExactly("PaiementConfirme");
        assertThat(events(enrollment)).containsExactly("ContratSigne", "InscriptionValidee");
        assertThat(payload(first, "PaiementConfirme")).isEqualTo(Map.of("paymentId", first.toString(), "enrollmentId",
                enrollment.toString(), "installmentId", installment, "studentId", studentId.toString(), "siteId",
                school.site.toString(), "amount", "70000", "currency", "XAF"));
        assertThat(query("SELECT context || '/' || aggregate_type || '/' || organization_id FROM outbox_events"
                + " WHERE aggregate_id = ?", first)).containsExactly("FACTURATION/PAYMENT/" + school.org);

        UUID second = pay(student, enrollment, 2).id();
        operator(second, "SUCCEEDED");
        operator(second, "SUCCEEDED");
        assertThat(events(second)).containsExactly("PaiementConfirme");
        assertThat(events(enrollment)).containsExactly("ContratSigne", "InscriptionValidee", "CreanceSoldee");
        assertThat(payload(enrollment, "CreanceSoldee")).isEqualTo(Map.of("enrollmentId", enrollment.toString(),
                "studentId", studentId.toString(), "siteId", school.site.toString(), "amount", "120000", "currency",
                "XAF"));
    }

    @Test
    void un_paiement_en_une_fois_solde_la_creance_et_active_l_inscription() {
        Map<String, Object> body = offerBody(5);
        body.put("installments", List.of(Map.of("rank", 1, "amount", money(120_000), "dueDaysAfterSubmission", 0)));
        String student = person();
        UUID enrollment = submitted(student, new OwnedSchool().publish(body));
        UUID payment = pay(student, enrollment, 1).id();
        operator(payment, "SUCCEEDED");
        assertThat(status(student, enrollment)).isEqualTo("ACTIVE");
        assertThat(events(payment)).containsExactly("PaiementConfirme");
        assertThat(events(enrollment)).containsExactly("ContratSigne", "CreanceSoldee", "InscriptionValidee");
    }

    /** Données d'un événement, lues comme du texte. */
    private static Map<String, Object> payload(UUID aggregate, String type) {
        Map<String, Object> data = new HashMap<>();
        for (Object key : query("SELECT jsonb_object_keys(payload) FROM outbox_events WHERE aggregate_id = ?"
                + " AND event_type = ?", aggregate, type)) {
            data.put(key.toString(), query("SELECT payload->>? FROM outbox_events WHERE aggregate_id = ?"
                    + " AND event_type = ?", key, aggregate, type).get(0));
        }
        return data;
    }

    @Test
    void une_notification_mensongere_n_active_rien() {
        String student = person();
        UUID enrollment = submitted(student, new OwnedSchool().publish(5));
        UUID payment = pay(student, enrollment, 1).id();
        // L'ordre est toujours en attente dans le Kernel : la notification seule ne vaut rien.
        assertThat(post("/integrations/payment-notifications", null, Map.of("orderId", order(payment).get("id")))
                .status()).isEqualTo(202);
        assertThat(status(student, enrollment)).isEqualTo("SUBMITTED");
        assertThat(post("/integrations/payment-notifications", null, Map.of("orderId", "ord-inconnu")).status())
                .isEqualTo(202);
        // Statut inconnu, puis montant différent.
        operator(payment, "QUELQUE_CHOSE");
        assertThat(status(student, enrollment)).isEqualTo("SUBMITTED");
        order(payment).put("amount", 100);
        operator(payment, "SUCCEEDED");
        assertThat(status(student, enrollment)).isEqualTo("SUBMITTED");
        order(payment).put("amount", 70_000);
        order(payment).put("currency", "EUR");
        operator(payment, "SUCCEEDED");
        assertThat(status(student, enrollment)).isEqualTo("SUBMITTED");
        assertThat(get("/payments/" + payment, student).text("/status")).isEqualTo("PENDING");
        assertThat(events(payment)).isEmpty();
    }

    @Test
    void sans_notification_la_verification_reguliere_active_quand_meme() {
        String student = person();
        UUID enrollment = submitted(student, new OwnedSchool().publish(5));
        UUID payment = pay(student, enrollment, 1).id();
        order(payment).put("status", "COMPLETED");
        sql("UPDATE payment_tracking SET checked_at = now() - interval '1 hour' WHERE payment_id = ?", payment);
        payments.reconcile().block();
        assertThat(status(student, enrollment)).isEqualTo("ACTIVE");
    }

    @Test
    void un_paiement_abandonne_rend_la_place_apres_24_heures() {
        UUID offer = new OwnedSchool().publish(1);
        String student = person();
        UUID enrollment = submitted(student, offer);
        UUID payment = pay(student, enrollment, 1).id();
        String other = person();
        refused(post("/quotes", other, Map.of("offerId", offer), key()), 409, "OFFER_NOT_AVAILABLE");
        sql("UPDATE payment_tracking SET checked_at = now() - interval '1 hour' WHERE payment_id = ?", payment);
        sql("UPDATE payments SET created_at = now() - interval '25 hours' WHERE id = ?", payment);
        payments.reconcile().block();
        assertThat(get("/payments/" + payment, student).text("/status")).isEqualTo("FAILED");
        assertThat(post("/quotes", other, Map.of("offerId", offer), key()).status()).isEqualTo(201);
    }

    /** Paiement laissé sans réponse plus de 24 heures. */
    private UUID abandoned(String student, UUID enrollment) {
        UUID payment = pay(student, enrollment, 1).id();
        sql("UPDATE payment_tracking SET checked_at = now() - interval '1 hour' WHERE payment_id = ?", payment);
        sql("UPDATE payments SET created_at = now() - interval '25 hours' WHERE id = ?", payment);
        payments.reconcile().block();
        assertThat(get("/payments/" + payment, student).text("/status")).isEqualTo("FAILED");
        return payment;
    }

    @Test
    void un_paiement_confirme_en_retard_active_l_eleve_s_il_reste_une_place() {
        OwnedSchool school = new OwnedSchool();
        UUID offer = school.publish(2);
        // Par notification.
        String first = person();
        UUID one = submitted(first, offer);
        UUID late = abandoned(first, one);
        operator(late, "SUCCEEDED");
        operator(late, "SUCCEEDED");
        assertThat(status(first, one)).isEqualTo("ACTIVE");
        assertThat(get("/payments/" + late, first).body().has("failureReason")).isFalse();
        assertThat(query("SELECT count(*) FROM quota_movements WHERE enrollment_id = ?", one)).containsExactly(2L);

        // Sans notification : la vérification continue, une fois par heure.
        String second = person();
        UUID two = submitted(second, offer);
        UUID silent = abandoned(second, two);
        order(silent).put("status", "SUCCEEDED");
        sql("UPDATE payment_tracking SET checked_at = now() - interval '50 minutes' WHERE payment_id = ?", silent);
        payments.reconcile().block();
        assertThat(status(second, two)).isEqualTo("SUBMITTED");
        sql("UPDATE payment_tracking SET checked_at = now() - interval '61 minutes' WHERE payment_id = ?", silent);
        payments.reconcile().block();
        assertThat(status(second, two)).isEqualTo("ACTIVE");
        assertThat(get("/offers/" + offer, school.owner).body().at("/enrolledCount").asInt()).isEqualTo(2);
    }

    @Test
    void un_paiement_tardif_sans_place_est_signale_au_gerant() {
        OwnedSchool school = new OwnedSchool();
        UUID offer = school.publish(1);
        String late = person();
        UUID enrollment = submitted(late, offer);
        UUID payment = abandoned(late, enrollment);
        String other = person();
        operator(pay(other, submitted(other, offer), 1).id(), "SUCCEEDED");

        operator(payment, "SUCCEEDED");
        assertThat(status(late, enrollment)).isEqualTo("SUBMITTED");
        Reply seen = get("/payments/" + payment, late);
        assertThat(seen.text("/status")).isEqualTo("UNALLOCATED");
        assertThat(seen.text("/failureReason")).isNotBlank();
        assertThat(get("/offers/" + offer, school.owner).body().at("/enrolledCount").asInt()).isEqualTo(1);
        assertThat(get("/enrollments/" + enrollment + "/account", late).body().at("/paid/amount").asLong()).isZero();

        String path = "/sites/" + school.site + "/payments";
        Reply toHandle = get(path + "?status=UNALLOCATED", school.owner);
        assertThat(toHandle.body().at("/totalItems").asInt()).isEqualTo(1);
        assertThat(toHandle.text("/items/0/id")).isEqualTo(payment.toString());
        assertThat(get(path, school.owner).body().at("/totalItems").asInt()).isEqualTo(2);
        String today = LocalDate.now(ZoneId.of("Africa/Douala")).toString();
        assertThat(get(path + "?from=" + today + "&to=" + today, school.owner).body().at("/totalItems").asInt())
                .isEqualTo(1);
        refused(get(path, KERNEL.token(UUID.randomUUID(), school.org, school.site, INSTRUCTOR)), 403,
                "ACCESS_DENIED");
        refused(get(path, new OwnedSchool().owner), 403, "ACCESS_DENIED");
    }

    @Test
    void un_double_paiement_et_une_seconde_inscription_active_sont_signales() {
        OwnedSchool school = new OwnedSchool();
        String student = person();
        UUID enrollment = submitted(student, school.publish(5));
        UUID first = abandoned(student, enrollment);
        // Il repaie ; l'ancien paiement est confirmé avant le nouveau.
        UUID second = pay(student, enrollment, 1).id();
        operator(first, "SUCCEEDED");
        assertThat(status(student, enrollment)).isEqualTo("ACTIVE");
        operator(second, "SUCCEEDED");
        assertThat(get("/payments/" + second, student).text("/status")).isEqualTo("UNALLOCATED");
        assertThat(events(first)).containsExactly("PaiementConfirme");
        assertThat(events(second)).isEmpty();
        assertThat(get("/enrollments/" + enrollment + "/account", student).body().at("/paid/amount").asLong())
                .isEqualTo(70_000);
        assertThat(query("SELECT count(*) FROM quota_movements WHERE enrollment_id = ?", enrollment))
                .containsExactly(2L);

        String other = person();
        UUID here = submitted(other, school.publish(5));
        UUID late = abandoned(other, here);
        operator(pay(other, submitted(other, school.publish(5)), 1).id(), "SUCCEEDED");
        operator(late, "SUCCEEDED");
        assertThat(get("/payments/" + late, other).text("/status")).isEqualTo("UNALLOCATED");
        assertThat(status(other, here)).isEqualTo("SUBMITTED");
        // L'activation refusée annule aussi l'événement déjà écrit dans la transaction.
        assertThat(events(late)).isEmpty();

        String leaver = person();
        UUID left = submitted(leaver, school.publish(5));
        UUID afterwards = abandoned(leaver, left);
        post("/enrollments/" + left + "/termination", school.owner, Map.of("reason", "Doublon"));
        operator(afterwards, "SUCCEEDED");
        assertThat(get("/payments/" + afterwards, leaver).text("/status")).isEqualTo("UNALLOCATED");
        assertThat(status(leaver, left)).isEqualTo("TERMINATED");
    }

    @Test
    void un_paiement_refuse_peut_etre_recommence() {
        String student = person();
        UUID enrollment = submitted(student, new OwnedSchool().publish(1));
        UUID first = pay(student, enrollment, 1).id();
        refused(pay(student, enrollment, 1), 409, "PAYMENT_IN_PROGRESS");
        refused(pay(student, enrollment, 2), 409, "PREVIOUS_INSTALLMENT_DUE");
        operator(first, "FAILED");
        assertThat(get("/payments/" + first, student).text("/failureReason")).isNotBlank();
        assertThat(events(first)).isEmpty();
        assertThat(status(student, enrollment)).isEqualTo("SUBMITTED");
        operator(pay(student, enrollment, 1).id(), "SUCCESS");
        assertThat(status(student, enrollment)).isEqualTo("ACTIVE");
        assertThat(get("/enrollments/" + enrollment + "/payments", student).body().at("/totalItems").asInt())
                .isEqualTo(2);
    }

    @Test
    void la_derniere_place_ne_se_vend_qu_une_fois() {
        OwnedSchool school = new OwnedSchool();
        UUID offer = school.publish(1);
        List<String> students = List.of(person(), person(), person(), person());
        List<UUID> enrollments = students.stream().map(s -> submitted(s, offer)).toList();
        List<CompletableFuture<Reply>> calls = new ArrayList<>();
        for (int i = 0; i < students.size(); i++) {
            int n = i;
            calls.add(CompletableFuture.supplyAsync(() -> pay(students.get(n), enrollments.get(n), 1)));
        }
        List<Integer> results = calls.stream().map(c -> c.join().status()).sorted().toList();
        assertThat(results).containsExactly(201, 409, 409, 409);
        assertThat(get("/offers/" + offer, school.owner).body().at("/enrolledCount").asInt()).isEqualTo(1);
        // Complète : elle disparaît de la vitrine.
        refused(get("/public/offers/" + offer, null), 404, "NOT_FOUND");
    }

    @Test
    void une_seule_inscription_active_par_permis_et_on_le_sait_avant_de_payer() {
        String student = person();
        UUID first = submitted(student, new OwnedSchool().publish(5));
        UUID second = submitted(student, new OwnedSchool().publish(5));
        operator(pay(student, first, 1).id(), "SUCCEEDED");
        int orders = KERNEL.orders.size();
        refused(pay(student, second, 1), 409, "ENROLLMENT_ALREADY_ACTIVE");
        assertThat(KERNEL.orders).hasSize(orders);
    }

    @Test
    void kernel_en_panne_la_meme_demande_reprend_sans_double_paiement() {
        String student = person();
        UUID enrollment = submitted(student, new OwnedSchool().publish(5));
        String[] key = key();
        Map<String, Object> body = Map.of("installmentId", installment(student, enrollment, 1), "method",
                "MTN_MOBILE_MONEY", "phone", "670000000");
        String path = "/enrollments/" + enrollment + "/payments";
        KERNEL.failures.put("/api/payments/orders", 503);
        refused(post(path, student, body, key), 502, "KERNEL_ERROR");
        KERNEL.failures.clear();
        Reply resumed = post(path, student, body, key);
        assertThat(resumed.status()).isEqualTo(201);
        assertThat(post(path, student, body, key).id()).isEqualTo(resumed.id());
        assertThat(KERNEL.orders.values().stream().filter(o -> resumed.id().toString()
                .equals(o.get("idempotencyKey")))).hasSize(1);

        // Refus net du Kernel : le paiement échoue et la place est rendue.
        operator(resumed.id(), "CANCELLED");
        KERNEL.failures.put("/api/payments/orders", 422);
        assertThat(pay(student, enrollment, 1).text("/status")).isEqualTo("FAILED");
        KERNEL.failures.clear();
        assertThat(query("SELECT seat_held FROM enrollments WHERE id = ?", enrollment)).containsExactly(false);
    }

    @Test
    void le_gerant_annule_une_inscription_sans_remboursement() {
        School school = new School();
        UUID lesson = school.plan(next(DayOfWeek.MONDAY, 8), 60).id();
        refused(post("/enrollments/" + school.enrollment + "/termination", school.student,
                Map.of("reason", "Je pars")), 403, "ACCESS_DENIED");
        assertThat(post("/enrollments/" + school.enrollment + "/termination", school.manager,
                Map.of("reason", "Doublon")).text("/status")).isEqualTo("TERMINATED");
        assertThat(get("/lessons/" + lesson, school.student).text("/status")).isEqualTo("CANCELLED");
        refused(school.plan(next(DayOfWeek.MONDAY, 8), 60), 422, "ENROLLMENT_NOT_ACTIVE");
    }

    @Test
    void le_dossier_d_un_eleve_est_invisible_aux_autres() {
        OwnedSchool school = new OwnedSchool();
        String student = person();
        UUID enrollment = submitted(student, school.publish(5));
        UUID payment = pay(student, enrollment, 1).id();
        OwnedSchool other = new OwnedSchool();
        for (String stranger : List.of(person(), other.owner)) {
            refused(get("/enrollments/" + enrollment, stranger), 404, "NOT_FOUND");
            refused(get("/enrollments/" + enrollment + "/account", stranger), 404, "NOT_FOUND");
            refused(get("/enrollments/" + enrollment + "/contract", stranger), 404, "NOT_FOUND");
            refused(get("/enrollments/" + enrollment + "/payments", stranger), 404, "NOT_FOUND");
            refused(get("/payments/" + payment, stranger), 404, "NOT_FOUND");
            refused(post("/enrollments/" + enrollment + "/payments", stranger, Map.of("installmentId",
                    UUID.randomUUID(), "method", "CARD"), key()), 404, "NOT_FOUND");
        }
        assertThat(get("/enrollments/" + enrollment + "/contract", school.owner).text("/offerName"))
                .isEqualTo("Permis B complet");
        assertThat(get("/sites/" + school.site + "/enrollments?status=SUBMITTED", school.owner).text("/items/0/id"))
                .isEqualTo(enrollment.toString());
        refused(call(HttpMethod.GET, "/sites/" + school.site + "/enrollments", other.owner, null), 403,
                "ACCESS_DENIED");
    }
}
