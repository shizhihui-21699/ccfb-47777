package com.crewcall.model;

/** 目标函数的成本分解（单位：元）与加权总分。硬约束破坏另计巨额罚分。 */
public record ScoreBreakdown(
        double total,
        double transferCost,
        double actorCost,
        double baseCost,
        double rainCost,
        double hardPenalty,
        double weightTransfer,
        double weightActor,
        double weightBase,
        double weightRain
) {
}
