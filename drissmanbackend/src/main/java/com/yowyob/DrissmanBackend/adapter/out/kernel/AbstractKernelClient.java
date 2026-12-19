package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.adapter.in.web.KernelApiException;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.codec.CodecException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.reactive.function.BodyInserter;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

/**
 * Comportement commun des clients Kernel : délai maximal, traduction des échecs en
 * {@link KernelApiException}, et appels typés faits au nom de l'utilisateur connecté.
 */
public abstract class AbstractKernelClient {

  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  private final WebClient kernelWebClient;
  private final String basePath;

  protected AbstractKernelClient(WebClient kernelWebClient, String basePath) {
    this.kernelWebClient = kernelWebClient;
    this.basePath = basePath;
  }

  /** Appel au nom de l'application, réponse brute. */
  public Mono<String> get(String path) {
    return kernelWebClient.get().uri(resolve(path)).retrieve().bodyToMono(String.class)
        .transform(call -> guard(call, path));
  }

  /** Appel au nom de l'application, réponse brute. */
  public Mono<String> post(String path, Object body) {
    return kernelWebClient.post().uri(resolve(path)).bodyValue(body).retrieve().bodyToMono(String.class)
        .transform(call -> guard(call, path));
  }

  public <T> Mono<T> get(AuthenticatedUser user, String path, ParameterizedTypeReference<KernelResponse<T>> type,
      Object... variables) {
    return exchange(user, HttpMethod.GET, path, BodyInserters.empty(), type, variables);
  }

  public <T> Mono<T> post(AuthenticatedUser user, String path, Object body,
      ParameterizedTypeReference<KernelResponse<T>> type, Object... variables) {
    return exchange(user, HttpMethod.POST, path, BodyInserters.fromValue(body), type, variables);
  }

  public <T> Mono<T> put(AuthenticatedUser user, String path, Object body,
      ParameterizedTypeReference<KernelResponse<T>> type, Object... variables) {
    return exchange(user, HttpMethod.PUT, path, BodyInserters.fromValue(body), type, variables);
  }

  public <T> Mono<T> patch(AuthenticatedUser user, String path, Object body,
      ParameterizedTypeReference<KernelResponse<T>> type, Object... variables) {
    return exchange(user, HttpMethod.PATCH, path, BodyInserters.fromValue(body), type, variables);
  }

  /** Le Kernel répond sans donnée à une suppression : seul le statut compte. */
  public Mono<Void> delete(AuthenticatedUser user, String path, Object... variables) {
    return asUser(user, HttpMethod.DELETE, path, variables).retrieve().toBodilessEntity().then()
        .transform(call -> guard(call, path));
  }

  /** Relaie le jeton de l'utilisateur : le Kernel applique donc ses propres contrôles d'accès. */
  protected <T> Mono<T> exchange(AuthenticatedUser user, HttpMethod method, String path,
      BodyInserter<?, ? super org.springframework.http.client.reactive.ClientHttpRequest> body,
      ParameterizedTypeReference<KernelResponse<T>> type, Object... variables) {
    return asUser(user, method, path, variables).body(body).retrieve().bodyToMono(type)
        .flatMap(response -> response.success() && response.data() != null ? Mono.just(response.data())
            : Mono.<T>error(new KernelApiException(502, "Kernel " + resolve(path) + " a refusé : " + response.errorCode())))
        .switchIfEmpty(Mono.error(() -> new KernelApiException(502, "Kernel " + resolve(path) + " a répondu sans contenu")))
        .transform(call -> guard(call, path));
  }

  protected WebClient.RequestBodySpec asUser(AuthenticatedUser user, HttpMethod method, String path,
      Object... variables) {
    WebClient.RequestBodySpec request = kernelWebClient.method(method).uri(resolve(path), variables)
        .headers(headers -> headers.setBearerAuth(user.accessToken()));
    return user.organizationId() == null ? request
        : request.header("X-Organization-Id", user.organizationId().toString());
  }

  protected <T> Mono<T> guard(Mono<T> call, String path) {
    String target = "Kernel " + resolve(path);
    return call
        .timeout(TIMEOUT)
        .onErrorMap(WebClientResponseException.class,
            error -> new KernelApiException(error.getStatusCode().value(),
                target + " a répondu " + error.getStatusCode().value(), error))
        .onErrorMap(WebClientRequestException.class,
            error -> new KernelApiException(502, target + " est injoignable", error))
        .onErrorMap(CodecException.class,
            error -> new KernelApiException(502, target + " a envoyé une réponse illisible", error))
        .onErrorMap(TimeoutException.class,
            error -> new KernelApiException(504, target + " n'a pas répondu dans les "
                + TIMEOUT.toSeconds() + "s", error));
  }

  /**
   * Chemin relatif au préfixe du service (`/items`), ou chemin complet du noyau tel qu'il figure
   * dans API_USAGE.md (`/api/...`).
   */
  private String resolve(String path) {
    if (path == null || path.isBlank() || "/".equals(path)) return basePath;
    if (path.startsWith("/api/")) return path;
    return basePath + (path.startsWith("/") ? path : "/" + path);
  }

  public record KernelResponse<T>(boolean success, T data, String message, String errorCode) {
  }
}
