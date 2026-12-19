package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.OwnerContext;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import java.util.UUID;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.BindingContext;
import org.springframework.web.reactive.result.method.HandlerMethodArgumentResolver;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class CurrentUserResolver implements HandlerMethodArgumentResolver {

    /** Choix d'une auto-école par un propriétaire qui en a plusieurs. Sans effet pour les autres. */
    public static final String ORGANIZATION_HEADER = "X-Organization-Id";

    private final OwnerContext owners;

    public CurrentUserResolver(OwnerContext owners) {
        this.owners = owners;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentUser.class);
    }

    @Override
    public Mono<Object> resolveArgument(MethodParameter parameter, BindingContext binding,
            ServerWebExchange exchange) {
        String header = exchange.getRequest().getHeaders().getFirst(ORGANIZATION_HEADER);
        return ReactiveSecurityContextHolder.getContext()
                .map(context -> (AuthenticatedUser) context.getAuthentication().getPrincipal())
                .flatMap(user -> owners.resolve(user, uuid(header)))
                .cast(Object.class);
    }

    private static UUID uuid(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException malformed) {
            throw new DomainException(DomainException.Kind.INVALID, "INVALID_ORGANIZATION_ID",
                    ORGANIZATION_HEADER + " doit être un identifiant d'auto-école.");
        }
    }
}
