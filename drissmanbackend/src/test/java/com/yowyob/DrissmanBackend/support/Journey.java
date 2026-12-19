package com.yowyob.DrissmanBackend.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpMethod;

/** Étapes du vrai parcours, uniquement par l'API : propriétaire, site, offre, élève, paiement. */
public abstract class Journey extends IntegrationTest {

    protected static final String ADMIN = KERNEL.token(UUID.randomUUID(), null, null,
            List.of("drissman:platform:manage"));

    protected static String[] key() {
        return new String[] {"Idempotency-Key", UUID.randomUUID().toString()};
    }

    protected static String person() {
        return KERNEL.token(UUID.randomUUID(), null, null, List.of());
    }

    protected static Map<String, Object> address(String city) {
        return Map.of("line", "Rue 1", "city", city, "district", "Centre", "location",
                Map.of("latitude", 4.05, "longitude", 9.7));
    }

    protected static Map<String, Object> school(String name) {
        return Map.of("legalName", name, "approvalNumber", "AGR-2026", "address", address("Douala"), "phone",
                "+237 600000000", "email", "ecole@example.org");
    }

    protected static Map<String, Object> siteBody(String name, String city) {
        return Map.of("name", name, "address", address(city), "phone", "+237600000000", "openingHours",
                List.of(Map.of("day", "MONDAY", "opensAt", "08:00", "closesAt", "17:30")), "licenceCategories",
                List.of("A", "B"));
    }

    protected static Map<String, Object> money(long amount) {
        return Map.of("amount", amount, "currency", "XAF");
    }

    /** Formation à 100 000 F, examen à 20 000 F inclus, en deux tranches. */
    protected static Map<String, Object> offerBody(Integer capacity) {
        Map<String, Object> body = new HashMap<>(Map.of("name", "Permis B complet", "licenceCategory", "B",
                "trainingPrice", money(100_000), "examFee", money(20_000), "examFeeIncluded", true, "theoryMinutes",
                600, "practicalMinutes", 1200, "includedServices", List.of("Code en ligne"), "excludedServices",
                List.of("Timbres")));
        body.putAll(Map.of("cancellationPolicy", "Annulation par l'agence.", "installments", List.of(
                        Map.of("rank", 1, "amount", money(70_000), "dueDaysAfterSubmission", 0),
                        Map.of("rank", 2, "amount", money(50_000), "dueDaysAfterSubmission", 30)), "validFrom",
                Instant.now().minusSeconds(60).toString(), "validUntil", Instant.now().plus(30, ChronoUnit.DAYS)
                        .toString()));
        if (capacity != null) body.put("capacity", capacity);
        return body;
    }

    /** Auto-école approuvée, créée et tenue par une seule personne. */
    public class OwnedSchool {
        public final UUID ownerId = UUID.randomUUID();
        /** Jeton sans organisation ni permission : celui d'une personne qui vient de s'inscrire. */
        public final String owner = KERNEL.token(ownerId, null, null, List.of());
        public final UUID org;
        public final UUID site;

        public OwnedSchool() {
            this(true);
        }

        public OwnedSchool(boolean approved) {
            Reply created = post("/organizations", owner, school("Auto-école " + ownerId), key());
            assertThat(created.status()).as(String.valueOf(created.body())).isEqualTo(201);
            org = created.id();
            Reply siteCreated = post("/organizations/" + org + "/sites", owner, siteBody("Site principal", "Douala"),
                    key());
            assertThat(siteCreated.status()).as(String.valueOf(siteCreated.body())).isEqualTo(201);
            site = siteCreated.id();
            if (approved) assertThat(decide("APPROVE").status()).isEqualTo(200);
        }

        public Reply decide(String decision) {
            return post("/admin/organizations/" + org + "/decisions", ADMIN, Map.of("decision", decision, "reason",
                    "Dossier vérifié"));
        }

        public UUID publish(Integer capacity) {
            return publish(offerBody(capacity));
        }

        public UUID publish(Map<String, Object> body) {
            Reply draft = post("/sites/" + site + "/offers", owner, body);
            assertThat(draft.status()).as(String.valueOf(draft.body())).isEqualTo(201);
            assertThat(call(HttpMethod.POST, "/offers/" + draft.id() + "/publication", owner, null).text("/status"))
                    .isEqualTo("PUBLISHED");
            return draft.id();
        }
    }

    protected UUID submitted(String student, UUID offer) {
        UUID quote = post("/quotes", student, Map.of("offerId", offer), key()).id();
        UUID enrollment = post("/enrollments", student, Map.of("quoteId", quote), key()).id();
        assertThat(submit(student, enrollment).text("/status")).isEqualTo("SUBMITTED");
        return enrollment;
    }

    protected Reply submit(String student, UUID enrollment) {
        return post("/enrollments/" + enrollment + "/submission", student, Map.of("termsAccepted", true,
                "termsVersion", "2026-01"), key());
    }

    protected String installment(String student, UUID enrollment, int rank) {
        return get("/enrollments/" + enrollment + "/account", student).text("/installments/" + (rank - 1) + "/id");
    }

    protected Reply pay(String student, UUID enrollment, int rank) {
        return post("/enrollments/" + enrollment + "/payments", student, Map.of("installmentId",
                installment(student, enrollment, rank), "method", "ORANGE_MONEY", "phone", "+237690000000"), key());
    }

    /** L'opérateur change le statut de l'ordre, puis le Kernel nous prévient. */
    protected void operator(UUID payment, String status) {
        Map<String, Object> order = order(payment);
        order.put("status", status);
        assertThat(post("/integrations/payment-notifications", null, Map.of("orderId", order.get("id"))).status())
                .isEqualTo(202);
    }

    protected static Map<String, Object> order(UUID payment) {
        return KERNEL.orders.values().stream().filter(o -> payment.toString().equals(o.get("idempotencyKey")))
                .findFirst().orElseThrow();
    }

    protected String status(String user, UUID enrollment) {
        return get("/enrollments/" + enrollment, user).text("/status");
    }
}
