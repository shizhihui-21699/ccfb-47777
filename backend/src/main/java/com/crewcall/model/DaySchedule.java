package com.crewcall.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 一个拍摄日（通告单日）。{@code index} 是拍摄日序号（0 起）；
 * {@code date} 是展开日历后的真实日期，夜戏周转插入的休整日不占拍摄日序号。
 */
public record DaySchedule(
        int index,
        LocalDate date,
        String weekday,
        String crewCallTime,
        String callTime,
        CallKind callKind,
        boolean lateWrap,
        String locationId,
        String locationName,
        String zone,
        InOut primaryInOut,
        List<String> sceneIds,
        List<SceneTiming> timeline,
        List<ActorCall> actorCalls,
        double totalHours,
        Map<String, Double> childHours,
        int gapAfter,
        RainPlan rainPlan,
        List<String> notes
) {
}
