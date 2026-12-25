package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.application.port.in.BrowseCatalogueUseCase.OpenOffer;
import com.yowyob.DrissmanBackend.application.port.out.SchoolRepositoryPort.PublicSite;
import com.yowyob.DrissmanBackend.domain.model.Address;
import com.yowyob.DrissmanBackend.domain.model.DocumentType;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.Offer;
import com.yowyob.DrissmanBackend.domain.model.OfferTerms;
import com.yowyob.DrissmanBackend.domain.model.OpeningHours;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.SchoolStatus;
import com.yowyob.DrissmanBackend.domain.model.Site;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Formes JSON des auto-écoles, sites et offres. */
final class CatalogueViews {

    /** Un milliard de FCFA : évite tout dépassement, loin au-dessus d'un prix réel. */
    private static final long MAX_AMOUNT = 1_000_000_000L;
    /** Règle de la plateforme, affichée avant toute souscription (EF-VIS-005). */
    private static final String REFUND_POLICY = "Aucun remboursement après la souscription.";

    private CatalogueViews() {
    }

    record Money(@NotNull @Min(0) @Max(MAX_AMOUNT) Long amount, @NotNull @Pattern(regexp = "XAF") String currency) {
        static Money of(long amount) {
            return new Money(amount, "XAF");
        }
    }

    record SchoolView(UUID id, String legalName, String tradeName, String approvalNumber, Address address,
            String phone, String email, SchoolStatus status, Instant createdAt) {
        static SchoolView of(School s) {
            return new SchoolView(s.id(), s.legalName(), s.tradeName(), s.approvalNumber(), s.address(), s.phone(),
                    s.email(), s.status(), s.createdAt());
        }
    }

    record SiteView(UUID id, UUID organizationId, String name, Address address, String phone, String email,
            List<OpeningHours> openingHours, Set<LicenceCode> licenceCategories, String status, int version) {
        static SiteView of(Site s) {
            return new SiteView(s.id(), s.organizationId(), s.name(), s.address(), s.phone(), s.email(),
                    s.openingHours(), s.licenceCategories(), s.active() ? "ACTIVE" : "INACTIVE", s.version());
        }
    }

    /**
     * {@code verified} : seules les auto-écoles approuvées arrivent jusqu'à la vitrine. {@code lowestPrice} : prix
     * « à partir de » des offres ouvertes retenues par la recherche (DOM-03), absent s'il n'y en a pas.
     */
    record PublicSiteSummaryView(UUID id, UUID organizationId, String name, String city, String district,
            Integer distanceMeters, Set<LicenceCode> licenceCategories, boolean verified, Money lowestPrice) {
        static PublicSiteSummaryView of(PublicSite p) {
            Site s = p.site();
            return new PublicSiteSummaryView(s.id(), s.organizationId(), s.name(), s.address().city(),
                    s.address().district(), p.distanceMeters(), s.licenceCategories(), true,
                    p.lowestPrice() == null ? null : Money.of(p.lowestPrice()));
        }
    }

    record PublicSiteView(UUID id, UUID organizationId, String organizationName, String name, Address address,
            String phone, String email, List<OpeningHours> openingHours, Set<LicenceCode> licenceCategories,
            boolean verified) {
        static PublicSiteView of(PublicSite p) {
            Site s = p.site();
            return new PublicSiteView(s.id(), s.organizationId(), p.organizationName(), s.name(), s.address(),
                    s.phone(), s.email(), s.openingHours(), s.licenceCategories(), true);
        }
    }

    record InstallmentView(@NotNull @Min(1) Integer rank, @NotNull @Valid Money amount,
            @NotNull @Min(0) @Max(3650) Integer dueDaysAfterSubmission) {
        static List<InstallmentView> of(OfferTerms t) {
            return t.installments().stream().map(i -> new InstallmentView(i.rank(), Money.of(i.amount()),
                    i.dueDaysAfterSubmission())).toList();
        }
    }

    record PublicOfferView(UUID id, UUID siteId, UUID offerVersionId, String name, LicenceCode licenceCategory,
            Money trainingPrice, Money examFee, boolean examFeeIncluded, Money totalPrice, int theoryMinutes,
            int practicalMinutes, List<String> includedServices, List<String> excludedServices,
            String cancellationPolicy, String refundPolicy, List<DocumentType> requiredDocuments,
            List<InstallmentView> installments, Instant validUntil, Integer minimumAge) {
        static PublicOfferView of(OpenOffer open) {
            Offer o = open.offer();
            OfferTerms t = o.terms();
            return new PublicOfferView(o.id(), o.siteId(), o.versionId(), t.name(), t.licenceCategory(),
                    Money.of(t.trainingPrice()), Money.of(t.examFee()), t.examFeeIncluded(), Money.of(t.totalPrice()),
                    t.theoryMinutes(), t.practicalMinutes(), t.includedServices(), t.excludedServices(),
                    t.cancellationPolicy(), REFUND_POLICY, open.requiredDocuments(), InstallmentView.of(t),
                    t.validUntil(), open.minimumAge());
        }
    }

    record OfferView(UUID id, UUID siteId, UUID versionId, int versionNumber, Offer.Status status, String name,
            LicenceCode licenceCategory, Money trainingPrice, Money examFee, boolean examFeeIncluded, Money totalPrice,
            int theoryMinutes, int practicalMinutes, List<String> includedServices, List<String> excludedServices,
            String cancellationPolicy, List<DocumentType> additionalDocuments, List<InstallmentView> installments,
            Instant validFrom, Instant validUntil, Integer capacity, int enrolledCount, Instant publishedAt,
            int version) {
        static OfferView of(Offer o, Instant now) {
            OfferTerms t = o.terms();
            return new OfferView(o.id(), o.siteId(), o.versionId(), o.versionNumber(), o.statusAt(now), t.name(),
                    t.licenceCategory(), Money.of(t.trainingPrice()), Money.of(t.examFee()), t.examFeeIncluded(),
                    Money.of(t.totalPrice()), t.theoryMinutes(), t.practicalMinutes(), t.includedServices(),
                    t.excludedServices(), t.cancellationPolicy(), t.additionalDocuments(), InstallmentView.of(t),
                    t.validFrom(), t.validUntil(), t.capacity(), o.seatsTaken(), o.publishedAt(), o.version());
        }
    }

    record OfferInput(@NotBlank @Size(max = 200) String name, @NotNull LicenceCode licenceCategory,
            @NotNull @Valid Money trainingPrice, @NotNull @Valid Money examFee, @NotNull Boolean examFeeIncluded,
            @NotNull @Min(0) @Max(600_000) Integer theoryMinutes,
            @NotNull @Min(0) @Max(600_000) Integer practicalMinutes,
            @NotNull @Size(max = 50) List<@NotBlank @Size(max = 200) String> includedServices,
            @NotNull @Size(max = 50) List<@NotBlank @Size(max = 200) String> excludedServices,
            @NotBlank @Size(max = 4000) String cancellationPolicy, List<@NotNull DocumentType> additionalDocuments,
            @NotEmpty @Size(max = 24) List<@NotNull @Valid InstallmentView> installments, @NotNull Instant validFrom,
            @NotNull Instant validUntil, @Min(1) Integer capacity) {
        OfferTerms toTerms() {
            return new OfferTerms(name.trim(), licenceCategory, trainingPrice.amount(), examFee.amount(),
                    examFeeIncluded, theoryMinutes, practicalMinutes, includedServices, excludedServices,
                    cancellationPolicy.trim(), additionalDocuments == null ? List.of()
                            : additionalDocuments.stream().distinct().toList(),
                    installments.stream().map(i -> new OfferTerms.Installment(i.rank(), i.amount().amount(),
                            i.dueDaysAfterSubmission())).toList(), validFrom, validUntil, capacity);
        }
    }
}
