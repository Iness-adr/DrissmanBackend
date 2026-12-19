package com.yowyob.DrissmanBackend.adapter.in.web;

import com.yowyob.DrissmanBackend.application.port.in.ConsultLessonsUseCase.Quotas;
import com.yowyob.DrissmanBackend.application.port.in.ManageResourcesUseCase.Blocked;
import com.yowyob.DrissmanBackend.application.port.in.ManageResourcesUseCase.Staff;
import com.yowyob.DrissmanBackend.domain.model.AbsenceReport;
import com.yowyob.DrissmanBackend.domain.model.Lesson;
import com.yowyob.DrissmanBackend.domain.model.LessonCounts;
import com.yowyob.DrissmanBackend.domain.model.LessonStatus;
import com.yowyob.DrissmanBackend.domain.model.LicenceCode;
import com.yowyob.DrissmanBackend.domain.model.PersonRef;
import com.yowyob.DrissmanBackend.domain.model.QuotaBalance;
import com.yowyob.DrissmanBackend.domain.model.QuotaMovement;
import com.yowyob.DrissmanBackend.domain.model.Vehicle;
import com.yowyob.DrissmanBackend.domain.model.WeeklySlot;
import java.time.DayOfWeek;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Formes JSON de docs/api/drissman-openapi.yaml, séparées du domaine. */
final class ApiViews {

    private ApiViews() {
    }

    record VehicleRef(UUID id, String registration) {
    }

    record LessonView(UUID id, UUID enrollmentId, UUID siteId, PersonRef student, PersonRef instructor,
            VehicleRef vehicle, Instant startsAt, Instant endsAt, int durationMinutes, String meetingPoint,
            LessonStatus status, Instant absenceReportedAt, Instant startedAt,
            Instant completedAt, int version) {
        static LessonView of(Lesson l) {
            return new LessonView(l.id(), l.enrollmentId(), l.siteId(), l.student(), l.instructor(),
                    new VehicleRef(l.vehicleId(), l.vehicleRegistration()), l.slot().startsAt(), l.slot().endsAt(),
                    l.slot().minutes(), l.meetingPoint(), l.status(), l.absenceReportedAt(), l.startedAt(),
                    l.completedAt(), l.version());
        }
    }

    record AbsenceReportView(UUID id, UUID lessonId, Instant lessonStartsAt, UUID studentId, UUID reportedBy,
            String reason, Instant reportedAt) {
        static AbsenceReportView of(AbsenceReport r) {
            return new AbsenceReportView(r.id(), r.lessonId(), r.lessonStartsAt(), r.studentId(), r.reportedBy(),
                    r.reason(), r.reportedAt());
        }
    }

    record VehicleView(UUID id, UUID siteId, String registration, String brand, String model,
            Set<LicenceCode> licenceCategories, int version) {
        static VehicleView of(Vehicle v) {
            return new VehicleView(v.id(), v.siteId(), v.registration(), v.brand(), v.model(), v.licenceCategories(),
                    v.version());
        }
    }

    record UnavailabilityView(UUID id, Instant startsAt, Instant endsAt, String reason,
            List<LessonView> impactedLessons) {
        static UnavailabilityView of(Blocked b) {
            return new UnavailabilityView(b.unavailability().id(), b.unavailability().slot().startsAt(),
                    b.unavailability().slot().endsAt(), b.unavailability().reason(),
                    b.impactedLessons().stream().map(LessonView::of).toList());
        }
    }

    record AssignmentView(UUID id, UUID siteId, PersonRef user, String roleName, Set<LicenceCode> licenceCategories) {
        static AssignmentView of(UUID siteId, Staff s) {
            return new AssignmentView(s.membershipId(), siteId, s.user(), s.roleName(), s.licenceCategories());
        }
    }

    record WeeklySlotView(DayOfWeek day, String startsAt, String endsAt) {
        static WeeklySlotView of(WeeklySlot s) {
            return new WeeklySlotView(s.day(), s.startsAt().toString(), s.endsAt().toString());
        }
    }

    record AvailabilityView(UUID siteId, List<WeeklySlotView> slots) {
        static AvailabilityView of(UUID siteId, List<WeeklySlot> slots) {
            return new AvailabilityView(siteId, slots.stream().map(WeeklySlotView::of).toList());
        }
    }

    record BalanceView(int purchasedMinutes, int plannedMinutes, int completedMinutes, int cancelledMinutes,
            int deductedMinutes, int remainingMinutes) {
        static BalanceView of(QuotaBalance b) {
            return new BalanceView(b.purchasedMinutes(), b.plannedMinutes(), b.completedMinutes(),
                    b.cancelledMinutes(), b.deductedMinutes(), b.remainingMinutes());
        }
    }

    record QuotasView(BalanceView theory, BalanceView practice, LessonCounts lessons, List<QuotaMovement> movements) {
        static QuotasView of(Quotas q) {
            return new QuotasView(BalanceView.of(q.theory()), BalanceView.of(q.practice()), q.lessons(),
                    q.movements());
        }
    }
}
