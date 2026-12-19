package com.yowyob.DrissmanBackend;

import static org.assertj.core.api.Assertions.assertThat;

import com.yowyob.DrissmanBackend.support.IntegrationTest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ResourceApiTest extends IntegrationTest {

    @Test
    void un_vehicule_est_cree_dans_le_kernel_puis_complete_par_drissman() {
        School school = new School();
        Reply created = post("/sites/" + school.site + "/vehicles", school.manager, Map.of("registration",
                "lt-777 ab", "brand", "Toyota", "licenceCategories", List.of("B", "A")));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.text("/registration")).isEqualTo("LT777AB");
        assertThat(KERNEL.resources).filteredOn(r -> created.id().toString().equals(r.get("id"))).singleElement()
                .satisfies(r -> assertThat(r).containsEntry("serialNumber", "LT777AB")
                        .containsEntry("category", "VEHICLE").containsEntry("agencyId", school.site.toString()));

        int before = KERNEL.resources.size();
        refused(post("/sites/" + school.site + "/vehicles", school.manager, Map.of("registration", "LT 777 AB",
                "licenceCategories", List.of("B"))), 409, "REGISTRATION_ALREADY_EXISTS");
        assertThat(KERNEL.resources).hasSize(before);

        String path = "/vehicles/" + created.id();
        Map<String, Object> change = Map.of("registration", "LT777AB", "brand", "Honda", "licenceCategories",
                List.of("B"));
        assertThat(put(path, school.manager, change, "If-Match", "\"1\"").etag()).isEqualTo("\"2\"");
        refused(put(path, school.manager, change, "If-Match", "\"1\""), 412, "STALE_VERSION");
        refused(put(path, school.manager, Map.of("registration", "AUTRE", "licenceCategories", List.of("B")),
                "If-Match", "\"2\""), 422, "REGISTRATION_NOT_EDITABLE");
        assertThat(get(path, school.manager).text("/brand")).isEqualTo("Honda");
        Reply page = get("/sites/" + school.site + "/vehicles?page=1&size=1", school.manager);
        assertThat(page.body().at("/items")).hasSize(1);
        assertThat(page.body().at("/totalItems").asInt()).isEqualTo(2);
    }

    @Test
    void une_ressource_deja_creee_dans_le_kernel_est_reutilisee() {
        School school = new School();
        String existing = UUID.randomUUID().toString();
        KERNEL.resources.add(new LinkedHashMap<>(Map.of("id", existing, "organizationId", school.org.toString(),
                "agencyId", school.site.toString(), "serialNumber", "LT-555-XY", "category", "VEHICLE")));
        assertThat(school.vehicle("LT 555 XY", "B")).hasToString(existing);
    }

    @Test
    void le_personnel_vient_du_kernel_et_les_permis_de_drissman() {
        School school = new School();
        Reply staff = get("/sites/" + school.site + "/assignments", school.manager);
        assertThat(staff.body().at("/items")).hasSize(1);
        assertThat(staff.text("/items/0/user/id")).isEqualTo(school.instructorId.toString());
        assertThat(staff.text("/items/0/roleName")).isEqualTo("Moniteur");
        assertThat(staff.text("/items/0/licenceCategories/0")).isEqualTo("B");
        refused(put("/sites/" + school.site + "/instructors/" + UUID.randomUUID() + "/licence-categories",
                school.manager, Map.of("licenceCategories", List.of("B"))), 404, "NOT_FOUND");
    }

    @Test
    void les_plages_remplacent_les_precedentes_et_sont_lisibles_par_le_moniteur() {
        School school = new School();
        String path = "/instructors/" + school.instructorId + "/availability";
        put(path, school.manager, Map.of("siteId", school.site, "slots", List.of(slot("MONDAY", "08:00", "12:00"),
                slot("TUESDAY", "08:00", "12:00"))));
        put(path, school.manager, Map.of("siteId", school.site, "slots", List.of(slot("FRIDAY", "14:00", "18:00"))));
        Reply read = get(path, school.instructor);
        assertThat(read.body().at("/0/slots")).hasSize(1);
        assertThat(read.text("/0/slots/0/startsAt")).isEqualTo("14:00");
        refused(put(path, school.manager, Map.of("siteId", school.site, "slots",
                List.of(slot("FRIDAY", "18:00", "14:00")))), 400, "INVALID_TIME_SLOT");
        refused(put(path, school.instructor, Map.of("siteId", school.site, "slots", List.of())), 403,
                "ACCESS_DENIED");
    }

    private static Map<String, String> slot(String day, String from, String to) {
        return Map.of("day", day, "startsAt", from, "endsAt", to);
    }
}
