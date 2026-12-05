package com.crewcall.model;

/**
 * 演员档期跨度：从首个出场拍摄日（进组）到末次出场拍摄日（杀青）的
 * 日历日跨度与计酬成本。高日酬演员的 cost 对目标函数贡献最大。
 */
public record ActorSpan(
        String actorId,
        String name,
        String role,
        ActorType type,
        double dailyRate,
        Double childCapHours,
        int firstDayIndex,
        int lastDayIndex,
        String firstDate,
        String lastDate,
        int paidDays,
        int workDays,
        double cost
) {
}
