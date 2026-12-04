package com.chaopai.callsheet.engine;

/** 一次方案评估的全部结果（同时承载指标，供 ViewBuilder 映射）。 */
public class Score {
    public double value;

    public int days;
    public int transitions;
    public int locationBlocks;
    public int nightDays;

    public double actorCost;
    public double transitionCost;
    public double dayCost;
    public double nightCost;
    public double rainGapHours;
    public double rainPenalty;
    public double overloadHours;
    public double childOverloadHours;
    public double hardPenalty;

    /** 按 Actor.idx 索引的演员档期统计 */
    public int[] firstDay;
    public int[] lastDay;
    public int[] spanDays;
    public int[] shootDays;
    public double[] actorCosts;

    public boolean hardFeasible() {
        return overloadHours <= 1e-6 && childOverloadHours <= 1e-6;
    }
}
