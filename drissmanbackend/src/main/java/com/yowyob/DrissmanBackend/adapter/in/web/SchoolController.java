package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.SchoolView;
import com.yowyob.DrissmanBackend.adapter.in.web.CatalogueViews.SiteView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ManageSchoolsUseCase;
import com.yowyob.DrissmanBackend.application.port.in.ManageSchoolsUseCase.NewSchool;
import com.yowyob.DrissmanBackend.application.port.in.ManageSchoolsUseCase.SiteDetails;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort.Invitation;
import com.yowyob.DrissmanBackend.application.port.out.OrganizationRegistryPort.Invitee;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.Address;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.OpeningHours;
import com.yowyob.DrissmanBackend.domain.model.School;
import com.yowyob.DrissmanBackend.domain.model.SchoolStatus;
import com.yowyob.DrissmanBackend.domain.model.StaffRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1")
public class SchoolController {

    private static final String KEY = "Idempotency-Key";
    private static final String NOT_BLANK = "(?s).*\\S.*";
    private static final String PHONE = "\\+?[0-9 ]{6,20}";
    private static final String TIME = "([01]\\d|2[0-3]):[0-5]\\d";

    private final ManageSchoolsUseCase schools;

    public SchoolController(ManageSchoolsUseCase schools) {
        this.schools = schools;
    }

    @PostMapping("/organizations")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<SchoolView> register(@CurrentUser AuthenticatedUser user, @RequestHeader(KEY) UUID key,
            @Valid @RequestBody SchoolInput body) {
        return schools.register(user, key, new NewSchool(body.legalName(), body.tradeName(), body.approvalNumber(),
                body.address().toAddress(), body.phone(), body.email())).map(SchoolView::of);
    }

    @GetMapping("/organizations/{organizationId}")
    public Mono<SchoolView> school(@CurrentUser AuthenticatedUser user, @PathVariable UUID organizationId) {
        return schools.school(user, organizationId).map(SchoolView::of);
    }

    @GetMapping("/admin/organizations")
    public Mono<Page<SchoolView>> toReview(@CurrentUser AuthenticatedUser user,
            @RequestParam(required = false) SchoolStatus status, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return schools.schoolsToReview(user, status, page, size).map(found -> found.map(SchoolView::of));
    }

    @PostMapping("/admin/organizations/{organizationId}/decisions")
    public Mono<SchoolView> decide(@CurrentUser AuthenticatedUser user, @PathVariable UUID organizationId,
            @Valid @RequestBody DecisionInput body) {
        return schools.decide(user, organizationId, body.decision(), body.reason()).map(SchoolView::of);
    }

    @GetMapping("/organizations/{organizationId}/sites")
    public Mono<Page<SiteView>> sites(@CurrentUser AuthenticatedUser user, @PathVariable UUID organizationId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return schools.sites(user, organizationId, page, size).map(found -> found.map(SiteView::of));
    }

    @PostMapping("/organizations/{organizationId}/sites")
    public Mono<ResponseEntity<SiteView>> createSite(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID organizationId, @RequestHeader(KEY) UUID key, @Valid @RequestBody SiteInput body) {
        return schools.createSite(user, key, organizationId, new SiteDetails(body.name(), body.address().toAddress(),
                        body.phone(), body.email(), hours(body.openingHours()), body.licenceCategories()))
                .map(s -> ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + s.version() + "\"")
                        .body(SiteView.of(s)));
    }

    @GetMapping("/sites/{siteId}")
    public Mono<ResponseEntity<SiteView>> site(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId) {
        return schools.site(user, siteId).map(s -> WebRequests.versioned(SiteView.of(s), s.version()));
    }

    @PatchMapping("/sites/{siteId}")
    public Mono<ResponseEntity<SiteView>> updateSite(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestHeader("If-Match") String ifMatch, @Valid @RequestBody SiteChanges body) {
        return schools.updateSite(user, siteId, WebRequests.version(ifMatch), new SiteDetails(body.name(),
                        body.address() == null ? null : body.address().toAddress(), body.phone(), body.email(),
                        hours(body.openingHours()), body.licenceCategories()))
                .map(s -> WebRequests.versioned(SiteView.of(s), s.version()));
    }

    @PostMapping("/sites/{siteId}/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<Invitation> invite(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @Valid @RequestBody InvitationInput body) {
        return schools.invite(user, siteId, new Invitee(body.email(), body.firstName(), body.lastName(), body.phone(),
                body.role()));
    }

    @PostMapping("/assignments/{assignmentId}/revocation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> revoke(@CurrentUser AuthenticatedUser user, @PathVariable UUID assignmentId,
            @Valid @RequestBody LessonController.Reason body) {
        return schools.revoke(user, assignmentId, body.reason());
    }

    private static List<OpeningHours> hours(List<HoursInput> input) {
        return input == null ? null : input.stream().map(h -> new OpeningHours(h.day(), h.opensAt(), h.closesAt()))
                .toList();
    }

    record PointInput(@NotNull @Min(-90) @Max(90) Double latitude, @NotNull @Min(-180) @Max(180) Double longitude) {
    }

    record AddressInput(@NotBlank @Size(max = 300) String line, @NotBlank @Size(max = 100) String city,
            @Size(max = 100) String district, @Valid PointInput location) {
        Address toAddress() {
            return new Address(line.trim(), city.trim(), district == null ? null : district.trim(),
                    location == null ? null : new Address.GeoPoint(location.latitude(), location.longitude()));
        }
    }

    record HoursInput(@NotNull DayOfWeek day, @NotNull @Pattern(regexp = TIME) String opensAt,
            @NotNull @Pattern(regexp = TIME) String closesAt) {
    }

    record SchoolInput(@NotBlank @Size(max = 200) String legalName, @Size(max = 200) @Pattern(regexp = NOT_BLANK)
            String tradeName, @NotBlank @Size(max = 80) String approvalNumber, @NotNull @Valid AddressInput address,
            @NotNull @Pattern(regexp = PHONE) String phone, @NotNull @Email @Size(max = 200) String email) {
    }

    record DecisionInput(@NotNull School.Decision decision, @NotBlank @Size(min = 3, max = 1000) String reason) {
    }

    record SiteInput(@NotBlank @Size(max = 200) String name, @NotNull @Valid AddressInput address,
            @NotNull @Pattern(regexp = PHONE) String phone, @Email @Size(max = 200) String email,
            List<@NotNull @Valid HoursInput> openingHours, @NotEmpty Set<@NotNull LicenceCode> licenceCategories) {
    }

    /** Champs facultatifs, mais jamais vides. */
    record SiteChanges(@Size(max = 200) @Pattern(regexp = NOT_BLANK) String name, @Valid AddressInput address,
            @Pattern(regexp = PHONE) String phone, @Email @Size(max = 200) String email,
            List<@NotNull @Valid HoursInput> openingHours, @Size(min = 1) Set<@NotNull LicenceCode> licenceCategories) {
    }

    record InvitationInput(@NotNull @Email @Size(max = 200) String email, @Size(max = 100) String firstName,
            @Size(max = 100) String lastName, @Pattern(regexp = PHONE) String phone, @NotNull StaffRole role) {
    }
}
