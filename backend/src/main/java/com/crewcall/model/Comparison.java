package com.crewcall.model;

/** 传统初始排法（按剧本/场景出现顺序成块）与当前排期的关键指标对比，用于仪表盘呈现优化收益。 */
public record Comparison(
        double naiveScore,
        double currentScore,
        int starNaivePaidDays,
        int starCurrentPaidDays,
        double actorCostNaive,
        double actorCostCurrent,
        int rainUncoveredNaive,
        int rainUncoveredCurrent,
        int transferNaive,
        int transferCurrent
) {
}
