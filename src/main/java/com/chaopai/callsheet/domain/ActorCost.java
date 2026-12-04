package com.chaopai.callsheet.domain;

/** 单个演员的档期成本统计（按天计酬，从首拍到末拍跨天计费）。 */
public class ActorCost {
    public String actorId;
    public String name;
    public String role;
    public double dailyRate;
    public int firstDay;   // 1-based 展示
    public int lastDay;
    public int spanDays;   // 从进组到杀青的计费天数
    public int shootDays;  // 实际有戏的天数
    public double cost;
    public boolean child;
}
