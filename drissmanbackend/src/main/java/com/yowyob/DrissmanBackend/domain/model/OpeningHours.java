package com.yowyob.DrissmanBackend.domain.model;

import java.time.DayOfWeek;

/** Heures locales, « HH:mm ». */
public record OpeningHours(DayOfWeek day, String opensAt, String closesAt) {
}
