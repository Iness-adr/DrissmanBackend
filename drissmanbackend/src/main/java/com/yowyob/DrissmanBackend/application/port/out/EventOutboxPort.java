package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.domain.event.DomainEvent;
import reactor.core.publisher.Mono;

/**
 * Outbox des événements métier : à appeler dans la même transaction que la donnée qu'ils décrivent (§5 du document
 * de répartition). Le relais vers Kafka et la déduplication côté consommateurs relèvent du socle (Personne 4).
 */
public interface EventOutboxPort {
    Mono<Void> append(DomainEvent event);
}
