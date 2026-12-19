package com.yowyob.DrissmanBackend.adapter.out.kernel;

import static org.assertj.core.api.Assertions.assertThat;

import com.yowyob.DrissmanBackend.adapter.in.web.KernelApiException;
import com.yowyob.DrissmanBackend.adapter.out.kernel.AbstractKernelClient.KernelResponse;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.config.KernelClientProperties;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class KernelClientTest {

    private static final ParameterizedTypeReference<KernelResponse<String>> TEXT = new ParameterizedTypeReference<>() { };
    private static final AuthenticatedUser USER = new AuthenticatedUser(UUID.randomUUID(), UUID.randomUUID(), null,
            Set.of(), false, "jeton");

    private final AtomicReference<ClientRequest> sent = new AtomicReference<>();

    private WebClient answering(ExchangeFunction exchange) {
        return new KernelWebClientConfiguration().kernelWebClient(
                        new KernelClientProperties("http://kernel.test", "app", "cle", "tenant")).mutate()
                .exchangeFunction(request -> {
                    sent.set(request);
                    return exchange.exchange(request);
                }).build();
    }

    private WebClient answering(int status, String body) {
        return answering(request -> Mono.just(ClientResponse.create(HttpStatus.valueOf(status))
                .header("Content-Type", "application/json").body(body).build()));
    }

    @Test
    void chaque_client_appelle_son_service_avec_l_identite_de_l_application() {
        Map<String, Function<WebClient, AbstractKernelClient>> clients = Map.of(
                "/api/actors", ActorKernelClient::new, "/api/auth", AuthKernelClient::new,
                "/api/roles", RolesKernelClient::new, "/api/organizations", OrganizationKernelClient::new,
                "/api/v1/hrm", HrmKernelClient::new, "/api/resources", ResourceKernelClient::new,
                "/api/material-stock", MaterialStockKernelClient::new, "/api/addresses", AddressesKernelClient::new,
                "/api/kyc", KycKernelClient::new, "/api/v1/ratings", RatingsKernelClient::new);
        clients.forEach((path, create) -> {
            AbstractKernelClient client = create.apply(answering(200, "{}"));
            // Addresses a pour préfixe /api : son chemin de service est fourni par l'appelant.
            String relative = path.equals("/api/addresses") ? "/addresses" : "/";
            StepVerifier.create(client.get(relative)).expectNext("{}").verifyComplete();
            assertThat(sent.get().url().getPath()).isEqualTo(path);
            assertThat(sent.get().headers().getFirst("X-Client-Id")).isEqualTo("app");
            assertThat(sent.get().headers().getFirst("X-Api-Key")).isEqualTo("cle");
            assertThat(sent.get().headers().getFirst(HttpHeaders.AUTHORIZATION)).isNull();
            StepVerifier.create(client.post("/api/autre/chemin", Map.of())).expectNext("{}").verifyComplete();
            assertThat(sent.get().url().getPath()).isEqualTo("/api/autre/chemin");
        });
    }

    @Test
    void un_appel_utilisateur_relaie_son_jeton_et_son_organisation() {
        StepVerifier.create(new AuthKernelClient(answering(200, "{\"success\":true,\"data\":\"ok\",\"nouveau\":1}"))
                .get(USER, "/x?q={q}", TEXT, "a&b")).expectNext("ok").verifyComplete();
        assertThat(sent.get().headers().getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer jeton");
        assertThat(sent.get().headers().getFirst("X-Organization-Id")).isEqualTo(USER.organizationId().toString());
        assertThat(sent.get().url().getRawQuery()).isEqualTo("q=a%26b");
    }

    @Test
    void les_echecs_deviennent_des_erreurs_kernel() {
        expectStatus(answering(403, "{}"), 403);
        expectStatus(answering(500, "{}"), 500);
        expectStatus(answering(200, "{\"success\":false,\"errorCode\":\"REFUS\"}"), 502);
        expectStatus(answering(200, ""), 502);
        WebClient unreachable = WebClient.create("http://127.0.0.1:1");
        expectStatus(unreachable, 502);
    }

    private static void expectStatus(WebClient web, int status) {
        StepVerifier.create(new AuthKernelClient(web).get(USER, "/x", TEXT)).expectErrorSatisfies(e ->
                assertThat(((KernelApiException) e).status()).isEqualTo(status)).verify(Duration.ofSeconds(5));
    }

    @Test
    void un_kernel_muet_est_abandonne_apres_dix_secondes() {
        StepVerifier.withVirtualTime(() -> new AuthKernelClient(answering(request -> Mono.never()))
                        .get(USER, "/x", TEXT))
                .expectSubscription().expectNoEvent(Duration.ofSeconds(9)).thenAwait(Duration.ofSeconds(1))
                .expectErrorSatisfies(e -> assertThat(((KernelApiException) e).status()).isEqualTo(504)).verify();
    }

    @Test
    void seuls_les_membres_actifs_avec_compte_sont_du_personnel() {
        UUID member = UUID.randomUUID();
        String org = USER.organizationId().toString();
        String json = "{\"success\":true,\"data\":[" + String.join(",", List.of(
                employee(org, member.toString(), "ACTIVE"), employee(org, null, "ACTIVE"),
                employee(org, UUID.randomUUID().toString(), "REVOKED"),
                employee(UUID.randomUUID().toString(), UUID.randomUUID().toString(), "ACTIVE"))) + "]}";
        StepVerifier.create(new KernelStaffDirectoryAdapter(new HrmKernelClient(answering(200, json)))
                .activeMembers(USER)).assertNext(all -> assertThat(all).singleElement().satisfies(m -> {
                    assertThat(m.userId()).isEqualTo(member);
                    assertThat(m.displayName()).isEqualTo("Awa");
                })).verifyComplete();
    }

    private static String employee(String org, String user, String status) {
        return "{\"id\":\"" + UUID.randomUUID() + "\",\"organizationId\":\"" + org + "\",\"userId\":"
                + (user == null ? "null" : "\"" + user + "\"") + ",\"firstName\":\"Awa\",\"status\":\"" + status + "\"}";
    }
}
