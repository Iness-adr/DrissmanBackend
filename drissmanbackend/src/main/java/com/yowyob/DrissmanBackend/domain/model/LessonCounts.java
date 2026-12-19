package com.yowyob.DrissmanBackend.domain.model;

/**
 * Nombre de séances d'une inscription, affiché à l'élève.
 *
 * @param absences         absences constatées, plus les séances annulées après que l'élève a prévenu
 * @param reportedAbsences parmi elles, celles que l'élève avait signalées
 */
public record LessonCounts(int planned, int completed, int absences, int reportedAbsences) {
}
