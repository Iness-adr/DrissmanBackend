package com.yowyob.DrissmanBackend.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import com.yowyob.DrissmanBackend.application.port.in.ManageSampleItemsUseCase;
import com.yowyob.DrissmanBackend.domain.model.SampleItem;

/**
 * Contrat HTTP du contrôleur : statuts, validation et forme des erreurs.
 *
 * Le client est lié directement au contrôleur (pas de contexte Spring Boot complet) : le test est
 * rapide, ne touche ni la base ni le réseau, et ne dépend pas des annotations de « slice » dont le
 * module change d'une version majeure à l'autre.
 */
class SampleItemControllerTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private ManageSampleItemsUseCase useCase;
    private WebTestClient webTestClient;

    @BeforeEach
    void setUp() {
        useCase = mock(ManageSampleItemsUseCase.class);
        webTestClient = WebTestClient
                .bindToController(new SampleItemController(useCase))
                // Le gestionnaire est inclus : on vérifie aussi la forme normalisée des erreurs.
                .controllerAdvice(new ApiExceptionHandler())
                .configureClient()
                .build();
    }

    @Test
    void createReturnsCreated() {
        when(useCase.create(any())).thenReturn(Mono.just(SampleItem.create(TENANT, "Premier")));

        webTestClient.post()
                .uri("/api/sample-items")
                .header("X-Tenant-Id", TENANT.toString())
                .bodyValue(new SampleItemController.CreateRequest("Premier"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.name").isEqualTo("Premier");
    }

    @Test
    void listReturnsItemsOfTenant() {
        when(useCase.listByTenant(TENANT)).thenReturn(Flux.just(SampleItem.create(TENANT, "Premier")));

        webTestClient.get()
                .uri("/api/sample-items")
                .header("X-Tenant-Id", TENANT.toString())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$[0].name").isEqualTo("Premier");
    }

    /** Un nom vide doit produire une erreur normalisée, pas une trace. */
    @Test
    void invalidPayloadIsRejectedWithNormalizedError() {
        webTestClient.post()
                .uri("/api/sample-items")
                .header("X-Tenant-Id", TENANT.toString())
                .bodyValue(new SampleItemController.CreateRequest(" "))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.success").isEqualTo(false);
    }

    /** En-tête de tenant absent : entrée invalide, donc 400 et non 500. */
    @Test
    void missingTenantHeaderIsRejected() {
        webTestClient.get()
                .uri("/api/sample-items")
                .exchange()
                .expectStatus().isBadRequest();
    }
}
