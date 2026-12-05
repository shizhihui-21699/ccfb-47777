package com.crewcall.model;

import java.time.LocalDate;

/**
 * 演员。
 *
 * <p>主演按天计酬：从其第一个拍摄日（进组）到最后一个拍摄日（杀青）之间的
 * <b>日历日</b>（含中间休整/转场间隔）都按 {@link #dailyRate} 计费，
 * 因此优化目标里 {@code rate × 跨度天数} 天然让高片酬演员的档期被压得最紧。
 *
 * @param childCapHours 童星每日拍摄工时上限（成人 null）
 * @param availableFrom 档期窗口起（可空）
 * @param availableTo   档期窗口止（可空）
 */
public record Actor(
        String id,
        String name,
        String role,
        ActorType type,
        double dailyRate,
        Double childCapHours,
        LocalDate availableFrom,
        LocalDate availableTo
) {
    public boolean isChild() {
        return type == ActorType.CHILD;
    }
}
