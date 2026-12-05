package com.crewcall.engine;

import com.crewcall.model.Actor;
import com.crewcall.model.ActorSpan;
import com.crewcall.model.CallKind;
import com.crewcall.model.DaySchedule;
import com.crewcall.model.ActorCall;
import com.crewcall.model.Metrics;
import com.crewcall.model.OptimizeConfig;
import com.crewcall.model.RainPlan;
import com.crewcall.model.RainStatus;
import com.crewcall.model.Schedule;
import com.crewcall.model.Scene;
import com.crewcall.model.SceneTiming;
import com.crewcall.model.ScoreBreakdown;
import com.crewcall.model.Severity;
import com.crewcall.model.Violation;
import com.crewcall.model.ViolationType;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 排期总装引擎：把“拍摄日桶序列”展开成带日历日期、呼叫时间、场次时间轴、
 * 演员呼叫、雨备配对、演员档期跨度、违规校验与成本指标的完整 {@link Schedule}。
 *
 * <p>本引擎是纯函数式的（同一输入同一输出），优化器与 HTTP 拖拽操作都复用它，
 * 保证“自动排期”和“手动拖拽”看到的是同一套约束与口径。
 */
public class LayoutEngine {

    private static final String[] WEEKDAYS = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
    private static final double EPS = 1e-6;
    private static final double HARD_PENALTY_PER_ERROR = 1_000_000_000.0;

    /** 中间计算态。 */
    private static final class DayCalc {
        int index;
        List<Scene> scenes = new ArrayList<>();
        LocalDate date;
        String weekday;
        boolean hasNight;
        boolean lateWrap;
        double totalHours;
        double extHours;
        double coverHours;
        String primaryLocId;
        int gapAfter;
        String crewCallTime;
        CallKind callKind;
        List<SceneTiming> timeline = new ArrayList<>();
        Map<String, Integer> startMin = new HashMap<>();
        List<ActorCall> actorCalls = new ArrayList<>();
        Map<String, Double> childHours = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
    }

    public Schedule layout(Catalog catalog, List<DayBin> bins, OptimizeConfig cfg) {
        Map<String, Scene> sceneById = catalog.scenesById();
        List<Violation> violations = new ArrayList<>();

        // ---------- 0. 完整性：所有场次恰好出现一次 ----------
        Map<String, Integer> occurrence = new LinkedHashMap<>();
        for (DayBin b : bins) {
            for (String sid : b.sceneIds()) {
                occurrence.merge(sid, 1, Integer::sum);
            }
        }
        List<String> missing = new ArrayList<>();
        for (Scene s : catalog.scenes()) {
            if (occurrence.getOrDefault(s.id(), 0) != 1) {
                missing.add(s.id());
            }
        }
        if (!missing.isEmpty() || occurrence.size() != catalog.scenes().size()) {
            violations.add(Violation.error(ViolationType.INCOMPLETE, null,
                    "场次分配不完整：" + missing.size() + " 场缺失或重复", missing));
        }

        // ---------- 1. 逐日推演：工时、时间轴、日历、夜戏周转间隔 ----------
        List<DayCalc> days = new ArrayList<>();
        LocalDate cursor = cfg.startDate();
        int gapTotal = 0;
        for (int i = 0; i < bins.size(); i++) {
            DayBin bin = bins.get(i);
            DayCalc dc = new DayCalc();
            dc.index = i;
            dc.date = cursor;
            dc.weekday = WEEKDAYS[dc.date.getDayOfWeek().getValue() - 1];

            for (String sid : bin.sceneIds()) {
                Scene s = sceneById.get(sid);
                if (s != null) {
                    dc.scenes.add(s);
                }
            }
            dc.hasNight = dc.scenes.stream().anyMatch(s -> s.timeOfDay() == com.crewcall.model.TimeOfDay.NIGHT);
            dc.lateWrap = dc.hasNight;
            dc.totalHours = dc.scenes.stream().mapToDouble(Scene::hours).sum();
            dc.extHours = dc.scenes.stream().filter(s -> s.inOut() == com.crewcall.model.InOut.EXTERIOR)
                    .mapToDouble(Scene::hours).sum();
            dc.coverHours = dc.scenes.stream().filter(Scene::rainCover).mapToDouble(Scene::hours).sum();

            // 主场景 = 当天场次所属场景的多数
            Map<String, Integer> locCount = new LinkedHashMap<>();
            for (Scene s : dc.scenes) {
                locCount.merge(s.locationId(), 1, Integer::sum);
            }
            dc.primaryLocId = locCount.entrySet().stream()
                    .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);

            // 夜戏后次日若为纯日戏早班 → 插入 1 个日历休整日（硬周转规则的落地方式）
            dc.gapAfter = 0;
            if (dc.hasNight && i + 1 < bins.size()) {
                boolean nextNight = false;
                for (String sid : bins.get(i + 1).sceneIds()) {
                    Scene s = sceneById.get(sid);
                    if (s != null && s.timeOfDay() == com.crewcall.model.TimeOfDay.NIGHT) {
                        nextNight = true;
                        break;
                    }
                }
                if (!nextNight) {
                    dc.gapAfter = 1;
                    gapTotal++;
                }
            }
            cursor = dc.date.plusDays(1 + dc.gapAfter);

            // 呼叫时间与场次时间轴
            dc.callKind = dc.hasNight ? CallKind.LATE : CallKind.EARLY;
            dc.crewCallTime = dc.hasNight ? "14:00" : "07:00";
            int clock = dc.hasNight ? 15 * 60 : 8 * 60; // 开拍时间：晚班 15:00 / 早班 08:00
            for (Scene s : dc.scenes) {
                int start = clock;
                int dur = (int) Math.round(s.hours() * 60);
                int end = start + dur;
                dc.timeline.add(new SceneTiming(s.id(), fmtMin(start, false), fmtMin(end, true)));
                dc.startMin.put(s.id(), start);
                clock = end + 15; // 场间 15 分钟换景/缓冲
            }

            // 演员呼叫时间（按其当天第一场戏倒推 45 分钟化妆，取 5 分钟整数）
            for (Actor a : catalog.actors()) {
                Integer firstStart = null;
                String firstSceneId = null;
                String firstScriptNo = null;
                double plannedH = 0;
                for (Scene s : dc.scenes) {
                    if (s.castIds().contains(a.id())) {
                        if (firstStart == null) {
                            firstStart = dc.startMin.get(s.id());
                            firstSceneId = s.id();
                            firstScriptNo = String.valueOf(s.scriptNo());
                        }
                        plannedH += s.hours();
                    }
                }
                if (firstStart != null) {
                    int callMin = (int) Math.round((firstStart - 45) / 5.0) * 5;
                    double roundedH = Math.round(plannedH * 10.0) / 10.0;
                    dc.actorCalls.add(new ActorCall(a.id(), a.name(), a.role(),
                            fmtMin(callMin, false), firstSceneId, firstScriptNo,
                            roundedH, a.childCapHours()));
                    if (a.isChild()) {
                        dc.childHours.put(a.id(), roundedH);
                    }
                }
            }
            dc.actorCalls.sort(Comparator.comparing(ActorCall::callTime).thenComparing(ActorCall::actorId));

            // 基础备注
            if (dc.gapAfter > 0) {
                dc.notes.add("夜戏预计凌晨收工，次日安排 1 天休整，不排早班");
            }
            if (dc.hasNight) {
                dc.notes.add("夜戏日：14:00 集合，灯光/发电车到场");
            }
            for (Map.Entry<String, Double> e : dc.childHours.entrySet()) {
                Actor ch = catalog.actor(e.getKey());
                dc.notes.add(String.format("童星 %s 当日拍摄 %.1fh，上限 %.0fh",
                        ch.name(), e.getValue(), ch.childCapHours()));
            }
            days.add(dc);
        }

        // ---------- 2. 雨天替补配对 ----------
        List<RainPlanner.Demand> demands = new ArrayList<>();
        for (DayCalc dc : days) {
            demands.add(new RainPlanner.Demand(dc.index, dc.extHours, dc.coverHours));
        }
        List<RainPlanner.Assignment> assignments = new RainPlanner().assign(
                demands,
                cfg.rainUncoveredHourCost(),
                cfg.rainDistanceCost());
        Map<Integer, RainPlanner.Assignment> assignmentByExt = new HashMap<>();
        for (RainPlanner.Assignment a : assignments) {
            assignmentByExt.put(a.extIndex(), a);
        }

        // ---------- 3. 组装 DaySchedule + 雨备备注/违规 ----------
        List<DaySchedule> dayViews = new ArrayList<>();
        List<RainPlan> rainPlans = new ArrayList<>();
        int rainCovered = 0, rainPartial = 0, rainUncoveredDays = 0;
        double rainUncoveredHours = 0;
        double rainDistanceSum = 0;
        double rainFarDays = 0;

        for (DayCalc dc : days) {
            LocationInfo loc = locationInfo(catalog, dc.primaryLocId);
            RainPlan plan = null;
            RainPlanner.Assignment asg = assignmentByExt.get(dc.index);
            if (asg != null) {
                if (asg.coverIndex() >= 0) {
                    DayCalc cover = days.get(asg.coverIndex());
                    LocationInfo cloc = locationInfo(catalog, cover.primaryLocId);
                    plan = new RainPlan(dc.index, asg.coverIndex(), cover.date.toString(),
                            cloc.id(), cloc.name(), asg.distance(),
                            round1(dc.extHours), round1(cover.coverHours),
                            asg.status(), asg.selfCover());
                    rainPlans.add(plan);
                    rainDistanceSum += asg.distance();
                    rainFarDays += Math.max(0, asg.distance() - cfg.rainWindowDays());
                    if (asg.status() == RainStatus.COVERED) {
                        rainCovered++;
                        if (asg.distance() > cfg.rainWindowDays()) {
                            violations.add(Violation.warn(ViolationType.RAIN_FAR, dc.index,
                                    String.format("雨备第 %d 拍摄日相距 %d 天，超过建议窗口 %d 天",
                                            asg.coverIndex() + 1, asg.distance(), cfg.rainWindowDays()),
                                    List.of()));
                        }
                        if (asg.selfCover()) {
                            dc.notes.add(String.format("当日含 %.1fh 内景戏，可直接作为雨天替补", dc.coverHours));
                        } else {
                            dc.notes.add(String.format("雨天预案：第 %d 拍摄日「%s」(%s) 有 %.1fh 内景可顶替当日 %.1fh 外景",
                                    asg.coverIndex() + 1, cloc.name(), cover.date, cover.coverHours, dc.extHours));
                        }
                    } else if (asg.status() == RainStatus.PARTIAL) {
                        rainPartial++;
                        double deficit = Math.max(0, dc.extHours - cover.coverHours);
                        rainUncoveredHours += deficit;
                        violations.add(Violation.warn(ViolationType.RAIN_UNCOVERED, dc.index,
                                String.format("雨备内景工时 %.1fh 不足外景 %.1fh，缺口 %.1fh",
                                        cover.coverHours, dc.extHours, deficit),
                                        dc.scenes.stream().map(Scene::id).toList()));
                    }
                } else {
                    rainUncoveredDays++;
                    rainUncoveredHours += dc.extHours;
                    violations.add(Violation.error(ViolationType.RAIN_UNCOVERED, dc.index,
                            String.format("外景日 %.1fh 没有可配对的未来雨备内景", dc.extHours),
                            dc.scenes.stream().map(Scene::id).toList()));
                    dc.notes.add("⚠ 无雨天替补内景，需调整排期");
                }
            }

            // 转场备注（与前一拍摄日主场景不同）
            if (dc.index > 0) {
                DayCalc prev = days.get(dc.index - 1);
                LocationInfo ploc = locationInfo(catalog, prev.primaryLocId);
                if (!loc.id().equals(ploc.id())) {
                    dc.notes.add(String.format("转场：%s → %s", ploc.name(), loc.name()));
                }
            }

            dayViews.add(new DaySchedule(
                    dc.index, dc.date, dc.weekday, dc.crewCallTime, dc.crewCallTime,
                    dc.callKind, dc.lateWrap, loc.id(), loc.name(), loc.zone(), loc.inOut(),
                    dc.scenes.stream().map(Scene::id).toList(),
                    List.copyOf(dc.timeline), List.copyOf(dc.actorCalls),
                    round1(dc.totalHours), new LinkedHashMap<>(dc.childHours),
                    dc.gapAfter, plan, List.copyOf(dc.notes)));
        }

        // ---------- 4. 硬约束校验 ----------
        for (DayCalc dc : days) {
            List<String> sids = dc.scenes.stream().map(Scene::id).toList();
            if (dc.totalHours > cfg.dayCapacityHours() + EPS) {
                violations.add(Violation.error(ViolationType.CAPACITY, dc.index,
                        String.format("当日工时 %.1fh 超过日容量 %.1fh（超出 %.1fh）",
                                dc.totalHours, cfg.dayCapacityHours(), dc.totalHours - cfg.dayCapacityHours()),
                        sids));
            }
            for (Map.Entry<String, Double> e : dc.childHours.entrySet()) {
                Actor ch = catalog.actor(e.getKey());
                if (ch.childCapHours() != null && e.getValue() > ch.childCapHours() + EPS) {
                    violations.add(Violation.error(ViolationType.CHILD_HOURS, dc.index,
                            String.format("童星 %s 当日拍摄 %.1fh，超过上限 %.0fh",
                                    ch.name(), e.getValue(), ch.childCapHours()),
                            sids));
                }
            }
            if (cfg.childNoNight()) {
                List<String> nightChild = dc.scenes.stream()
                        .filter(s -> s.timeOfDay() == com.crewcall.model.TimeOfDay.NIGHT)
                        .filter(s -> s.castIds().stream().map(catalog::actor).anyMatch(Actor::isChild))
                        .map(Scene::id).toList();
                if (!nightChild.isEmpty()) {
                    violations.add(Violation.error(ViolationType.CHILD_NIGHT, dc.index,
                            "童星被排入夜戏，违反未成年人拍摄时长/时段规定", nightChild));
                }
            }
            // 演员档期窗口
            Set<String> castHere = new LinkedHashSet<>();
            dc.scenes.forEach(s -> castHere.addAll(s.castIds()));
            for (String aid : castHere) {
                Actor a = catalog.actor(aid);
                if (a == null) {
                    continue;
                }
                if (a.availableFrom() != null && dc.date.isBefore(a.availableFrom())) {
                    violations.add(Violation.error(ViolationType.ACTOR_WINDOW, dc.index,
                            String.format("%s 档期窗口 %s 起，当日 %s 过早", a.name(), a.availableFrom(), dc.date),
                            sids));
                }
                if (a.availableTo() != null && dc.date.isAfter(a.availableTo())) {
                    violations.add(Violation.error(ViolationType.ACTOR_WINDOW, dc.index,
                            String.format("%s 档期窗口至 %s，当日 %s 已超期", a.name(), a.availableTo(), dc.date),
                            sids));
                }
            }
            // 场景与当日主场景不一致（手动跨场景拖拽）
            List<String> mismatch = dc.scenes.stream()
                    .filter(s -> !s.locationId().equals(dc.primaryLocId))
                    .map(Scene::id).toList();
            if (!mismatch.isEmpty()) {
                violations.add(Violation.warn(ViolationType.LOCATION_MISMATCH, dc.index,
                        String.format("有 %d 场戏所属场景与当日主场景「%s」不一致，需确认转场/布景",
                                mismatch.size(), locationInfo(catalog, dc.primaryLocId).name()),
                        mismatch));
            }
        }
        // 夜戏周转防御性校验（正常布局已插休整）
        for (int i = 0; i + 1 < days.size(); i++) {
            DayCalc a = days.get(i);
            DayCalc b = days.get(i + 1);
            if (a.hasNight && !b.hasNight
                    && ChronoUnit.DAYS.between(a.date, b.date) < 2) {
                violations.add(Violation.error(ViolationType.NIGHT_TURNAROUND, i + 1,
                        "夜戏次日为早班且周转不足 24 小时", List.of()));
            }
        }

        // ---------- 5. 演员档期跨度与计酬成本 ----------
        Map<String, int[]> spanIdx = new LinkedHashMap<>();   // [first,last]
        Map<String, LocalDate[]> spanDate = new LinkedHashMap<>();
        Map<String, Set<Integer>> workDays = new LinkedHashMap<>();
        for (DayCalc dc : days) {
            Set<String> castHere = new LinkedHashSet<>();
            dc.scenes.forEach(s -> castHere.addAll(s.castIds()));
            for (String aid : castHere) {
                int[] idx = spanIdx.computeIfAbsent(aid, k -> new int[]{dc.index, dc.index});
                idx[0] = Math.min(idx[0], dc.index);
                idx[1] = Math.max(idx[1], dc.index);
                LocalDate[] dt = spanDate.computeIfAbsent(aid, k -> new LocalDate[]{dc.date, dc.date});
                if (dc.date.isBefore(dt[0])) {
                    dt[0] = dc.date;
                }
                if (dc.date.isAfter(dt[1])) {
                    dt[1] = dc.date;
                }
                workDays.computeIfAbsent(aid, k -> new LinkedHashSet<>()).add(dc.index);
            }
        }
        List<ActorSpan> spans = new ArrayList<>();
        double actorCostTotal = 0;
        int paidDaysTotal = 0;
        for (Actor a : catalog.actors()) {
            int[] idx = spanIdx.get(a.id());
            if (idx == null) {
                continue;
            }
            LocalDate[] dt = spanDate.get(a.id());
            int paidDays = (int) ChronoUnit.DAYS.between(dt[0], dt[1]) + 1;
            double cost = a.dailyRate() * paidDays;
            actorCostTotal += cost;
            paidDaysTotal += paidDays;
            spans.add(new ActorSpan(a.id(), a.name(), a.role(), a.type(), a.dailyRate(),
                    a.childCapHours(), idx[0], idx[1], dt[0].toString(), dt[1].toString(),
                    paidDays, workDays.getOrDefault(a.id(), Set.of()).size(), cost));
        }
        spans.sort(Comparator.comparingDouble(ActorSpan::dailyRate).reversed());

        // ---------- 6. 指标与成本 ----------
        int transferCount = 0;
        for (int i = 1; i < days.size(); i++) {
            if (!days.get(i).primaryLocId.equals(days.get(i - 1).primaryLocId)) {
                transferCount++;
            }
        }
        int nightDays = (int) days.stream().filter(d -> d.hasNight).count();
        int extDays = (int) days.stream().filter(d -> d.extHours > EPS).count();
        int calendarDays = (int) ChronoUnit.DAYS.between(cfg.startDate(), days.get(days.size() - 1).date) + 1;
        double maxDayHours = days.stream().mapToDouble(d -> d.totalHours).max().orElse(0);
        int errorCount = (int) violations.stream().filter(v -> v.severity() == Severity.ERROR).count();
        int warnCount = (int) violations.stream().filter(v -> v.severity() == Severity.WARN).count();
        double rainAvgDistance = rainPlans.isEmpty() ? 0 : rainDistanceSum / rainPlans.size();

        double transferCost = transferCount * cfg.transferCostPerSwitch();
        double baseCost = calendarDays * cfg.baseDayCost();
        double rainCost = rainUncoveredHours * cfg.rainUncoveredHourCost()
                + rainDistanceSum * cfg.rainDistanceCost()
                + rainFarDays * cfg.rainFarDayCost();
        double hardPenalty = errorCount * HARD_PENALTY_PER_ERROR;
        double total = cfg.weightTransfer() * transferCost
                + cfg.weightActor() * actorCostTotal
                + cfg.weightBase() * baseCost
                + cfg.weightRain() * rainCost
                + hardPenalty;
        ScoreBreakdown score = new ScoreBreakdown(total, transferCost, actorCostTotal, baseCost,
                rainCost, hardPenalty, cfg.weightTransfer(), cfg.weightActor(),
                cfg.weightBase(), cfg.weightRain());

        Metrics metrics = new Metrics(
                catalog.scenes().size(), days.size(), calendarDays, transferCount,
                nightDays, gapTotal, extDays, rainCovered, rainPartial, rainUncoveredDays,
                round1(rainUncoveredHours), Math.round(rainAvgDistance * 10.0) / 10.0,
                paidDaysTotal, Math.round(actorCostTotal), errorCount, warnCount,
                round1(maxDayHours));

        return new Schedule(catalog.title(), cfg.startDate(), 0, null, score, metrics,
                List.copyOf(violations), List.copyOf(dayViews), List.copyOf(rainPlans),
                List.copyOf(spans), cfg, null);
    }

    private record LocationInfo(String id, String name, String zone, com.crewcall.model.InOut inOut) {
    }

    private LocationInfo locationInfo(Catalog catalog, String locId) {
        com.crewcall.model.Location l = catalog.location(locId);
        if (l == null) {
            return new LocationInfo(locId, "未知场景", "", com.crewcall.model.InOut.INTERIOR);
        }
        return new LocationInfo(l.id(), l.name(), l.zone(), l.inOut());
    }

    private static String fmtMin(int minutes, boolean endMark) {
        int m = minutes % 1440;
        if (m < 0) {
            m += 1440;
        }
        String s = String.format("%02d:%02d", m / 60, m % 60);
        if (endMark && minutes >= 1440) {
            s += "(+1)";
        }
        return s;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
