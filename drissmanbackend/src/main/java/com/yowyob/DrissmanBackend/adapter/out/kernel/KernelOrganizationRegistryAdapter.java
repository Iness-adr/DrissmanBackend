package com.yowyob.DrissmanBackend.adapter.out.kernel;

import com.yowyob.DrissmanBackend.adapter.out.kernel.AbstractKernelClient.KernelResponse;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.domain.model.Address;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.Site;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Crée et gouverne dans le Kernel les organisations, agences et collaborateurs, avec le jeton de l'utilisateur. */
@Component
public class KernelOrganizationRegistryAdapter implements OrganizationRegistryPort {

  private static final Logger LOGGER = LoggerFactory.getLogger(KernelOrganizationRegistryAdapter.class);
  private static final ParameterizedTypeReference<KernelResponse<Coded>> CODED = new ParameterizedTypeReference<>() { };
  private static final ParameterizedTypeReference<KernelResponse<List<Coded>>> CODED_LIST =
      new ParameterizedTypeReference<>() { };
  private static final ParameterizedTypeReference<KernelResponse<Account>> ACCOUNT = new ParameterizedTypeReference<>() { };
  private static final ParameterizedTypeReference<KernelResponse<Member>> MEMBER = new ParameterizedTypeReference<>() { };
  private static final ParameterizedTypeReference<KernelResponse<List<Member>>> MEMBERS =
      new ParameterizedTypeReference<>() { };
  private static final ParameterizedTypeReference<KernelResponse<Map<String, Object>>> ANY =
      new ParameterizedTypeReference<>() { };

  private final OrganizationKernelClient organizations;
  private final AuthKernelClient auth;
  private final ActorKernelClient actors;
  private final HrmKernelClient hrm;

  public KernelOrganizationRegistryAdapter(OrganizationKernelClient organizations, AuthKernelClient auth,
      ActorKernelClient actors, HrmKernelClient hrm) {
    this.organizations = organizations;
    this.auth = auth;
    this.actors = actors;
    this.hrm = hrm;
  }

  @Override
  public Mono<UUID> createOrganization(AuthenticatedUser user, String code, NewOrganization o) {
    return findByCode(organizations.get(user, "/my", CODED_LIST), code)
        .switchIfEmpty(Mono.defer(() -> businessActor(user, o).flatMap(actorId -> organizations.post(user, "", body(
            "businessActorId", actorId, "code", code, "service", "DRISSMAN", "shortName",
            o.tradeName() == null ? o.legalName() : o.tradeName(), "longName", o.legalName(), "email", o.email(),
            "businessRegistrationNumber", o.approvalNumber()), CODED)).map(Coded::id)
            .flatMap(id -> enableStaff(user.within(id)).thenReturn(id))));
  }

  /** Dans le Kernel, une organisation appartient à un acteur économique : on crée celui de la personne s'il manque. */
  private Mono<UUID> businessActor(AuthenticatedUser user, NewOrganization o) {
    return auth.get(user, "/api/users/me", ACCOUNT).flatMap(account -> account.businessActorId() != null
        ? Mono.just(account.businessActorId())
        : actors.post(user, "/onboarding", body("name", o.legalName(), "role", "OWNER", "type", "BUSINESS",
            "isIndividual", true, "isActive", true, "contactPhone", o.phone()), CODED).map(Coded::id));
  }

  /** Service nécessaire pour inviter du personnel. Son refus n'annule pas la création de l'auto-école. */
  private Mono<Void> enableStaff(AuthenticatedUser user) {
    return organizations.post(user, "/{org}/services", Map.of("serviceCode", "HRM"), ANY, user.organizationId()).then()
        .onErrorResume(error -> {
          LOGGER.warn("Service HRM non activé pour {} : {}", user.organizationId(), error.getMessage());
          return Mono.empty();
        });
  }

  @Override
  public Mono<Void> govern(AuthenticatedUser user, UUID organizationId, School.Decision decision, String reason) {
    String action = switch (decision) {
      case APPROVE -> "approve";
      case REJECT -> "reject";
      case SUSPEND -> "suspend";
      case REACTIVATE -> "reopen";
      case DEACTIVATE -> "close";
    };
    return organizations.post(user.within(organizationId), "/{org}/" + action, Map.of("reason", reason), ANY,
        organizationId).then();
  }

  @Override
  public Mono<UUID> createAgency(AuthenticatedUser user, String code, NewAgency a) {
    return findByCode(organizations.get(user, "/{org}/agencies", CODED_LIST, user.organizationId()), code)
        .switchIfEmpty(Mono.defer(() -> organizations.post(user, "/{org}/agencies",
            agency(code, a.name(), a.address(), a.phone(), a.email()), CODED, user.organizationId()).map(Coded::id)));
  }

  @Override
  public Mono<Void> updateAgency(AuthenticatedUser user, Site s) {
    return organizations.patch(user, "/{org}/agencies/{id}",
        agency(s.kernelCode(), s.name(), s.address(), s.phone(), s.email()), ANY, s.organizationId(), s.id()).then();
  }

  private static Map<String, Object> agency(String code, String name, Address a, String phone, String email) {
    return body("code", code, "name", name, "location", a.line(), "city", a.city(), "country", "CM", "latitude",
        a.location() == null ? null : a.location().latitude(), "longitude",
        a.location() == null ? null : a.location().longitude(), "phone", phone, "email", email, "active", true,
        "isPublic", true);
  }

  private static Mono<UUID> findByCode(Mono<List<Coded>> all, String code) {
    return all.flatMap(found -> Mono.justOrEmpty(found.stream().filter(c -> code.equals(c.code())).findFirst()))
        .map(Coded::id);
  }

  @Override
  public Mono<Invitation> invite(AuthenticatedUser user, UUID siteId, Invitee i) {
    return members(user).flatMap(all -> all.stream().anyMatch(m -> i.email().equalsIgnoreCase(m.email())
            && (m.agencyId() == null || siteId.equals(m.agencyId())))
        ? Mono.<Member>error(DomainException.conflict("ASSIGNMENT_ALREADY_EXISTS",
            "Cette personne est déjà affectée à ce site ou invitée."))
        : hrm.post(user, "/api/employees/invite?organizationId={org}", body("email", i.email(), "firstName",
            i.firstName(), "lastName", i.lastName(), "phoneNumber", i.phone(), "agencyId", siteId, "jobTitle",
            i.role().name(), "permissions", Permission.of(i.role())), MEMBER, user.organizationId()))
        .map(m -> new Invitation(m.id(), siteId, i.email(), i.role(), m.status()));
  }

  @Override
  public Mono<Void> revoke(AuthenticatedUser user, UUID membershipId) {
    return members(user).flatMap(all -> all.stream().anyMatch(m -> membershipId.equals(m.id()))
        ? hrm.delete(user, "/api/employees/{id}", membershipId)
        : Mono.error(DomainException.notFound("Affectation")));
  }

  private Mono<List<Member>> members(AuthenticatedUser user) {
    return hrm.get(user, "/api/employees?organizationId={org}", MEMBERS, user.organizationId());
  }

  /** Corps JSON sans les valeurs absentes : le Kernel ne doit pas les prendre pour un effacement. */
  private static Map<String, Object> body(Object... pairs) {
    Map<String, Object> body = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      if (pairs[i + 1] != null) body.put((String) pairs[i], pairs[i + 1]);
    }
    return body;
  }

  record Coded(UUID id, String code) {
  }

  record Account(UUID businessActorId) {
  }

  record Member(UUID id, String email, UUID agencyId, String status) {
  }
}
