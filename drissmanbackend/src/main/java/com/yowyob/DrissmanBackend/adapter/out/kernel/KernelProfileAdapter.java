package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.adapter.out.kernel.AbstractKernelClient.KernelResponse;
import com.yowyob.DrissmanBackend.application.port.out.ProfilePort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

@Component
public class KernelProfileAdapter implements ProfilePort {

  private static final ParameterizedTypeReference<KernelResponse<Account>> ACCOUNT = new ParameterizedTypeReference<>() { };
  private static final ParameterizedTypeReference<KernelResponse<Actor>> ACTOR = new ParameterizedTypeReference<>() { };
  private static final ParameterizedTypeReference<KernelResponse<List<Membership>>> MEMBERSHIPS =
      new ParameterizedTypeReference<>() { };

  private final AuthKernelClient auth;
  private final ActorKernelClient actors;

  public KernelProfileAdapter(AuthKernelClient auth, ActorKernelClient actors) {
    this.auth = auth;
    this.actors = actors;
  }

  @Override
  public Mono<Profile> load(AuthenticatedUser user) {
    return auth.get(user, "/api/users/me", ACCOUNT)
        .map(a -> new Profile(user.userId(), a.firstName(), a.lastName(), a.email(), a.phoneNumber()));
  }

  @Override
  public Mono<Profile> update(AuthenticatedUser user, ProfileUpdate update) {
    // Seuls les champs fournis partent : un champ absent ne doit pas effacer la valeur du Kernel.
    Map<String, String> changes = new LinkedHashMap<>();
    putIfPresent(changes, "firstName", update.firstName());
    putIfPresent(changes, "lastName", update.lastName());
    putIfPresent(changes, "phoneNumber", update.phone());
    return actors.put(user, "/me/identity", changes, ACTOR)
        .map(a -> new Profile(user.userId(), a.firstName(), a.lastName(), a.email(), a.phoneNumber()));
  }

  private static void putIfPresent(Map<String, String> changes, String name, String value) {
    if (value != null) changes.put(name, value);
  }

  @Override
  public Mono<List<Membership>> memberships(AuthenticatedUser user) {
    return auth.get(user, "/me/memberships", MEMBERSHIPS);
  }

  record Account(String firstName, String lastName, String email, String phoneNumber) {
  }

  record Actor(String firstName, String lastName, String email, String phoneNumber) {
  }
}
