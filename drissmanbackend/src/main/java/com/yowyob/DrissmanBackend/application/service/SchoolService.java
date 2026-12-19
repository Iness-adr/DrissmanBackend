package com.yowyob.DrissmanBackend.application.service;

import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ManageSchoolsUseCase;
import com.yowyob.DrissmanBackend.application.port.out.AuditPort;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort.Invitation;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort.Invitee;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort.NewAgency;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort.NewOrganization;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort;
import com.yowyob.DrissmanBackend.application.port.out.TransactionPort;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.application.security.OwnerContext;
import com.yowyob.DrissmanBackend.application.security.Permission;
import com.yowyob.DrissmanBackend.application.security.SiteAccess;
import com.yowyob.DrissmanBackend.domain.model.DomainException;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.SchoolStatus;
import com.yowyob.DrissmanBackend.domain.model.Site;
import com.yowyob.DrissmanBackend.domain.model.StaffRole;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class SchoolService implements ManageSchoolsUseCase {

    private static final String OWNER = "SUPER_GERANT";

    private final SiteAccess access;
    private final OwnerContext owners;
    private final TransactionPort transaction;
    private final IdempotencyGuard idempotency;
    private final OrganizationRegistryPort registry;
    private final SchoolRepositoryPort schools;
    private final AuditPort audit;
    private final Clock clock;

    public SchoolService(SiteAccess access, OwnerContext owners, TransactionPort transaction,
            IdempotencyGuard idempotency, OrganizationRegistryPort registry, SchoolRepositoryPort schools,
            AuditPort audit, Clock clock) {
        this.access = access;
        this.owners = owners;
        this.transaction = transaction;
        this.idempotency = idempotency;
        this.registry = registry;
        this.schools = schools;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- auto-écoles

    /** L'organisation naît dans le Kernel ; si la suite échoue, rejouer la demande retrouve la même. */
    @Override
    public Mono<School> register(AuthenticatedUser user, UUID key, NewSchool c) {
        return registry.createOrganization(user, kernelCode(key), new NewOrganization(c.legalName(), c.tradeName(),
                        c.approvalNumber(), c.phone(), c.email()))
                .flatMap(id -> transaction.execute(user, () -> idempotency.once(user.userId(), key,
                        List.of("school", c), this::load, School::id, () -> schools.insert(new School(id,
                                        user.userId(), c.legalName(), c.tradeName(), c.approvalNumber(), c.address(),
                                        c.phone(), c.email(), SchoolStatus.PENDING, clock.instant()))
                                .flatMap(s -> audited(user, OWNER, s.id(), "SCHOOL_REGISTERED", "SCHOOL", s.id(), null,
                                        null, s)))));
    }

    /** Code court et stable : la même demande produit toujours le même. */
    private static String kernelCode(UUID key) {
        return "DRS-" + key.toString().replace("-", "").substring(0, 20).toUpperCase();
    }

    @Override
    public Mono<School> school(AuthenticatedUser user, UUID organizationId) {
        if (user.has(Permission.PLATFORM_MANAGE)) return transaction.execute(user, () -> load(organizationId));
        return transaction.execute(user, () -> load(organizationId))
                // Une auto-école approuvée est lisible par tous en vitrine, mais pas sa fiche complète.
                .filter(s -> s.ownerId().equals(user.userId()) || (organizationId.equals(user.organizationId())
                        && user.has(Permission.LESSON_READ)))
                .switchIfEmpty(Mono.error(() -> DomainException.notFound("Auto-école")));
    }

    @Override
    public Mono<Page<School>> schoolsToReview(AuthenticatedUser user, SchoolStatus status, int page, int size) {
        return platform(user).then(Mono.defer(() -> transaction.execute(user,
                () -> schools.search(status, page, size))));
    }

    @Override
    public Mono<School> decide(AuthenticatedUser user, UUID organizationId, School.Decision decision, String reason) {
        return platform(user)
                // Contrôle avant l'appel : une décision impossible ne doit rien changer dans le Kernel.
                .then(Mono.defer(() -> transaction.execute(user, () -> load(organizationId))))
                .map(s -> s.decide(decision))
                .flatMap(s -> registry.govern(user, organizationId, decision, reason))
                .then(Mono.defer(() -> transaction.execute(user, () -> schools.findForUpdate(organizationId)
                        .flatMap(before -> schools.updateStatus(before.decide(decision)).flatMap(after -> audited(user,
                                "SUPER_ADMIN", organizationId, "SCHOOL_" + decision.name(), "SCHOOL", organizationId,
                                reason, before, after))))));
    }

    private static Mono<Void> platform(AuthenticatedUser user) {
        return user.has(Permission.PLATFORM_MANAGE) ? Mono.empty()
                : Mono.error(DomainException.forbidden("Réservé au super-administrateur."));
    }

    private Mono<School> load(UUID id) {
        return schools.find(id).switchIfEmpty(Mono.error(() -> DomainException.notFound("Auto-école")));
    }

    // ---------------------------------------------------------------- sites

    /** Possible dès la création de l'auto-école : le propriétaire prépare tout avant l'approbation. */
    @Override
    public Mono<Site> createSite(AuthenticatedUser user, UUID key, UUID organizationId, SiteDetails d) {
        String code = kernelCode(key);
        return owner(user, organizationId).flatMap(owner -> transaction.execute(owner, () -> load(organizationId))
                .flatMap(school -> school.status() == SchoolStatus.PENDING || school.status() == SchoolStatus.ACTIVE
                        ? registry.createAgency(owner, code, new NewAgency(d.name(), d.address(), d.phone(), d.email()))
                        : Mono.error(DomainException.conflict("ORGANIZATION_NOT_ACTIVE",
                                "Cette auto-école est " + school.status() + ".")))
                .flatMap(id -> transaction.execute(owner, () -> idempotency.once(user.userId(), key,
                        List.of("site", organizationId, d), this::loadSite, Site::id,
                        () -> schools.insert(new Site(id, organizationId, code, d.name(), d.address(), d.phone(),
                                        d.email(), d.openingHours() == null ? List.of() : d.openingHours(),
                                        d.licenceCategories(), true, 1))
                                .flatMap(s -> audited(owner, OWNER, organizationId, "SITE_CREATED", "SITE", s.id(),
                                        null, null, s))))));
    }

    @Override
    public Mono<Page<Site>> sites(AuthenticatedUser user, UUID organizationId, int page, int size) {
        Mono<AuthenticatedUser> reader = organizationId.equals(user.organizationId()) && user.siteId() == null
                && user.has(Permission.LESSON_READ) ? Mono.just(user) : owner(user, organizationId);
        return reader.flatMap(u -> transaction.execute(u, () -> schools.sites(organizationId, page, size)));
    }

    /** Le propriétaire agit sur l'auto-école nommée dans l'adresse, même s'il en a plusieurs. */
    private Mono<AuthenticatedUser> owner(AuthenticatedUser user, UUID organizationId) {
        return owners.resolve(user, organizationId)
                .filter(u -> u.owner() && organizationId.equals(u.organizationId()))
                .switchIfEmpty(Mono.error(() -> DomainException.forbidden("Réservé au propriétaire de l'auto-école.")));
    }

    @Override
    public Mono<Site> site(AuthenticatedUser user, UUID siteId) {
        return access.check(user, siteId, Permission.ENROLLMENT_READ)
                .flatMap(ok -> ok ? Mono.<Void>empty() : access.require(user, siteId, Permission.STAFF_MANAGE))
                .then(Mono.defer(() -> transaction.execute(user, () -> loadSite(siteId))));
    }

    @Override
    public Mono<Site> updateSite(AuthenticatedUser user, UUID siteId, int expectedVersion, SiteDetails c) {
        return access.require(user, siteId, Permission.STAFF_MANAGE)
                .then(Mono.defer(() -> transaction.execute(user, () -> loadSite(siteId))))
                .flatMap(before -> {
                    if (before.version() != expectedVersion) return Mono.error(LessonService.staleVersion());
                    Site after = new Site(before.id(), before.organizationId(), before.kernelCode(),
                            or(c.name(), before.name()), or(c.address(), before.address()),
                            or(c.phone(), before.phone()), or(c.email(), before.email()),
                            or(c.openingHours(), before.openingHours()),
                            or(c.licenceCategories(), before.licenceCategories()), before.active(),
                            before.version() + 1);
                    return registry.updateAgency(user, after).then(Mono.defer(() -> transaction.execute(user,
                            () -> schools.update(after).flatMap(s -> audited(user, "GERANT", s.organizationId(),
                                    "SITE_UPDATED", "SITE", siteId, null, before, s)))));
                });
    }

    private static <T> T or(T wanted, T current) {
        return wanted == null ? current : wanted;
    }

    private Mono<Site> loadSite(UUID id) {
        return schools.findSite(id).switchIfEmpty(Mono.error(() -> DomainException.notFound("Site")));
    }

    // ---------------------------------------------------------------- collaborateurs

    @Override
    public Mono<Invitation> invite(AuthenticatedUser user, UUID siteId, Invitee invitee) {
        if (invitee.role() == StaffRole.GERANT && !user.owner()) {
            return Mono.error(DomainException.forbidden("Seul le propriétaire de l'auto-école nomme un gérant."));
        }
        return access.require(user, siteId, Permission.STAFF_MANAGE)
                .then(Mono.defer(() -> registry.invite(user, siteId, invitee)))
                .flatMap(i -> transaction.execute(user, () -> audited(user, "GERANT", user.organizationId(),
                        "STAFF_INVITED", "MEMBERSHIP", i.id(), null, null, i)));
    }

    @Override
    public Mono<Void> revoke(AuthenticatedUser user, UUID membershipId, String reason) {
        if (!user.owner()) {
            return Mono.error(DomainException.forbidden("Réservé au propriétaire de l'auto-école."));
        }
        return registry.revoke(user, membershipId).then(Mono.defer(() -> transaction.execute(user,
                () -> audited(user, OWNER, user.organizationId(), "STAFF_REVOKED", "MEMBERSHIP", membershipId, reason,
                        null, membershipId)))).then();
    }

    private <T> Mono<T> audited(AuthenticatedUser user, String role, UUID organizationId, String action, String type,
            UUID id, String reason, Object before, T after) {
        return audit.record(new AuditPort.Entry(user, role, organizationId, action, type, id, reason, before, after))
                .thenReturn(after);
    }
}
