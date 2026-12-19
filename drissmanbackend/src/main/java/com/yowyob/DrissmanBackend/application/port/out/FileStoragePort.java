package com.yowyob.DrissmanBackend.application.port.out;

import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.UUID;
import reactor.core.publisher.Mono;

/** Stockage de fichiers du Kernel. */
public interface FileStoragePort {
    Mono<UUID> store(AuthenticatedUser user, StoredFile file, String documentType);

    Mono<StoredFile> load(AuthenticatedUser user, UUID fileId);

    record StoredFile(String name, String contentType, byte[] content) {
    }
}
