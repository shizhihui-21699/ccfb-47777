package com.chaopai.callsheet.domain;

/** 演员。dailyRate 为按天计酬（元/天），从进组到杀青的档期天数都计费。 */
public class Actor {
    public String id;
    public String name;
    /** 领衔主演 / 主演 / 配角 / 童星 / 特约 */
    public String role;
    public double dailyRate;
    public boolean child;
    /** 童星每日拍摄工时上限（小时）；<=0 表示使用全局配置 */
    public double childMaxHours;
    /** 妆发准备分钟数，用于推算演员call time */
    public int makeupMinutes;
    /** 种子数据中的顺序，用于数组化评分 */
    public int idx;

    public Actor() {}

    public Actor(String id, String name, String role, double dailyRate, boolean child,
                 double childMaxHours, int makeupMinutes, int idx) {
        this.id = id;
        this.name = name;
        this.role = role;
        this.dailyRate = dailyRate;
        this.child = child;
        this.childMaxHours = childMaxHours;
        this.makeupMinutes = makeupMinutes;
        this.idx = idx;
    }
}
