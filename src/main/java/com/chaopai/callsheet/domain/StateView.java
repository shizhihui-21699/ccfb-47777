package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** GET /api/state 与所有写操作返回的完整前端状态。 */
public class StateView {
    public String title;
    public String startDate;
    public Config config;
    public List<Actor> actors = new ArrayList<>();
    public List<Location> locations = new ArrayList<>();
    public List<Scene> scenes = new ArrayList<>();
    public List<DayView> days = new ArrayList<>();
    public Map<String, Boolean> locked;
    public List<RainPlan> rainPlans = new ArrayList<>();
    public Metrics metrics;
    public SwapReport lastReport;
    /** 操作提示（成功/警告），前端 toast 用 */
    public String message;
}
