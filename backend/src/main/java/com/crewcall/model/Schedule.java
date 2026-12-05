package com.crewcall.model;

import java.time.LocalDate;
import java.util.List;

/** 一次完整排期结果（当前看板状态）。 */
public record Schedule(
        String title,
        LocalDate startDate,
        long solveMillis,
        String message,
        ScoreBreakdown score,
        Metrics metrics,
        List<Violation> violations,
        List<DaySchedule> days,
        List<RainPlan> rainPlans,
        List<ActorSpan> actorSpans,
        OptimizeConfig config,
        Comparison comparison
) {
    public Schedule withMessage(String message) {
        return new Schedule(title, startDate, solveMillis, message, score, metrics,
                violations, days, rainPlans, actorSpans, config, comparison);
    }

    public Schedule withSolveMillis(long millis) {
        return new Schedule(title, startDate, millis, message, score, metrics,
                violations, days, rainPlans, actorSpans, config, comparison);
    }

    public Schedule withComparison(Comparison comparison) {
        return new Schedule(title, startDate, solveMillis, message, score, metrics,
                violations, days, rainPlans, actorSpans, config, comparison);
    }
}
