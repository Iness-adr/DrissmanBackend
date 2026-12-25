package com.yowyob.DrissmanBackend;

import static org.assertj.core.api.Assertions.assertThat;

import com.yowyob.DrissmanBackend.support.Journey;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

class SchoolAndOfferApiTest extends Journey {

    @Test
    void qui_cree_une_auto_ecole_en_est_aussitot_le_responsable() {
        OwnedSchool school = new OwnedSchool(false);
        assertThat(get("/organizations/" + school.org, school.owner).text("/status")).isEqualTo("PENDING");
        // Aucune permission dans son jeton, et pourtant il gère tout, avant même l'approbation.
        UUID offer = school.publish(3);
        assertThat(get("/sites/" + school.site + "/vehicles", school.owner).status()).isEqualTo(200);
        assertThat(get("/sites/" + school.site + "/assignments", school.owner).status()).isEqualTo(200);
        assertThat(get("/sites/" + school.site + "/absence-reports", school.owner).status()).isEqualTo(200);
        assertThat(get("/organizations/" + school.org + "/sites", school.owner).body().at("/totalItems").asInt())
                .isEqualTo(1);

        // Le public ne la voit qu'une fois approuvée.
        refused(get("/public/sites/" + school.site, null), 404, "NOT_FOUND");
        refused(get("/public/offers/" + offer, null), 404, "NOT_FOUND");
        refused(post("/quotes", person(), Map.of("offerId", offer), key()), 409, "OFFER_NOT_AVAILABLE");
        refused(post("/admin/organizations/" + school.org + "/decisions", school.owner,
                Map.of("decision", "APPROVE", "reason", "Moi-même")), 403, "ACCESS_DENIED");
        refused(get("/admin/organizations", school.owner), 403, "ACCESS_DENIED");
        assertThat(school.decide("APPROVE").text("/status")).isEqualTo("ACTIVE");
        assertThat(KERNEL.calls("POST", "/api/organizations/" + school.org + "/approve")).hasSize(1);
        assertThat(get("/public/sites/" + school.site, null).text("/openingHours/0/closesAt")).isEqualTo("17:30");
        assertThat(get("/public/offers/" + offer, null).status()).isEqualTo(200);

        refused(school.decide("APPROVE"), 409, "INVALID_STATUS_TRANSITION");
        school.decide("SUSPEND");
        refused(get("/public/offers/" + offer, null), 404, "NOT_FOUND");
        refused(post("/organizations/" + school.org + "/sites", school.owner, siteBody("B", "Douala"), key()), 409,
                "ORGANIZATION_NOT_ACTIVE");
    }

    @Test
    void rejouer_la_creation_ne_cree_pas_de_doublon_dans_le_kernel() {
        String owner = person();
        String[] key = key();
        Map<String, Object> body = school("Auto-école Unique");
        UUID first = post("/organizations", owner, body, key).id();
        assertThat(post("/organizations", owner, body, key).id()).isEqualTo(first);
        assertThat(KERNEL.organizations.stream().filter(o -> "Auto-école Unique".equals(o.get("longName"))))
                .hasSize(1).allSatisfy(o -> assertThat(o).containsKeys("code", "service", "shortName",
                        "businessActorId"));
        refused(post("/organizations", owner, school("Autre nom"), key), 409, "IDEMPOTENCY_KEY_REUSED");
        refused(post("/organizations", owner, Map.of("legalName", " "), key()), 400, "VALIDATION_ERROR");
    }

    @Test
    void un_proprietaire_de_plusieurs_auto_ecoles_choisit_et_n_atteint_que_les_siennes() {
        OwnedSchool first = new OwnedSchool();
        UUID second = post("/organizations", first.owner, school("Seconde"), key()).id();
        // Le site nomme son auto-école dans l'adresse : aucun choix à faire.
        UUID site = post("/organizations/" + second + "/sites", first.owner, siteBody("S", "Buéa"), key()).id();
        refused(get("/sites/" + site + "/offers", first.owner), 403, "ACCESS_DENIED");
        assertThat(call(HttpMethod.GET, "/sites/" + site + "/offers", first.owner, null, "X-Organization-Id",
                second.toString()).status()).isEqualTo(200);

        OwnedSchool stranger = new OwnedSchool();
        refused(call(HttpMethod.GET, "/sites/" + site + "/offers", stranger.owner, null, "X-Organization-Id",
                second.toString()), 403, "ACCESS_DENIED");
        refused(post("/organizations/" + second + "/sites", stranger.owner, siteBody("S", "Douala"), key()), 403,
                "ACCESS_DENIED");
        refused(get("/organizations/" + second, stranger.owner), 404, "NOT_FOUND");
        refused(get("/organizations/" + first.org, stranger.owner), 404, "NOT_FOUND");
        refused(call(HttpMethod.GET, "/me/lessons", first.owner, null, "X-Organization-Id", "x"), 400,
                "INVALID_ORGANIZATION_ID");
    }

    @Test
    void le_proprietaire_nomme_un_gerant_qui_invite_le_reste_du_personnel() {
        OwnedSchool school = new OwnedSchool();
        String path = "/sites/" + school.site + "/assignments";
        Map<String, Object> gerant = Map.of("email", "gerant@example.org", "firstName", "Paul", "role", "GERANT");
        Reply invited = post(path, school.owner, gerant);
        assertThat(invited.status()).isEqualTo(201);
        assertThat(KERNEL.calls("POST", "/api/employees/invite")).last().satisfies(r -> assertThat(r.body())
                .contains("drissman:offer:manage", "drissman:lesson:plan", school.site.toString())
                .doesNotContain("platform"));
        refused(post(path, school.owner, gerant), 409, "ASSIGNMENT_ALREADY_EXISTS");

        String manager = KERNEL.token(UUID.randomUUID(), school.org, school.site, MANAGER);
        refused(post(path, manager, Map.of("email", "autre@example.org", "role", "GERANT")), 403, "ACCESS_DENIED");
        assertThat(post(path, manager, Map.of("email", "moniteur@example.org", "role", "MONITEUR")).status())
                .isEqualTo(201);
        assertThat(post("/sites/" + school.site + "/offers", manager, offerBody(null)).status()).isEqualTo(201);

        String revocation = "/assignments/" + invited.id() + "/revocation";
        refused(post(revocation, manager, Map.of("reason", "Départ")), 403, "ACCESS_DENIED");
        assertThat(post(revocation, school.owner, Map.of("reason", "Départ")).status()).isEqualTo(204);
        refused(post(revocation, school.owner, Map.of("reason", "Départ")), 404, "NOT_FOUND");
    }

    @Test
    void modifier_un_site_met_aussi_a_jour_le_kernel() {
        OwnedSchool school = new OwnedSchool();
        String path = "/sites/" + school.site;
        String etag = get(path, school.owner).etag();
        Reply changed = call(HttpMethod.PATCH, path, school.owner, Map.of("phone", "+237699999999"), "If-Match", etag);
        assertThat(changed.text("/phone")).isEqualTo("+237699999999");
        assertThat(changed.text("/name")).isEqualTo("Site principal");
        assertThat(KERNEL.calls("PATCH", "/api/organizations/" + school.org + "/agencies/" + school.site)).last()
                .satisfies(r -> assertThat(r.body()).contains("+237699999999", "\"code\"", "\"name\""));
        refused(call(HttpMethod.PATCH, path, school.owner, Map.of("phone", "+237699999998"), "If-Match", etag), 412,
                "STALE_VERSION");
    }

    @Test
    void la_recherche_publique_filtre_par_ville_permis_et_distance() {
        OwnedSchool school = new OwnedSchool();
        String city = "Éboló" + school.org.toString().substring(0, 6);
        UUID far = post("/organizations/" + school.org + "/sites", school.owner, Map.of("name", "Loin", "address",
                Map.of("line", "Rue 2", "city", city, "location", Map.of("latitude", 5.0, "longitude", 9.7)), "phone",
                "+237600000000", "licenceCategories", List.of("C")), key()).id();
        String typed = city.toUpperCase().replace('É', 'e');
        assertThat(get("/public/sites?city=" + typed.replace("Ó", "ó"), null).text("/items/0/id"))
                .isEqualTo(far.toString());
        assertThat(get("/public/sites?city=" + city + "&licenceCategory=B", null).body().at("/totalItems").asInt())
                .isZero();
        assertThat(get("/public/organizations/" + school.org + "/sites", null).body().at("/totalItems").asInt())
                .isEqualTo(2);
        // Environ 105,6 km entre les deux latitudes.
        Reply near = get("/public/sites?latitude=5.0&longitude=9.7&radiusMeters=1000&licenceCategory=C&size=100", null);
        assertThat(near.body().at("/items")).anySatisfy(s -> {
            assertThat(s.get("id").asString()).isEqualTo(far.toString());
            assertThat(s.get("distanceMeters").asInt()).isZero();
        });
        Reply wide = get("/public/sites?latitude=4.05&longitude=9.7&radiusMeters=200000&licenceCategory=C&size=100",
                null);
        assertThat(wide.body().at("/items")).anySatisfy(s -> {
            assertThat(s.get("id").asString()).isEqualTo(far.toString());
            assertThat(s.get("distanceMeters").asInt()).isBetween(105_000, 106_500);
        });
        refused(get("/public/sites?latitude=5.0", null), 400, "INCOMPLETE_POSITION");
    }

    @Test
    void cycle_de_vie_d_une_offre_et_de_ses_versions() {
        OwnedSchool school = new OwnedSchool();
        Reply draft = post("/sites/" + school.site + "/offers", school.owner, offerBody(5));
        String path = "/offers/" + draft.id();
        refused(get("/public/offers/" + draft.id(), null), 404, "NOT_FOUND");
        Map<String, Object> renamed = new HashMap<>(offerBody(5));
        renamed.put("name", "Nouveau nom");
        assertThat(put(path, school.owner, renamed, "If-Match", draft.etag()).text("/name")).isEqualTo("Nouveau nom");
        refused(put(path, school.owner, renamed, "If-Match", draft.etag()), 412, "STALE_VERSION");
        renamed.put("examFeeIncluded", false);
        refused(put(path, school.owner, renamed, "If-Match", "\"2\""), 422, "INSTALLMENTS_TOTAL_MISMATCH");
        Map<String, Object> other = new HashMap<>(offerBody(5));
        other.put("licenceCategory", "D");
        refused(post("/sites/" + school.site + "/offers", school.owner, other), 422, "LICENCE_CATEGORY_NOT_TAUGHT");

        assertThat(call(HttpMethod.POST, path + "/publication", school.owner, null).text("/status"))
                .isEqualTo("PUBLISHED");
        refused(put(path, school.owner, offerBody(5), "If-Match", "\"3\""), 409, "OFFER_NOT_EDITABLE");
        refused(post(path + "/versions", school.owner, offerBody(9)), 409, "OFFER_STILL_PUBLISHED");

        // Une inscription en cours garde ses conditions quand l'offre est retirée puis remplacée.
        String student = person();
        UUID enrollment = submitted(student, draft.id());
        assertThat(post(path + "/withdrawal", school.owner, Map.of("reason", "Fin de promotion")).text("/status"))
                .isEqualTo("WITHDRAWN");
        refused(get("/public/offers/" + draft.id(), null), 404, "NOT_FOUND");
        Map<String, Object> cheaper = new HashMap<>(offerBody(5));
        cheaper.putAll(Map.of("trainingPrice", money(50_000), "examFeeIncluded", false, "installments",
                List.of(Map.of("rank", 1, "amount", money(50_000), "dueDaysAfterSubmission", 0))));
        Reply second = post(path + "/versions", school.owner, cheaper);
        assertThat(second.body().at("/versionNumber").asInt()).isEqualTo(2);
        call(HttpMethod.POST, path + "/publication", school.owner, null);
        assertThat(get("/public/offers/" + draft.id(), null).body().at("/totalPrice/amount").asLong())
                .isEqualTo(50_000);
        assertThat(get("/enrollments/" + enrollment + "/contract", student).body().at("/totalPrice/amount").asLong())
                .isEqualTo(120_000);
        assertThat(get(path + "/versions", school.owner).body().at("/totalItems").asInt()).isEqualTo(2);
        // Une modification de brouillon n'émet rien ; chaque étape publique émet un événement.
        assertThat(events(draft.id())).containsExactly("OffrePubliee", "OffreDesactivee", "VersionOffreCreee",
                "OffrePubliee");
        assertThat(query("SELECT payload->>'reason' FROM outbox_events WHERE aggregate_id = ?"
                + " AND event_type = 'OffreDesactivee'", draft.id())).containsExactly("Fin de promotion");
        operator(pay(student, enrollment, 1).id(), "SUCCEEDED");
        assertThat(status(student, enrollment)).isEqualTo("ACTIVE");
    }

    @Test
    void une_offre_expiree_sort_du_catalogue_et_son_devis_ne_vaut_plus() throws InterruptedException {
        OwnedSchool school = new OwnedSchool();
        Instant end = Instant.now().plusSeconds(4);
        Map<String, Object> body = offerBody(5);
        body.put("validUntil", end.toString());
        UUID offer = school.publish(body);
        String student = person();
        UUID quote = post("/quotes", student, Map.of("offerId", offer), key()).id();
        assertThat(get("/public/sites/" + school.site + "/offers?licenceCategory=B", null).body().at("/totalItems")
                .asInt()).isEqualTo(1);
        Thread.sleep(Duration.between(Instant.now(), end).toMillis() + 200);
        refused(get("/public/offers/" + offer, null), 404, "NOT_FOUND");
        assertThat(get("/sites/" + school.site + "/offers?status=EXPIRED", school.owner).text("/items/0/status"))
                .isEqualTo("EXPIRED");
        refused(post("/enrollments", student, Map.of("quoteId", quote), key()), 409, "QUOTE_EXPIRED");
        assertThat(post("/offers/" + offer + "/versions", school.owner, offerBody(5)).status()).isEqualTo(201);
    }

    private static Map<String, Object> priced(long total) {
        Map<String, Object> body = new HashMap<>(offerBody(null));
        body.putAll(Map.of("trainingPrice", money(total), "examFeeIncluded", false, "installments",
                List.of(Map.of("rank", 1, "amount", money(total), "dueDaysAfterSubmission", 0))));
        return body;
    }

    /** DOM-03 : fourchette de prix et tri par prix « à partir de ». */
    @Test
    void la_recherche_publique_filtre_et_trie_par_prix() {
        // Prix improbables : les sites des autres tests restent hors de la fourchette.
        OwnedSchool dear = new OwnedSchool();
        dear.publish(priced(777_009));
        OwnedSchool cheap = new OwnedSchool();
        cheap.publish(priced(777_003));
        cheap.publish(priced(777_500));
        String range = "/public/sites?minPrice=777000&maxPrice=777100";

        Reply found = get(range + "&sort=PRICE", null);
        assertThat(found.body().at("/totalItems").asInt()).isEqualTo(2);
        assertThat(found.text("/items/0/id")).isEqualTo(cheap.site.toString());
        assertThat(found.body().at("/items/0/lowestPrice/amount").asLong()).isEqualTo(777_003);
        assertThat(found.text("/items/0/lowestPrice/currency")).isEqualTo("XAF");
        assertThat(found.text("/items/1/id")).isEqualTo(dear.site.toString());
        assertThat(found.body().at("/items/1/lowestPrice/amount").asLong()).isEqualTo(777_009);

        assertThat(get("/public/sites?minPrice=777004&maxPrice=777100", null).body().at("/totalItems").asInt())
                .isEqualTo(1);
        assertThat(get(range + "&licenceCategory=C", null).body().at("/totalItems").asInt()).isZero();
        // Sans fourchette, le prix « à partir de » reste la moins chère de toutes les offres ouvertes.
        assertThat(get("/public/organizations/" + cheap.org + "/sites", null).body().at("/items/0/lowestPrice/amount")
                .asLong()).isEqualTo(777_003);
        refused(get("/public/sites?minPrice=10&maxPrice=5", null), 400, "INVALID_PRICE_RANGE");
    }

    /** EF-VIS-004 : l'offre affiche l'âge légal minimum de sa catégorie (A 16, B 18, C 20, D 21). */
    @Test
    void l_offre_publique_affiche_l_age_minimum_de_sa_categorie() {
        OwnedSchool school = new OwnedSchool();
        UUID offer = school.publish((Integer) null);
        assertThat(get("/public/offers/" + offer, null).body().at("/minimumAge").asInt()).isEqualTo(18);
        assertThat(get("/public/sites/" + school.site + "/offers?licenceCategory=B", null).body()
                .at("/items/0/minimumAge").asInt()).isEqualTo(18);

        Reply heavy = get("/document-requirements?licenceCategory=C", school.owner);
        assertThat(heavy.body().at("/0/minimumAge").asInt()).isEqualTo(20);
        assertThat(get("/document-requirements?licenceCategory=A", school.owner).body().at("/0/minimumAge").asInt())
                .isEqualTo(16);
        // Nouvelle version du référentiel : la liste des pièces est reprise telle quelle.
        assertThat(heavy.body().at("/0/versionNumber").asInt()).isEqualTo(2);
        assertThat(heavy.body().at("/0/documents").size()).isEqualTo(3);
    }

    @Test
    void comparer_des_offres_et_proteger_celles_des_autres() {
        OwnedSchool school = new OwnedSchool();
        UUID one = school.publish(5);
        UUID two = school.publish((Integer) null);
        Reply compared = get("/public/offer-comparisons?offerIds=" + two + "&offerIds=" + one, null);
        assertThat(compared.text("/0/id")).isEqualTo(two.toString());
        assertThat(compared.text("/1/id")).isEqualTo(one.toString());
        refused(get("/public/offer-comparisons?offerIds=" + UUID.randomUUID(), null), 404, "NOT_FOUND");

        OwnedSchool stranger = new OwnedSchool();
        refused(get("/offers/" + one, stranger.owner), 404, "NOT_FOUND");
        refused(post("/offers/" + one + "/withdrawal", stranger.owner, Map.of("reason", "Concurrence")), 404,
                "NOT_FOUND");
        String secretary = KERNEL.token(UUID.randomUUID(), school.org, school.site, SECRETARY);
        assertThat(get("/offers/" + one, secretary).status()).isEqualTo(200);
        refused(post("/offers/" + one + "/withdrawal", secretary, Map.of("reason", "Non")), 403, "ACCESS_DENIED");
        assertThat(get("/document-requirements?licenceCategory=B", secretary).body().at("/0/documents").size())
                .isEqualTo(3);
        refused(post("/sites/" + school.site + "/offers", null, offerBody(1)), 401, "UNAUTHENTICATED");
    }
}
