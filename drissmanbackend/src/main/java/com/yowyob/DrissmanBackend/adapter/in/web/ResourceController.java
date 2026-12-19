package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.adapter.in.web.ApiViews.AssignmentView;
import com.yowyob.DrissmanBackend.adapter.in.web.ApiViews.AvailabilityView;
import com.yowyob.DrissmanBackend.adapter.in.web.ApiViews.UnavailabilityView;
import com.yowyob.DrissmanBackend.adapter.in.web.ApiViews.VehicleView;
import com.yowyob.DrissmanBackend.application.Page;
import com.yowyob.DrissmanBackend.application.port.in.ManageResourcesUseCase;
import com.yowyob.DrissmanBackend.application.port.in.ManageResourcesUseCase.VehicleCommand;
import com.yowyob.DrissmanBackend.application.security.AuthenticatedUser;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.TimeSlot;
import com.yowyob.DrissmanBackend.domain.model.WeeklySlot;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Véhicules, personnel et disponibilités d'un site. */
@RestController
@RequestMapping("/api/v1")
public class ResourceController {

    private final ManageResourcesUseCase resources;

    public ResourceController(ManageResourcesUseCase resources) {
        this.resources = resources;
    }

    @GetMapping("/sites/{siteId}/vehicles")
    public Mono<Page<VehicleView>> vehicles(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return resources.vehicles(user, siteId).map(all -> WebRequests.page(all, page, size).map(VehicleView::of));
    }

    @PostMapping("/sites/{siteId}/vehicles")
    public Mono<ResponseEntity<VehicleView>> create(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @Valid @RequestBody VehicleInput body) {
        return resources.createVehicle(user, siteId, body.toCommand())
                .map(v -> ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + v.version() + "\"")
                        .body(VehicleView.of(v)));
    }

    @GetMapping("/vehicles/{vehicleId}")
    public Mono<ResponseEntity<VehicleView>> vehicle(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID vehicleId) {
        return resources.vehicle(user, vehicleId).map(v -> WebRequests.versioned(VehicleView.of(v), v.version()));
    }

    @PutMapping("/vehicles/{vehicleId}")
    public Mono<ResponseEntity<VehicleView>> update(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID vehicleId, @RequestHeader("If-Match") String ifMatch,
            @Valid @RequestBody VehicleInput body) {
        return resources.updateVehicle(user, vehicleId, WebRequests.version(ifMatch), body.toCommand())
                .map(v -> WebRequests.versioned(VehicleView.of(v), v.version()));
    }

    @PostMapping("/vehicles/{vehicleId}/unavailabilities")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<UnavailabilityView> blockVehicle(@CurrentUser AuthenticatedUser user, @PathVariable UUID vehicleId,
            @Valid @RequestBody UnavailabilityCreate body) {
        return resources.blockVehicle(user, vehicleId, new TimeSlot(body.startsAt(), body.endsAt()), body.reason())
                .map(UnavailabilityView::of);
    }

    @PostMapping("/instructors/{instructorId}/unavailabilities")
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<UnavailabilityView> blockInstructor(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID instructorId, @Valid @RequestBody UnavailabilityCreate body) {
        return resources.blockInstructor(user, instructorId, new TimeSlot(body.startsAt(), body.endsAt()),
                body.reason()).map(UnavailabilityView::of);
    }

    @DeleteMapping("/unavailabilities/{unavailabilityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Mono<Void> cancelUnavailability(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID unavailabilityId) {
        return resources.cancelUnavailability(user, unavailabilityId);
    }

    @GetMapping("/sites/{siteId}/assignments")
    public Mono<Page<AssignmentView>> staff(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return resources.staff(user, siteId)
                .map(all -> WebRequests.page(all, page, size).map(s -> AssignmentView.of(siteId, s)));
    }

    @PutMapping("/sites/{siteId}/instructors/{instructorId}/licence-categories")
    public Mono<LicenceCategories> setLicences(@CurrentUser AuthenticatedUser user, @PathVariable UUID siteId,
            @PathVariable UUID instructorId, @Valid @RequestBody LicenceCategories body) {
        return resources.setLicences(user, siteId, instructorId, body.licenceCategories())
                .map(LicenceCategories::new);
    }

    @GetMapping("/instructors/{instructorId}/availability")
    public Mono<List<AvailabilityView>> availability(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID instructorId) {
        return resources.availability(user, instructorId).map(bySite -> bySite.entrySet().stream()
                .map(e -> AvailabilityView.of(e.getKey(), e.getValue())).toList());
    }

    @PutMapping("/instructors/{instructorId}/availability")
    public Mono<AvailabilityView> setAvailability(@CurrentUser AuthenticatedUser user,
            @PathVariable UUID instructorId, @Valid @RequestBody AvailabilityInput body) {
        return resources.setAvailability(user, body.siteId(), instructorId, body.slots().stream()
                        .map(s -> new WeeklySlot(s.day(), s.startsAt(), s.endsAt())).toList())
                .map(slots -> AvailabilityView.of(body.siteId(), slots));
    }

    record VehicleInput(@NotBlank @Size(max = 32) String registration, @Size(max = 80) String brand,
            @Size(max = 80) String model, @NotEmpty Set<@NotNull LicenceCode> licenceCategories) {
        VehicleCommand toCommand() {
            return new VehicleCommand(registration, brand, model, licenceCategories);
        }
    }

    record UnavailabilityCreate(@NotNull Instant startsAt, @NotNull Instant endsAt,
            @NotBlank @Size(max = 1000) String reason) {
    }

    record LicenceCategories(@NotNull Set<@NotNull LicenceCode> licenceCategories) {
    }

    record AvailabilityInput(@NotNull UUID siteId, @NotNull List<@Valid @NotNull SlotInput> slots) {
    }

    record SlotInput(@NotNull DayOfWeek day, @NotNull LocalTime startsAt, @NotNull LocalTime endsAt) {
    }
}
