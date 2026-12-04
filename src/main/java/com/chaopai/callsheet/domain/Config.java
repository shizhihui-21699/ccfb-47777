package com.chaopai.callsheet.domain;

/**
 * 排期约束与取舍参数。所有成本项单位均为人民币元，权重为乘法系数：
 * 引擎把“转场费、演员档期费、拍摄日基础成本、夜戏附加、雨天缺口惩罚”
 * 统一到同一货币量纲下做加权优化，权重供调度员按策略倾斜。
 */
public class Config {
    public String projectTitle = "《潮起滨江》";
    /** 开机日期（ISO），第 1 个拍摄日 */
    public String startDate = "2026-03-02";

    /** 单个拍摄日总拍摄工时上限（小时） */
    public double dayCapacityHours = 10.0;
    /** 童星每日拍摄工时上限（小时，全局默认；演员可单独覆盖） */
    public double childMaxHours = 8.0;
    /** 夜戏收工后到次日 call 的最短休整时间（小时） */
    public double minRestHours = 12.0;
    /** 外景雨天替补内景的查找窗口（向后若干个拍摄日） */
    public int rainWindowDays = 3;
    /** 相邻两个不同场景之间的一次转场综合成本（运输、置景、剧组待机） */
    public double transitionCost = 45_000;
    /** 每个拍摄日的基础运行成本（主创、设备、餐车、场地等，不含演员档期） */
    public double dayOverheadCost = 38_000;
    /** 每个含夜戏的拍摄日的附加成本（夜补、灯光、夜餐） */
    public double nightDayCost = 12_000;
    /** 每缺少 1 小时雨天替补内景的惩罚（元），保证硬要求被满足 */
    public double rainGapPenaltyPerHour = 300_000;
    /** 硬约束（容量/童星工时）破坏的每小时惩罚 */
    public double hardViolationPenaltyPerHour = 1_000_000;

    // —— 取舍权重（页面策略预设会改这四个）——
    public double wTransition = 1.0;
    public double wActor = 1.0;
    public double wDay = 1.0;
    public double wNight = 1.0;

    /** 场次级模拟退火迭代次数（块排列搜索固定 40k） */
    public int saIterations = 35_000;
    /** 随机种子，保证同参数结果可复现 */
    public long seed = 20261205L;

    /** 每拍多少个拍摄日插入一个休息日；0 表示连续拍摄（默认，短剧常见赶工） */
    public int restEveryShootDays = 0;

    public Config copy() {
        Config c = new Config();
        c.projectTitle = projectTitle;
        c.startDate = startDate;
        c.dayCapacityHours = dayCapacityHours;
        c.childMaxHours = childMaxHours;
        c.minRestHours = minRestHours;
        c.rainWindowDays = rainWindowDays;
        c.transitionCost = transitionCost;
        c.dayOverheadCost = dayOverheadCost;
        c.nightDayCost = nightDayCost;
        c.rainGapPenaltyPerHour = rainGapPenaltyPerHour;
        c.hardViolationPenaltyPerHour = hardViolationPenaltyPerHour;
        c.wTransition = wTransition;
        c.wActor = wActor;
        c.wDay = wDay;
        c.wNight = wNight;
        c.saIterations = saIterations;
        c.seed = seed;
        c.restEveryShootDays = restEveryShootDays;
        return c;
    }
}
