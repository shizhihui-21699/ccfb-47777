package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;

/** 排期方案的指标汇总。 */
public class Metrics {
    public double score;
    public int days;
    public int sceneCount;
    public double totalHours;
    public double avgDayHours;
    /** 相邻场次场景不同的次数（= 转场次数） */
    public int transitions;
    /** 按场景连续段统计的场景区块数（同场景连拍段） */
    public int locationBlocks;
    public int nightDays;
    public double actorCost;
    public double transitionCost;
    public double dayCost;
    public double nightCost;
    public double rainGapHours;
    public double rainPenalty;
    public double totalCost;
    public int rainExtDays;
    public int rainCoveredDays;
    public List<ActorCost> actorCosts = new ArrayList<>();
    public List<Issue> issues = new ArrayList<>();
}
