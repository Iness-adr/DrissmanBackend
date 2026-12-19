package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.function.Supplier;
import reactor.core.publisher.Mono;

/** Exécute un traitement dans une transaction limitée aux données visibles par l'utilisateur. */
public interface TransactionPort {
    <T> Mono<T> execute(AuthenticatedUser user, Supplier<Mono<T>> work);
}
