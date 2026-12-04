package com.chaopai.callsheet.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 当前排期方案：有序拍摄日 + 场次锁定标记（锁定的场次在“尊重锁定优化”时不被移动）。 */
public class Schedule {
    public List<DayPlan> days = new java.util.ArrayList<>();
    /** sceneId -> true 表示调度员在页面上锁了该场次 */
    public Map<String, Boolean> locked = new HashMap<>();
    /** 最近一次优化使用的策略名 */
    public String strategy = "默认均衡";

    public Schedule copyDeep() {
        Schedule s = new Schedule();
        for (DayPlan d : days) {
            s.days.add(d.copy());
        }
        s.locked = new HashMap<>(locked);
        s.strategy = strategy;
        return s;
    }
}
