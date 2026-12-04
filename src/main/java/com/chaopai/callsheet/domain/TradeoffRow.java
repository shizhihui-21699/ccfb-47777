package com.chaopai.callsheet.domain;

/** 策略对比（取舍分析）中的一行指标。 */
public class TradeoffRow {
    public String key;
    public String name;
    public String description;
    public int days;
    public int transitions;
    public int locationBlocks;
    public double actorCost;
    public double transitionCost;
    public double totalCost;
    public int topStarSpan;
    public String topStarName;
    public double rainGapHours;
}
