package com.chaopai.callsheet.engine;

import com.chaopai.callsheet.domain.Actor;
import com.chaopai.callsheet.domain.CallDay;
import com.chaopai.callsheet.domain.CallScene;
import com.chaopai.callsheet.domain.ActorCall;
import com.chaopai.callsheet.domain.Config;
import com.chaopai.callsheet.domain.DayPlan;
import com.chaopai.callsheet.domain.DayView;
import com.chaopai.callsheet.domain.Issue;
import com.chaopai.callsheet.domain.Metrics;
import com.chaopai.callsheet.domain.ActorCost;
import com.chaopai.callsheet.domain.RainPlan;
import com.chaopai.callsheet.domain.Scene;
import com.chaopai.callsheet.domain.Schedule;
import com.chaopai.callsheet.domain.StateView;
import com.chaopai.callsheet.domain.SwapReport;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 把引擎内部方案装配成前端 StateView：日视图、通告单（call time 推算）、雨天预案、成本指标、约束体检。 */
public final class ViewBuilder {

    private ViewBuilder() {}

    public static StateView build(EngineData data, Config cfg, Schedule sch,
                                  SwapReport report, String message) {
        StateView v = new StateView();
        v.title = cfg.projectTitle;
        v.startDate = cfg.startDate;
        v.config = cfg;
        v.actors = data.actors;
        v.locations = data.locations;
        v.scenes = data.scenes;
        v.locked = sch.locked;
        v.lastReport = report;
        v.message = message;

        LocalDate start = LocalDate.parse(cfg.startDate);
        Score sc = Scheduler.evaluate(sch.days, cfg, data);
        List<RainPlan> plans = RainPlanner.buildPlans(sch.days, cfg, data, start);
        v.rainPlans = plans;
        Map<Integer, RainPlan> rainByDay = new HashMap<>();
        for (RainPlan p : plans) rainByDay.put(p.dayIndex, p);

        List<CallDay> calls = buildCallSheets(sch.days, cfg, data, start, rainByDay);

        double totalHours = 0;
        for (Scene s : data.scenes) totalHours += s.hours;

        for (int i = 0; i < sch.days.size(); i++) {
            DayPlan dp = sch.days.get(i);
            LocalDate date = DateUtil.dateOf(start, i, cfg.restEveryShootDays);
            DayView dv = new DayView();
            dv.index = i;
            dv.date = DateUtil.iso(date);
            dv.weekday = DateUtil.weekday(date);
            dv.sceneIds = new ArrayList<>(dp.sceneIds);
            double th = 0, eh = 0, ch = 0;
            boolean night = false;
            for (String sid : dp.sceneIds) {
                Scene s = data.sceneById.get(sid);
                if (s == null) continue;
                th += s.hours;
                if (s.exterior) eh += s.hours; else dv.intHours += s.hours;
                if (s.night) night = true;
                for (String aid : s.actorIds) {
                    Actor a = data.actorById.get(aid);
                    if (a != null && a.child) ch += s.hours;
                }
            }
            dv.totalHours = round1(th);
            dv.extHours = round1(eh);
            dv.childHours = round1(ch);
            dv.night = night;
            dv.rainSwapped = dp.rainSwapped;
            dv.weatherNote = dp.weatherNote;
            dv.call = calls.get(i);
            v.days.add(dv);
        }

        v.metrics = buildMetrics(sc, data, cfg, plans, calls, totalHours);
        return v;
    }

    private static Metrics buildMetrics(Score sc, EngineData data, Config cfg,
                                        List<RainPlan> plans, List<CallDay> calls,
                                        double totalHours) {
        Metrics m = new Metrics();
        m.score = round2(sc.value);
        m.days = sc.days;
        m.sceneCount = data.scenes.size();
        m.totalHours = round1(totalHours);
        m.avgDayHours = sc.days > 0 ? round1(totalHours / sc.days) : 0;
        m.transitions = sc.transitions;
        m.locationBlocks = sc.locationBlocks;
        m.nightDays = sc.nightDays;
        m.actorCost = round2(sc.actorCost);
        m.transitionCost = round2(sc.transitionCost);
        m.dayCost = round2(sc.dayCost);
        m.nightCost = round2(sc.nightCost);
        m.rainGapHours = round1(sc.rainGapHours);
        m.rainPenalty = round2(sc.rainPenalty);
        m.totalCost = round2(sc.actorCost + sc.transitionCost + sc.dayCost + sc.nightCost);
        m.rainExtDays = plans.size();
        m.rainCoveredDays = (int) plans.stream().filter(p -> p.feasible).count();

        for (Actor a : data.actors) {
            int ai = a.idx;
            if (sc.firstDay[ai] < 0) continue;
            ActorCost ac = new ActorCost();
            ac.actorId = a.id;
            ac.name = a.name;
            ac.role = a.role;
            ac.dailyRate = a.dailyRate;
            ac.firstDay = sc.firstDay[ai] + 1;
            ac.lastDay = sc.lastDay[ai] + 1;
            ac.spanDays = sc.spanDays[ai];
            ac.shootDays = sc.shootDays[ai];
            ac.cost = round2(sc.actorCosts[ai]);
            ac.child = a.child;
            m.actorCosts.add(ac);
        }
        m.actorCosts.sort(Comparator.comparingDouble((ActorCost c) -> c.cost).reversed());

        // 约束体检
        if (sc.overloadHours > 1e-6) {
            m.issues.add(new Issue("ERROR", "CAPACITY",
                    "存在拍摄日总工时超过上限 " + cfg.dayCapacityHours + "h，超载合计 "
                            + round1(sc.overloadHours) + "h"));
        }
        if (sc.childOverloadHours > 1e-6) {
            m.issues.add(new Issue("ERROR", "CHILD_HOURS",
                    "童星单日拍摄时长超过上限，超时合计 " + round1(sc.childOverloadHours) + "h"));
        }
        long rainGapDays = plans.stream().filter(p -> !p.feasible).count();
        if (rainGapDays > 0 || sc.rainGapHours > 1e-6) {
            m.issues.add(new Issue("WARN", "RAIN_BACKUP",
                    rainGapDays + " 个外景日的雨天替补内景不足，缺口 " + round1(sc.rainGapHours)
                            + "h（可在看板用雨天演练或调整策略）"));
        } else if (!plans.isEmpty()) {
            m.issues.add(new Issue("OK", "RAIN_BACKUP",
                    "全部 " + plans.size() + " 个外景日都在 " + cfg.rainWindowDays
                            + " 日窗口内配好了内景雨天替补"));
        }
        long lateDays = calls.stream().filter(c -> c.lateCall).count();
        if (lateDays > 0) {
            m.issues.add(new Issue("INFO", "NIGHT_REST",
                    lateDays + " 个拍摄日因前一夜戏顺延 call time，已保证 ≥"
                            + (int) cfg.minRestHours + " 小时休整、不排早班"));
        }
        if (sc.hardFeasible()) {
            m.issues.add(new Issue("OK", "HARD_CONSTRAINTS",
                    "日工时上限与童星时长上限全部满足"));
        }
        return m;
    }

    // ================================================================ 通告单时间

    private static final class Timed {
        CallScene cs;
        int start;
        int end;
        Timed(CallScene cs, int start, int end) { this.cs = cs; this.start = start; this.end = end; }
    }

    private static List<CallDay> buildCallSheets(List<DayPlan> days, Config cfg, EngineData data,
                                                  LocalDate start, Map<Integer, RainPlan> rainByDay) {
        List<CallDay> result = new ArrayList<>();
        int prevWrap = -1;
        for (int i = 0; i < days.size(); i++) {
            DayPlan dp = days.get(i);
            LocalDate date = DateUtil.dateOf(start, i, cfg.restEveryShootDays);

            List<Scene> ordered = new ArrayList<>();
            for (String sid : dp.sceneIds) {
                Scene s = data.sceneById.get(sid);
                if (s != null) ordered.add(s);
            }
            boolean hasDay = ordered.stream().anyMatch(s -> !s.night);
            boolean hasNight = ordered.stream().anyMatch(s -> s.night);

            int nominalCall = hasDay ? 7 * 60 : 16 * 60;
            int crewCall = nominalCall;
            boolean late = false;
            String lateReason = null;
            if (i > 0 && prevWrap >= 0) {
                int need = prevWrap + (int) Math.round(cfg.minRestHours * 60.0);
                if (1440 + nominalCall < need) {
                    int adjusted = DateUtil.roundUp15(need - 1440);
                    crewCall = adjusted;
                    late = true;
                    lateReason = "前一日夜戏约 " + DateUtil.clock(prevWrap) + " 收工；按 "
                            + (int) cfg.minRestHours + " 小时休整，今日 call 顺延至 "
                            + DateUtil.clock(crewCall) + "，不排早班";
                }
            }

            // 场次时间轴：日戏从 call+60min（妆发/布光）起连续排；夜戏锚定 19:00，
            // 若日戏拖到更晚则顺延并留 60min 转场/晚饭。
            List<Timed> timed = new ArrayList<>();
            int dayCursor = Math.max(8 * 60, crewCall + 60);
            for (Scene s : ordered) {
                if (s.night) continue;
                int st = dayCursor;
                int en = st + (int) Math.round(s.hours * 60);
                timed.add(new Timed(toCallScene(s, data, st, en), st, en));
                dayCursor = en;
            }
            int nightStart = Math.max(19 * 60, dayCursor + 60);
            int nightCursor = nightStart;
            for (Scene s : ordered) {
                if (!s.night) continue;
                int st = nightCursor;
                int en = st + (int) Math.round(s.hours * 60);
                timed.add(new Timed(toCallScene(s, data, st, en), st, en));
                nightCursor = en;
            }
            timed.sort(Comparator.comparingInt(t -> t.start));
            int wrap = 0;
            for (Timed t : timed) wrap = Math.max(wrap, t.end);

            CallDay cd = new CallDay();
            cd.dayIndex = i;
            cd.date = DateUtil.iso(date);
            cd.weekday = DateUtil.weekday(date);
            cd.crewCall = DateUtil.clock(crewCall);
            cd.crewWrap = timed.isEmpty() ? "—" : DateUtil.clock(wrap);
            cd.lateCall = late;
            cd.lateReason = lateReason;
            for (Timed t : timed) cd.scenes.add(t.cs);

            // 演员 call time：当天最早场次开始前留妆发时间，且不早于剧组 call
            Map<String, int[]> earliest = new HashMap<>(); // actorId -> [start, sceneNo]
            for (Timed t : timed) {
                Scene s = data.sceneById.get(t.cs.sceneId);
                for (String aid : s.actorIds) {
                    int[] cur = earliest.get(aid);
                    if (cur == null || t.start < cur[0]) earliest.put(aid, new int[]{t.start, s.no});
                }
            }
            List<ActorCall> acs = new ArrayList<>();
            for (Map.Entry<String, int[]> e : earliest.entrySet()) {
                Actor a = data.actorById.get(e.getKey());
                if (a == null) continue;
                int callMin = Math.max(crewCall, e.getValue()[0] - a.makeupMinutes);
                ActorCall ac = new ActorCall();
                ac.actorId = a.id;
                ac.name = a.name;
                ac.role = a.role;
                ac.call = DateUtil.clock(callMin);
                ac.sceneNo = e.getValue()[1];
                acs.add(ac);
            }
            acs.sort(Comparator.comparing(a -> a.call));
            cd.actorCalls = acs;

            // 通告备注
            List<String> notes = new ArrayList<>();
            if (late) notes.add(lateReason);
            if (hasNight) notes.add("今日含夜戏，按夜间通告安排灯光、夜补与夜宵");
            double th = ordered.stream().mapToDouble(s -> s.hours).sum();
            if (th >= cfg.dayCapacityHours - 0.5) {
                notes.add("当日拍摄工时约 " + round1(th) + "h，接近 " + cfg.dayCapacityHours
                        + "h 上限，注意现场调度");
            }
            for (Actor a : data.actors) {
                if (!a.child) continue;
                double ch = 0;
                boolean appears = false;
                for (Scene s : ordered) {
                    if (s.actorIds.contains(a.id)) { ch += s.hours; appears = true; }
                }
                if (appears) {
                    double lim = data.childLimit(a, cfg);
                    notes.add("童星 " + a.name + " 当日拍摄约 " + round1(ch)
                            + "h（上限 " + lim + "h），需安排休息与课业");
                }
            }
            RainPlan rp = rainByDay.get(i);
            if (rp != null) {
                if (rp.feasible) {
                    notes.add("雨天预案：若外景受雨，启用内景替补第 " + rp.backupNos
                            + " 场（" + rp.backupNos.size() + " 场 / " + rp.backupHours
                            + "h）对调");
                } else {
                    notes.add("⚠ 雨天替补不足，缺口约 " + rp.gapHours + "h，请尽快调整");
                }
            }
            if (dp.rainSwapped && dp.weatherNote != null) notes.add(dp.weatherNote);
            cd.notes = notes;

            result.add(cd);
            prevWrap = wrap;
        }
        return result;
    }

    private static CallScene toCallScene(Scene s, EngineData data, int startMin, int endMin) {
        CallScene c = new CallScene();
        c.sceneId = s.id;
        c.no = s.no;
        c.title = s.title;
        LocationLike(s, data, c);
        c.inOut = s.inOutLabel();
        c.dayNight = s.lightLabel();
        c.start = DateUtil.clock(startMin);
        c.end = DateUtil.clock(endMin);
        c.hours = round1(s.hours);
        for (String aid : s.actorIds) {
            Actor a = data.actorById.get(aid);
            if (a != null) c.actorNames.add(a.name);
        }
        return c;
    }

    private static void LocationLike(Scene s, EngineData data, CallScene c) {
        var loc = data.locById.get(s.locationId);
        c.locationName = loc == null ? s.locationId : loc.name;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
