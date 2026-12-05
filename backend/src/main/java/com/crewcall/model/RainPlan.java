package com.crewcall.model;

/**
 * 外景日的雨天替补配对：把一个外景拍摄日与一个<b>未来的</b>、工时足够的
 * 雨备内景日 1:1 配对。应用预案时两个拍摄日整日后的场次内容互换。
 */
public record RainPlan(
        int extDayIndex,
        int coverDayIndex,
        String coverDate,
        String coverLocationId,
        String coverLocationName,
        int distance,
        double extHours,
        double coverHours,
        RainStatus status,
        boolean selfCover
) {
}
