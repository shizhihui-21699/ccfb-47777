package com.crewcall.model;

/** 通告单上一名演员的当日呼叫信息：按其当天第一场戏的开拍时间倒推化妆时间。 */
public record ActorCall(
        String actorId,
        String name,
        String role,
        String callTime,
        String firstSceneId,
        String firstScriptNo,
        double plannedHours,
        Double capHours
) {
}
