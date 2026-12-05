package com.crewcall.model;

/** 排期结果的关键指标，供看板与仪表盘展示。 */
public record Metrics(
        int sceneCount,
        int dayCount,
        int calendarDays,
        int transferCount,
        int nightDayCount,
        int turnaroundGapCount,
        int exteriorDayCount,
        int rainCoveredDays,
        int rainPartialDays,
        int rainUncoveredDays,
        double rainUncoveredHours,
        double rainAvgDistance,
        int actorPaidDaysTotal,
        double actorCostTotal,
        int errorCount,
        int warningCount,
        double maxDayHours
) {
}
