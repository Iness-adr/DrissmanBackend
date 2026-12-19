package com.yowyob.DrissmanBackend.config;

import com.yowyob.DrissmanBackend.adapter.in.web.CurrentUserResolver;
import com.yowyob.DrissmanBackend.adapter.in.web.ProblemWriter;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import reactor.core.publisher.Mono;

/**
 * Le Kernel authentifie, DRISSMAN vérifie : aucune connexion, aucun mot de passe et aucune émission de
 * jeton ici. La signature (clé publique du Kernel), l'émetteur et l'expiration sont contrôlés par
 * Spring Security à partir de {@code spring.security.oauth2.resourceserver.jwt.*}.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfiguration {

    @Bean
    SecurityWebFilterChain apiSecurity(ServerHttpSecurity http, ProblemWriter problems) {
        return http
                // Pas de cookie de session : le jeton est envoyé explicitement, le CSRF ne s'applique pas.
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .cors(cors -> { })
                .authorizeExchange(routes -> routes
                        .pathMatchers("/actuator/health/**", "/actuator/info", "/v3/api-docs/**", "/swagger-ui.html",
                                "/swagger-ui/**", "/webjars/**").permitAll()
                        // Vitrine des visiteurs, et signal de paiement du Kernel (revérifié avant tout effet).
                        .pathMatchers(HttpMethod.GET, "/api/v1/public/**").permitAll()
                        .pathMatchers(HttpMethod.POST, "/api/v1/integrations/payment-notifications").permitAll()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(server -> server
                        .authenticationEntryPoint((exchange, error) -> problems.write(exchange,
                                HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Jeton absent, expiré ou invalide."))
                        .accessDeniedHandler((exchange, error) -> problems.write(exchange, HttpStatus.FORBIDDEN,
                                "ACCESS_DENIED", "Accès refusé."))
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(token ->
                                Mono.fromSupplier(() -> new KernelAuthentication(toUser(token))))))
                .build();
    }

    static AuthenticatedUser toUser(Jwt token) {
        UUID userId = uuid(token.getSubject());
        if (userId == null) throw new InvalidBearerTokenException("Jeton sans utilisateur");
        Set<String> permissions = token.getClaim("permissions") instanceof Collection<?> values
                ? values.stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet()) : Set.of();
        return new AuthenticatedUser(userId, uuid(token.getClaimAsString("organizationId")),
                uuid(token.getClaimAsString("agencyId")), permissions, false, token.getTokenValue());
    }

    private static UUID uuid(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            throw new InvalidBearerTokenException("Jeton mal formé", malformed);
        }
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${drissman.cors.allowed-origins}") List<String> origins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        cors.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, HttpHeaders.IF_MATCH,
                "Idempotency-Key", CurrentUserResolver.ORGANIZATION_HEADER));
        cors.setExposedHeaders(List.of(HttpHeaders.ETAG, HttpHeaders.CONTENT_DISPOSITION));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }

    static final class KernelAuthentication extends AbstractAuthenticationToken {
        private final transient AuthenticatedUser user;

        KernelAuthentication(AuthenticatedUser user) {
            super(List.of());
            this.user = user;
            setAuthenticated(true);
        }

        @Override
        public Object getCredentials() {
            return "";
        }

        @Override
        public Object getPrincipal() {
            return user;
        }
    }
}
