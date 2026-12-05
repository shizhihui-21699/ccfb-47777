package com.crewcall.model;

import java.time.LocalDate;

/**
 * 排期优化配置。所有“取舍”都体现为这里的成本参数与权重：
 *
 * <ul>
 *   <li>{@code dayCapacityHours}：一个拍摄日最多安排的拍摄工时（不含化妆/转场缓冲）；</li>
 *   <li>{@code transferCostPerSwitch}：每次场景切换（转场）的综合成本（车队、布景、人工、损耗）；</li>
 *   <li>{@code baseDayCost}：剧组每个日历日的基础运营成本（人员班底、设备租赁、场地），
 *       因此夜戏后插入的休整间隔也会被计入，抑制无谓工期；</li>
 *   <li>{@code rainUncoveredHourCost}：每 1 小时外景没有雨备的风险成本（一个雨天天的损失量级）；</li>
 *   <li>{@code rainDistanceCost}：雨备配对在拍摄日序号上每相距 1 天的调换摩擦成本；</li>
 *   <li>{@code rainFarDayCost}：配对距离超过 {@code rainWindowDays} 后，每超出 1 天的
 *       额外操作风险成本（雨备必须是近期可互换的未来日）；</li>
 *   <li>四个 weight 为前端滑块可调的类别权重（默认均为 1，即按真实成本口径取舍）。</li>
 * </ul>
 */
public record OptimizeConfig(
        LocalDate startDate,
        double dayCapacityHours,
        double transferCostPerSwitch,
        double baseDayCost,
        double rainUncoveredHourCost,
        double rainDistanceCost,
        double rainFarDayCost,
        double weightTransfer,
        double weightActor,
        double weightBase,
        double weightRain,
        int iterations,
        long seed,
        int rainWindowDays,
        boolean childNoNight
) {
    public static OptimizeConfig defaults() {
        return new OptimizeConfig(
                LocalDate.of(2026, 3, 2),
                10.0,
                12_000.0,
                30_000.0,
                100_000.0,
                3_000.0,
                20_000.0,
                1.0, 1.0, 1.0, 1.0,
                250,
                20261206L,
                6,
                true
        );
    }

    /** 滑块权重取值合法范围兜底。 */
    public OptimizeConfig clampWeights() {
        return new OptimizeConfig(
                startDate, dayCapacityHours, transferCostPerSwitch, baseDayCost,
                rainUncoveredHourCost, rainDistanceCost, rainFarDayCost,
                Math.max(0, weightTransfer), Math.max(0, weightActor),
                Math.max(0, weightBase), Math.max(0, weightRain),
                iterations, seed, rainWindowDays, childNoNight);
    }
}
