package com.crewcall.model;

/** 当日某场戏的预估起止时间（已按场次工时 + 场间 15 分钟缓冲推演，跨午夜加次日标记由字符串体现）。 */
public record SceneTiming(
        String sceneId,
        String startTime,
        String endTime
) {
}
