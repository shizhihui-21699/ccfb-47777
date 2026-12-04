package com.chaopai.callsheet.engine;

import com.chaopai.callsheet.domain.Config;
import com.chaopai.callsheet.domain.DayPlan;
import com.chaopai.callsheet.domain.RainPlan;
import com.chaopai.callsheet.domain.Scene;
import com.chaopai.callsheet.domain.Schedule;
import com.chaopai.callsheet.domain.SwapReport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 雨天替补规划：
 * 每个含外景的拍摄日，在其后 rainWindowDays 个拍摄日内寻找内景戏作为“可提前上”的替补池；
 * 用工时子集和 DP 选出总工时刚好覆盖外景、且不超过雨天当日可容纳余量的一组内景。
 * weatherSwap 执行真实交换：替补内景提到雨天当日，外景按工时回填到替补腾出的档期。
 */
public final class RainPlanner {

    private RainPlanner() {}

    /** 一个候选替补场次及其所在日。 */
    public static final class Candidate {
        public final Scene scene;
        public final int dayIndex;
        Candidate(Scene scene, int dayIndex) { this.scene = scene; this.dayIndex = dayIndex; }
    }

    public static final class Selection {
        public List<Candidate> chosen = new ArrayList<>();
        public double hours;
        public double extHours;
        public double slack;
        public boolean feasible;
    }

    public static List<RainPlan> buildPlans(List<DayPlan> days, Config cfg, EngineData data,
                                             java.time.LocalDate startDate) {
        List<RainPlan> plans = new ArrayList<>();
        for (int di = 0; di < days.size(); di++) {
            DayPlan day = days.get(di);
            List<Scene> ext = new ArrayList<>();
            double extHours = 0;
            double intHoursToday = 0;
            for (String sid : day.sceneIds) {
                Scene sc = data.sceneById.get(sid);
                if (sc == null) continue;
                if (sc.exterior) { ext.add(sc); extHours += sc.hours; }
                else intHoursToday += sc.hours;
            }
            if (ext.isEmpty()) continue;

            List<Candidate> candidates = new ArrayList<>();
            int hi = Math.min(days.size() - 1, di + cfg.rainWindowDays);
            for (int dd = di + 1; dd <= hi; dd++) {
                for (String sid : days.get(dd).sceneIds) {
                    Scene sc = data.sceneById.get(sid);
                    if (sc != null && !sc.exterior) candidates.add(new Candidate(sc, dd));
                }
            }
            double slack = cfg.dayCapacityHours - intHoursToday;
            Selection sel = select(candidates, extHours, slack);

            RainPlan p = new RainPlan();
            p.dayIndex = di;
            p.date = DateUtil.dateOf(startDate, di, cfg.restEveryShootDays).toString();
            p.extHours = round1(extHours);
            p.backupHours = round1(sel.hours);
            p.feasible = sel.feasible;
            p.gapHours = round1(Math.max(0, extHours - sel.hours));
            for (Scene sc : ext) {
                p.extSceneIds.add(sc.id);
                p.extNos.add(sc.no);
            }
            Set<Integer> backupDays = new LinkedHashSet<>();
            for (Candidate c : sel.chosen) {
                p.backupSceneIds.add(c.scene.id);
                p.backupNos.add(c.scene.no);
                backupDays.add(c.dayIndex);
            }
            p.backupDayIndexes.addAll(backupDays);
            plans.add(p);
        }
        return plans;
    }

    /**
     * 子集和 DP（工时按 0.5h 离散为整数单位）：
     * 在 [extUnits, slackUnits] 内找最小可达和，即“刚好够替换、又不撑爆雨天当日容量”的替补组。
     */
    public static Selection select(List<Candidate> candidates, double extHours, double slack) {
        Selection sel = new Selection();
        sel.extHours = extHours;
        sel.slack = slack;
        int target = (int) Math.round(extHours * 2);
        int cap = (int) Math.floor(slack * 2 + 1e-6);
        if (target <= 0) { sel.feasible = true; return sel; }

        boolean[] reach = new boolean[cap + 1];
        String[] parentScene = new String[cap + 1];
        int[] parentPrev = new int[cap + 1];
        reach[0] = true;
        // 记录每个和由哪个候选达成（候选可能同场？不会，每场只在一个日）
        for (Candidate c : candidates) {
            int w = (int) Math.round(c.scene.hours * 2);
            if (w <= 0 || w > cap) continue;
            for (int sum = cap; sum >= w; sum--) {
                if (!reach[sum] && reach[sum - w]) {
                    reach[sum] = true;
                    parentScene[sum] = c.scene.id;
                    parentPrev[sum] = sum - w;
                }
            }
        }
        int bestSum = -1;
        for (int sum = target; sum <= cap; sum++) {
            if (reach[sum]) { bestSum = sum; break; }
        }
        if (bestSum < 0) {
            // 容量余量内凑不齐目标：取最大可达和作为“部分替补”
            for (int sum = cap; sum >= 0; sum--) {
                if (reach[sum]) { bestSum = sum; break; }
            }
        }
        if (bestSum < 0 || bestSum == 0) {
            sel.feasible = false;
            return sel;
        }
        // 回溯
        Map<String, Candidate> byId = new HashMap<>();
        for (Candidate c : candidates) byId.put(c.scene.id, c);
        int cur = bestSum;
        double hours = 0;
        while (cur > 0) {
            String sid = parentScene[cur];
            if (sid == null) break;
            Candidate c = byId.get(sid);
            if (c == null) break;
            sel.chosen.add(c);
            hours += c.scene.hours;
            cur = parentPrev[cur];
        }
        sel.hours = round1(hours);
        sel.feasible = hours + 1e-6 >= extHours;
        return sel;
    }

    /** 执行雨天替换，返回报告；直接修改 schedule。 */
    public static SwapReport applySwap(Schedule schedule, int di, Config cfg, EngineData data,
                                        java.time.LocalDate startDate) {
        List<DayPlan> days = schedule.days;
        if (di < 0 || di >= days.size()) throw new IllegalArgumentException("非法拍摄日");
        DayPlan rainy = days.get(di);

        List<Scene> ext = new ArrayList<>();
        double extHours = 0;
        double intHoursToday = 0;
        for (String sid : new ArrayList<>(rainy.sceneIds)) {
            Scene sc = data.sceneById.get(sid);
            if (sc == null) continue;
            if (sc.exterior) { ext.add(sc); extHours += sc.hours; }
            else intHoursToday += sc.hours;
        }
        if (ext.isEmpty()) throw new IllegalStateException("该日没有外景戏，无需雨天替补");

        List<Candidate> candidates = new ArrayList<>();
        int hi = Math.min(days.size() - 1, di + cfg.rainWindowDays);
        for (int dd = di + 1; dd <= hi; dd++) {
            for (String sid : days.get(dd).sceneIds) {
                Scene sc = data.sceneById.get(sid);
                if (sc != null && !sc.exterior) candidates.add(new Candidate(sc, dd));
            }
        }
        double slack = cfg.dayCapacityHours - intHoursToday;
        Selection sel = select(candidates, extHours, slack);
        if (!sel.feasible || sel.chosen.isEmpty()) {
            throw new IllegalStateException("窗口内没有足够的内景替补工时（缺口约 "
                    + round1(Math.max(0, extHours - sel.hours)) + " 小时），请先调整排期");
        }

        SwapReport report = new SwapReport();
        report.dayIndex = di;
        report.date = DateUtil.dateOf(startDate, di, cfg.restEveryShootDays).toString();

        // 1) 从替补原日移除替补内景
        Map<Integer, List<Candidate>> bySourceDay = new HashMap<>();
        for (Candidate c : sel.chosen) {
            bySourceDay.computeIfAbsent(c.dayIndex, k -> new ArrayList<>()).add(c);
            days.get(c.dayIndex).sceneIds.remove(c.scene.id);
            report.movedBackup.add(c.scene.id);
        }

        // 2) 雨天当日：移出外景，放入替补内景（保留当日原有内景顺序）
        rainy.sceneIds.removeAll(extIds(ext));
        for (Candidate c : sel.chosen) rainy.sceneIds.add(c.scene.id);
        rainy.rainSwapped = true;
        rainy.weatherNote = "模拟降雨：外景已与窗口内景替补对调";
        for (Scene sc : ext) report.movedExt.add(sc.id);

        // 3) 外景回填到替补腾出的档期（按工时最佳适配，兼顾童星上限）
        List<Scene> extToPlace = new ArrayList<>(ext);
        extToPlace.sort((a, b) -> Double.compare(b.hours, a.hours));
        List<Integer> targetDays = new ArrayList<>(bySourceDay.keySet());
        for (Scene sc : extToPlace) {
            int placed = placeIntoDay(days, sc, targetDays, cfg, data);
            if (placed < 0) {
                // 窗口内腾位放不下：新开一个补拍日（追加到末尾）
                DayPlan nd = new DayPlan();
                nd.sceneIds.add(sc.id);
                if (Scheduler.dayValid(nd, cfg, data)) {
                    days.add(nd);
                } else {
                    // 极端情况下（单场超童星上限等）仍放入，交给校验/指标暴露
                    days.add(nd);
                }
                targetDays.add(days.size() - 1);
            }
        }

        Scheduler.compactEmptyDays(days);

        report.summary = String.format(
                "第%d天（%s）降雨：%d 场外景（%.1fh）与 %d 场内景替补（%.1fh）对调；外景已回填替补档期%s。",
                di + 1, report.date, ext.size(), extHours, sel.chosen.size(), sel.hours,
                days.size() > di + 1 ? "" : "");
        return report;
    }

    /** 把一场戏放入候选日中“剩余容量最合适”的一天；失败返回 -1。 */
    private static int placeIntoDay(List<DayPlan> days, Scene sc, List<Integer> targetDays,
                                     Config cfg, EngineData data) {
        int bestDay = -1;
        double bestRemain = Double.MAX_VALUE;
        for (int di : targetDays) {
            if (di >= days.size()) continue;
            DayPlan d = days.get(di);
            d.sceneIds.add(sc.id);
            boolean ok = Scheduler.dayValid(d, cfg, data);
            d.sceneIds.remove(d.sceneIds.size() - 1);
            if (!ok) continue;
            double used = 0;
            for (String sid : d.sceneIds) {
                Scene x = data.sceneById.get(sid);
                if (x != null) used += x.hours;
            }
            double remain = cfg.dayCapacityHours - used;
            if (remain >= sc.hours - 1e-6 && remain < bestRemain) {
                bestRemain = remain;
                bestDay = di;
            }
        }
        if (bestDay >= 0) days.get(bestDay).sceneIds.add(sc.id);
        return bestDay;
    }

    private static List<String> extIds(List<Scene> ext) {
        List<String> ids = new ArrayList<>();
        for (Scene s : ext) ids.add(s.id);
        return ids;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
