package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.application.port.out.FileStoragePort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/** Envoi et lecture de fichiers : multipart et binaire, que le client Fichiers texte ne couvre pas. */
@Component
public class KernelFileStorageAdapter extends AbstractKernelClient implements FileStoragePort {

  private static final ParameterizedTypeReference<KernelResponse<Stored>> STORED = new ParameterizedTypeReference<>() { };

  public KernelFileStorageAdapter(WebClient kernelWebClient) {
    super(kernelWebClient, "/api/files");
  }

  @Override
  public Mono<UUID> store(AuthenticatedUser user, StoredFile file, String documentType) {
    MultipartBodyBuilder form = new MultipartBodyBuilder();
    form.part("file", new ByteArrayResource(file.content()) {
      @Override
      public String getFilename() {
        return file.name();
      }
    }, MediaType.parseMediaType(file.contentType()));
    return exchange(user, HttpMethod.POST, "/api/files?documentType={type}&public=false",
        BodyInserters.fromMultipartData(form.build()), STORED, documentType).map(Stored::id);
  }

  @Override
  public Mono<StoredFile> load(AuthenticatedUser user, UUID fileId) {
    return asUser(user, HttpMethod.GET, "/{id}/content", fileId).accept(MediaType.ALL).retrieve()
        .toEntity(byte[].class)
        .map(response -> {
          String name = response.getHeaders().getContentDisposition().getFilename();
          MediaType type = response.getHeaders().getContentType();
          byte[] content = response.getBody() == null ? new byte[0] : response.getBody();
          return new StoredFile(name == null ? "justificatif" : name,
              (type == null ? MediaType.APPLICATION_OCTET_STREAM : type).toString(), content);
        })
        .transform(call -> guard(call, "/{id}/content"));
  }

  record Stored(UUID id) {
  }
}
