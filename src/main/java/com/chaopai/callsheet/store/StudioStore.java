package com.chaopai.callsheet.store;

import com.chaopai.callsheet.domain.Config;
import com.chaopai.callsheet.domain.DayPlan;
import com.chaopai.callsheet.domain.Scene;
import com.chaopai.callsheet.domain.Schedule;
import com.chaopai.callsheet.domain.StateView;
import com.chaopai.callsheet.domain.SwapReport;
import com.chaopai.callsheet.domain.TradeoffRow;
import com.chaopai.callsheet.engine.EngineData;
import com.chaopai.callsheet.engine.RainPlanner;
import com.chaopai.callsheet.engine.Scheduler;
import com.chaopai.callsheet.engine.Score;
import com.chaopai.callsheet.engine.ViewBuilder;
import com.chaopai.callsheet.seed.SeedData;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 内存剧组数据与当前排期状态（重启回到种子数据 + 默认最优排期）。 */
@Component
public class StudioStore {

    private final EngineData data = new EngineData(
            SeedData.actors(), SeedData.locations(), SeedData.scenes());

    public Config config = new Config();
    public Schedule schedule;
    private Schedule rainSnapshot;
    private SwapReport lastReport;

    @Value("${chaopai.scheduler.iterations:35000}")
    private int defaultIterations;

    @PostConstruct
    void init() {
        config.saIterations = defaultIterations;
        schedule = Scheduler.globalSchedule(data, config);
    }

    public EngineData data() {
        return data;
    }

    public synchronized StateView state() {
        return ViewBuilder.build(data, config, schedule, lastReport, null);
    }

    public synchronized StateView optimize(Double wTransition, Double wActor, Double wDay,
                                           Double wNight, String mode, Integer iterations) {
        if (wTransition != null) config.wTransition = clamp(wTransition, 0, 5);
        if (wActor != null) config.wActor = clamp(wActor, 0, 5);
        if (wDay != null) config.wDay = clamp(wDay, 0, 5);
        if (wNight != null) config.wNight = clamp(wNight, 0, 5);
        if (iterations != null) config.saIterations = (int) clamp(iterations, 5_000, 120_000);

        boolean hasLock = schedule.locked.values().stream().anyMatch(Boolean.TRUE::equals);
        boolean global = "global".equalsIgnoreCase(mode) || (mode == null && !hasLock);
        if (global) {
            schedule = Scheduler.globalSchedule(data, config);
        } else {
            schedule = Scheduler.refineSchedule(schedule, data, config);
        }
        rainSnapshot = null;
        lastReport = null;
        return ViewBuilder.build(data, config, schedule, null,
                "排期已重新优化：" + schedule.strategy);
    }

    /** 手工拖拽场次到目标日；硬约束冲突时回滚并抛出 409。 */
    public synchronized StateView assign(String sceneId, Integer dayIndex, Integer position) {
        Scene sc = data.sceneById.get(sceneId);
        if (sc == null) throw new ApiException(400, "未知场次：" + sceneId, List.of());
        if (dayIndex == null || dayIndex < 0) throw new ApiException(400, "缺少目标拍摄日", List.of());

        int from = Scheduler.dayOf(schedule.days, sceneId);
        if (from < 0) throw new ApiException(400, "场次当前不在排期中", List.of());
        DayPlan fromDay = schedule.days.get(from);
        int fromPos = fromDay.sceneIds.indexOf(sceneId);
        fromDay.sceneIds.remove(fromPos);

        int oldSize = schedule.days.size();
        boolean createdDay = dayIndex >= oldSize;
        DayPlan toDay;
        if (createdDay) {
            toDay = new DayPlan();
            schedule.days.add(toDay);
        } else {
            toDay = schedule.days.get(dayIndex);
        }
        int pos = position == null ? toDay.sceneIds.size()
                : Math.max(0, Math.min(position, toDay.sceneIds.size()));
        toDay.sceneIds.add(pos, sceneId);

        boolean toOk = Scheduler.dayValid(toDay, config, data);
        boolean fromOk = Scheduler.dayValid(fromDay, config, data);
        if (!toOk || !fromOk) {
            List<String> violations = new ArrayList<>();
            if (!toOk) violations.addAll(describeDayViolations(toDay, "目标日"));
            if (!fromOk) violations.addAll(describeDayViolations(fromDay, "原日"));
            toDay.sceneIds.remove(sceneId);
            fromDay.sceneIds.add(Math.min(fromPos, fromDay.sceneIds.size()), sceneId);
            if (createdDay) schedule.days.remove(toDay);
            throw new ApiException(409, "移动被拒绝：会违反日工时或童星时长硬约束", violations);
        }

        Scheduler.compactEmptyDays(schedule.days);
        lastReport = null;
        return ViewBuilder.build(data, config, schedule, null,
                "已把第 " + sc.no + " 场《" + sc.title + "》移到第 " + (dayIndex + 1) + " 个拍摄日");
    }

    public synchronized StateView setLock(String sceneId, boolean locked) {
        if (!data.sceneById.containsKey(sceneId)) throw new ApiException(400, "未知场次", List.of());
        if (locked) schedule.locked.put(sceneId, true);
        else schedule.locked.remove(sceneId);
        return ViewBuilder.build(data, config, schedule, lastReport,
                locked ? "已锁定该场次：优化时保持在当前拍摄日" : "已解除锁定");
    }

    public synchronized StateView weatherSwap(int dayIndex) {
        if (dayIndex < 0 || dayIndex >= schedule.days.size()) {
            throw new ApiException(400, "非法拍摄日", List.of());
        }
        rainSnapshot = schedule.copyDeep();
        try {
            SwapReport report = RainPlanner.applySwap(
                    schedule, dayIndex, config, data, LocalDate.parse(config.startDate));
            lastReport = report;
            return ViewBuilder.build(data, config, schedule, report, "雨天演练完成，可一键撤销");
        } catch (IllegalStateException e) {
            rainSnapshot = null;
            throw new ApiException(409, e.getMessage(), List.of());
        }
    }

    public synchronized StateView weatherUndo() {
        if (rainSnapshot == null) throw new ApiException(400, "没有可撤销的雨天演练", List.of());
        schedule = rainSnapshot;
        rainSnapshot = null;
        lastReport = null;
        return ViewBuilder.build(data, config, schedule, null, "已撤销雨天替换，恢复演练前排期");
    }

    public synchronized StateView reset() {
        config = new Config();
        schedule = Scheduler.globalSchedule(data, config);
        rainSnapshot = null;
        lastReport = null;
        return ViewBuilder.build(data, config, schedule, null, "已重置为默认数据与均衡策略排期");
    }

    /** 三种取舍策略各跑一次，返回指标对比（供“取舍分析”面板）。 */
    public synchronized List<TradeoffRow> tradeoff() {
        record Preset(String key, String name, String desc, double wDay, double wActor,
                       double wTransition, int sceneIters) {}
        List<Preset> presets = List.of(
                new Preset("balanced", "均衡取舍（默认）",
                        "演员档期费、转场费、拍摄日成本按真实金额同权权衡，块排序 + 适度场次精修",
                        1.0, 1.0, 1.0, 40_000),
                new Preset("location", "场景集中优先",
                        "转场权重最高、演员权重降低：以场景地块连拍骨架为主，几乎不跨块混日，转场最少",
                        1.0, 0.4, 4.0, 12_000),
                new Preset("star", "明星档期优先",
                        "演员档期权重最高、转场权重降低：先把高片酬演员的弧光块排成紧窗口，再允许少量混日压缩档期",
                        1.0, 3.0, 0.35, 60_000));
        List<TradeoffRow> rows = new ArrayList<>();
        for (Preset p : presets) {
            Config c = config.copy();
            c.wDay = p.wDay();
            c.wActor = p.wActor();
            c.wTransition = p.wTransition();
            c.saIterations = p.sceneIters();
            Schedule sch = Scheduler.globalSchedule(data, c);
            Score sc = Scheduler.evaluate(sch.days, c, data);
            TradeoffRow row = new TradeoffRow();
            row.key = p.key;
            row.name = p.name;
            row.description = p.desc;
            row.days = sc.days;
            row.transitions = sc.transitions;
            row.locationBlocks = sc.locationBlocks;
            row.actorCost = Math.round(sc.actorCost);
            row.transitionCost = Math.round(sc.transitionCost);
            row.totalCost = Math.round(sc.actorCost + sc.transitionCost + sc.dayCost + sc.nightCost);
            row.rainGapHours = sc.rainGapHours;
            // 片酬最高的演员（a01 陆衍）的档期跨度
            var topStar = data.actors.stream().max((x, y) -> Double.compare(x.dailyRate, y.dailyRate)).orElseThrow();
            row.topStarName = topStar.name;
            row.topStarSpan = sc.spanDays[topStar.idx];
            rows.add(row);
        }
        return rows;
    }

    private List<String> describeDayViolations(DayPlan day, String label) {
        List<String> out = new ArrayList<>();
        double h = 0;
        for (String sid : day.sceneIds) {
            Scene sc = data.sceneById.get(sid);
            if (sc != null) h += sc.hours;
        }
        if (h > config.dayCapacityHours + 1e-6) {
            out.add(label + "总工时 " + Math.round(h * 10) / 10.0 + "h 超过上限 "
                    + config.dayCapacityHours + "h");
        }
        for (var a : data.actors) {
            if (!a.child) continue;
            double ch = 0;
            for (String sid : day.sceneIds) {
                Scene sc = data.sceneById.get(sid);
                if (sc != null && sc.actorIds.contains(a.id)) ch += sc.hours;
            }
            double lim = data.childLimit(a, config);
            if (ch > lim + 1e-6) {
                out.add("童星 " + a.name + " 当日工时 " + Math.round(ch * 10) / 10.0
                        + "h 超过上限 " + lim + "h");
            }
        }
        return out;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
