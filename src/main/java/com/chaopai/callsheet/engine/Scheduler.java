package com.chaopai.callsheet.engine;

import com.chaopai.callsheet.domain.Actor;
import com.chaopai.callsheet.domain.Config;
import com.chaopai.callsheet.domain.DayPlan;
import com.chaopai.callsheet.domain.Schedule;
import com.chaopai.callsheet.domain.Scene;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * 拍摄顺序自动排期引擎（两级优化）。
 *
 * 建模：把几百场戏分配到有序拍摄日（日总工时上限 + 童星单日上限为硬约束）。
 * 目标统一到货币量纲 + 权重：
 *   1. 演员按天计酬：费用 = 日酬 × (末拍日-首拍日+1)，高片酬演员自然被压成紧档期；
 *   2. 同场景连拍：相邻场次场景不同即一次转场，按转场成本计；
 *   3. 拍摄日基础运行成本、夜戏日附加；
 *   4. 外景日向后窗口内必须有足够“可配对”的内景工时作雨天替补（子集和口径，重罚）；
 *   5. 容量/童星工时为硬约束，搜索算子只接受可行解。
 *
 * 两级结构：
 *   第一级【块排序】：每个场景地的戏按日/夜分流并装箱成若干拍摄日（块），
 *     块内天然同场景连拍；对 20 个左右的块做 NEH 插入 + 排列模拟退火 + 爬山，
 *     决定“先拍哪个场景地”，让高片酬演员的弧光块相邻、档期最短，且转场数
 *     理论最小（每地只去一次）。
 *   第二级【场次精修】：从块骨架出发，用场次移动/交换/整日交换/区间搬移的
 *     模拟退火 + 爬山，在权重权衡下允许少量跨场景混日（用额外转场换更紧档期）。
 * 确定性种子，结果可复现。
 */
public final class Scheduler {

    private static final double EPS = 1e-6;

    private Scheduler() {}

    // ================================================================ 评估

    public static Score evaluate(List<DayPlan> days, Config cfg, EngineData data) {
        Score s = new Score();
        int A = data.actors.size();
        s.firstDay = new int[A];
        s.lastDay = new int[A];
        s.spanDays = new int[A];
        s.shootDays = new int[A];
        s.actorCosts = new double[A];
        Arrays.fill(s.firstDay, -1);
        int[] lastSeenDay = new int[A];
        Arrays.fill(lastSeenDay, -1);

        int D = days.size();
        s.days = D;
        double[] dayHours = new double[D];
        double[] extHoursDay = new double[D];
        double[] intHoursDay = new double[D];
        double[][] childHours = new double[D][A];

        int transitions = 0;
        int blocks = 0;
        String prevLoc = null;
        int nightDays = 0;

        for (int di = 0; di < D; di++) {
            DayPlan day = days.get(di);
            double h = 0;
            boolean night = false;
            for (String sid : day.sceneIds) {
                Scene sc = data.sceneById.get(sid);
                if (sc == null) continue;
                h += sc.hours;
                if (sc.exterior) extHoursDay[di] += sc.hours;
                else intHoursDay[di] += sc.hours;
                if (sc.night) night = true;

                String locId = sc.locationId;
                if (prevLoc == null) {
                    blocks++;
                } else if (!locId.equals(prevLoc)) {
                    transitions++;
                    blocks++;
                }
                prevLoc = locId;

                for (String aid : sc.actorIds) {
                    Actor ac = data.actorById.get(aid);
                    if (ac == null) continue;
                    int ai = ac.idx;
                    if (s.firstDay[ai] < 0) s.firstDay[ai] = di;
                    s.lastDay[ai] = di;
                    if (lastSeenDay[ai] != di) {
                        s.shootDays[ai]++;
                        lastSeenDay[ai] = di;
                    }
                    if (ac.child) childHours[di][ai] += sc.hours;
                }
            }
            dayHours[di] = h;
            if (night && !day.sceneIds.isEmpty()) nightDays++;
        }

        double overload = 0;
        for (double h : dayHours) {
            if (h > cfg.dayCapacityHours + EPS) overload += h - cfg.dayCapacityHours;
        }
        double childOverload = 0;
        for (Actor a : data.actors) {
            if (!a.child) continue;
            double lim = data.childLimit(a, cfg);
            for (int di = 0; di < D; di++) {
                if (childHours[di][a.idx] > lim + EPS) {
                    childOverload += childHours[di][a.idx] - lim;
                }
            }
        }

        // 雨天替补覆盖：子集和 DP 口径（与 RainPlanner 真实配对一致）
        double rainGap = 0;
        for (int di = 0; di < D; di++) {
            double ext = extHoursDay[di];
            if (ext <= 0) continue;
            double slack = cfg.dayCapacityHours - intHoursDay[di];
            int capU = Math.max(0, (int) Math.floor(slack * 2 + 1e-6));
            boolean[] reach = new boolean[capU + 1];
            reach[0] = true;
            int hi = Math.min(D - 1, di + cfg.rainWindowDays);
            for (int dd = di + 1; dd <= hi; dd++) {
                for (String sid : days.get(dd).sceneIds) {
                    Scene sc = data.sceneById.get(sid);
                    if (sc == null || sc.exterior) continue;
                    int w = (int) Math.round(sc.hours * 2);
                    if (w <= 0 || w > capU) continue;
                    for (int sum = capU; sum >= w; sum--) {
                        if (reach[sum - w]) reach[sum] = true;
                    }
                }
            }
            int coveredU = 0;
            for (int sum = capU; sum >= 0; sum--) {
                if (reach[sum]) { coveredU = sum; break; }
            }
            rainGap += Math.max(0, ext - coveredU / 2.0);
        }

        double actorCost = 0;
        for (Actor a : data.actors) {
            int ai = a.idx;
            if (s.firstDay[ai] >= 0) {
                int span = s.lastDay[ai] - s.firstDay[ai] + 1;
                s.spanDays[ai] = span;
                double cost = a.dailyRate * span;
                s.actorCosts[ai] = cost;
                actorCost += cost;
            }
        }

        s.transitions = transitions;
        s.locationBlocks = blocks;
        s.nightDays = nightDays;
        s.actorCost = actorCost;
        s.transitionCost = cfg.transitionCost * transitions;
        s.dayCost = cfg.dayOverheadCost * D;
        s.nightCost = cfg.nightDayCost * nightDays;
        s.rainGapHours = rainGap;
        s.rainPenalty = rainGap * cfg.rainGapPenaltyPerHour;
        s.overloadHours = overload;
        s.childOverloadHours = childOverload;
        s.hardPenalty = (overload + childOverload) * cfg.hardViolationPenaltyPerHour;

        s.value = cfg.wActor * s.actorCost
                + cfg.wTransition * s.transitionCost
                + cfg.wDay * s.dayCost
                + cfg.wNight * s.nightCost
                + s.rainPenalty + s.hardPenalty;
        return s;
    }

    /** 校验一个拍摄日是否满足全部硬约束。 */
    public static boolean dayValid(DayPlan day, Config cfg, EngineData data) {
        double h = 0;
        double[] child = new double[data.actors.size()];
        for (String sid : day.sceneIds) {
            Scene sc = data.sceneById.get(sid);
            if (sc == null) continue;
            h += sc.hours;
            for (String aid : sc.actorIds) {
                Actor a = data.actorById.get(aid);
                if (a != null && a.child) child[a.idx] += sc.hours;
            }
        }
        if (h > cfg.dayCapacityHours + EPS) return false;
        for (Actor a : data.actors) {
            if (a.child && child[a.idx] > data.childLimit(a, cfg) + EPS) return false;
        }
        return true;
    }

    // ================================================================ 入口

    /** 只做第一级块排序（纯场景地连拍骨架），用于策略对比与诊断。 */
    public static Schedule blockOnlySchedule(EngineData data, Config cfg) {
        Random rnd = new Random(cfg.seed);
        List<Block> blocks = buildBlocks(data, cfg);
        List<Block> ordered = nehOrder(blocks, cfg, data);
        optimizeBlockOrder(ordered, cfg, data, rnd, 40_000);
        Schedule sch = new Schedule();
        sch.days = flattenBlocks(ordered);
        sch.strategy = "块排序骨架";
        return sch;
    }

    /** 两级全局排期。 */
    public static Schedule globalSchedule(EngineData data, Config cfg) {
        Random rnd = new Random(cfg.seed);
        List<Block> blocks = buildBlocks(data, cfg);
        List<Block> ordered = nehOrder(blocks, cfg, data);
        optimizeBlockOrder(ordered, cfg, data, rnd, 40_000);

        List<DayPlan> days = flattenBlocks(ordered);
        List<String> movable = allSceneIds(data);
        runSceneSa(days, cfg, data, rnd, movable, Set.of(), cfg.saIterations);
        polish(days, cfg, data, movable, Set.of());
        compactEmptyDays(days);
        maybeGroupByLocation(days, cfg, data);
        compactEmptyDays(days);

        Schedule sch = new Schedule();
        sch.days = days;
        sch.strategy = "全局自动排期（" + strategyName(cfg) + "）";
        return sch;
    }

    /** 保留现有方案与锁定场次，只优化未锁定部分。 */
    public static Schedule refineSchedule(Schedule current, EngineData data, Config cfg) {
        Schedule sch = current.copyDeep();
        Set<String> locked = new HashSet<>();
        sch.locked.forEach((sid, v) -> {
            if (Boolean.TRUE.equals(v)) locked.add(sid);
        });
        List<String> movable = new ArrayList<>();
        for (Scene s : data.scenes) {
            if (!locked.contains(s.id)) movable.add(s.id);
        }
        Random rnd = new Random(cfg.seed + 1013);
        runSceneSa(sch.days, cfg, data, rnd, movable, locked, cfg.saIterations);
        polish(sch.days, cfg, data, movable, locked);
        compactEmptyDays(sch.days);
        maybeGroupByLocation(sch.days, cfg, data);
        compactEmptyDays(sch.days);
        sch.strategy = "尊重锁定的局部优化（" + strategyName(cfg) + "）";
        return sch;
    }

    public static String strategyName(Config cfg) {
        if (cfg.wActor >= 2.0 && cfg.wTransition <= 0.9) return "明星档期优先";
        if (cfg.wTransition >= 2.0 && cfg.wActor <= 0.9) return "场景集中优先";
        return "均衡取舍";
    }

    // ================================================================ 第一级：块构建与排序

    static final class Block {
        String locationId;
        List<DayPlan> bins = new ArrayList<>();
        double weight;
    }

    /** 按场景地分组；组内全部场次按工时降序首次适应装箱（FFD），童星约束随箱校验。
     *  日内的日/夜聚拢由最终的 maybeGroupByLocation 排序处理，避免把少量夜戏拆成零碎整日。 */
    private static List<Block> buildBlocks(EngineData data, Config cfg) {
        Map<String, List<Scene>> byLoc = new LinkedHashMap<>();
        for (Scene s : data.scenes) {
            byLoc.computeIfAbsent(s.locationId, k -> new ArrayList<>()).add(s);
        }
        List<Block> blocks = new ArrayList<>();
        for (Map.Entry<String, List<Scene>> e : byLoc.entrySet()) {
            List<Scene> group = new ArrayList<>(e.getValue());
            group.sort(Comparator.comparingDouble((Scene s) -> s.hours).reversed());

            Block b = new Block();
            b.locationId = e.getKey();
            double weight = 0;
            for (Scene sc : e.getValue()) {
                double maxRate = 0;
                for (String aid : sc.actorIds) {
                    Actor a = data.actorById.get(aid);
                    if (a != null) maxRate = Math.max(maxRate, a.dailyRate);
                }
                weight += maxRate;
            }
            b.weight = weight;
            b.bins.addAll(packFfd(group, cfg, data));
            blocks.add(b);
        }
        return blocks;
    }

    private static List<DayPlan> packFfd(List<Scene> scenes, Config cfg, EngineData data) {
        List<DayPlan> bins = new ArrayList<>();
        for (Scene sc : scenes) {
            DayPlan fitted = null;
            for (DayPlan bin : bins) {
                bin.sceneIds.add(sc.id);
                boolean ok = dayValid(bin, cfg, data);
                bin.sceneIds.remove(bin.sceneIds.size() - 1);
                if (ok) { fitted = bin; break; }
            }
            if (fitted == null) {
                DayPlan nb = new DayPlan();
                nb.sceneIds.add(sc.id); // 数据保证单场不超限；极端情况交给评估暴露
                bins.add(nb);
            } else {
                fitted.sceneIds.add(sc.id);
            }
        }
        return bins;
    }

    /** NEH：块按权重降序，逐个插入到使评估分最优的位置。 */
    private static List<Block> nehOrder(List<Block> blocks, Config cfg, EngineData data) {
        List<Block> sorted = new ArrayList<>(blocks);
        sorted.sort(Comparator.comparingDouble((Block b) -> b.weight).reversed());
        List<Block> ordered = new ArrayList<>();
        for (Block b : sorted) {
            double bestScore = Double.MAX_VALUE;
            int bestPos = 0;
            for (int pos = 0; pos <= ordered.size(); pos++) {
                List<Block> trial = new ArrayList<>(ordered);
                trial.add(pos, b);
                double v = evaluate(flattenBlocks(trial), cfg, data).value;
                if (v < bestScore - 1e-9) {
                    bestScore = v;
                    bestPos = pos;
                }
            }
            ordered.add(bestPos, b);
        }
        return ordered;
    }

    /** 块排列的模拟退火 + 最优交换/移动爬山。 */
    private static void optimizeBlockOrder(List<Block> order, Config cfg, EngineData data,
                                            Random rnd, int iterations) {
        Score cur = evaluate(flattenBlocks(order), cfg, data);
        double bestV = cur.value;
        List<Block> best = new ArrayList<>(order);

        double t0 = 400_000.0, tEnd = 500.0;
        int B = order.size();
        for (int it = 0; it < iterations; it++) {
            double t = t0 * Math.pow(tEnd / t0, (double) it / Math.max(1, iterations - 1));
            int op = rnd.nextInt(2);
            if (op == 0 && B >= 2) {
                int i = rnd.nextInt(B), j = rnd.nextInt(B - 1);
                if (j >= i) j++;
                Collections.swap(order, i, j);
                Score ns = evaluate(flattenBlocks(order), cfg, data);
                double delta = ns.value - cur.value;
                if (delta <= 0 || rnd.nextDouble() < Math.exp(-delta / Math.max(t, 1e-6))) {
                    cur = ns;
                    if (cur.value < bestV - 1e-7) { bestV = cur.value; best = new ArrayList<>(order); }
                } else {
                    Collections.swap(order, i, j);
                }
            } else if (B >= 2) {
                int i = rnd.nextInt(B);
                Block b = order.remove(i);
                int ins = rnd.nextInt(B - 1 + 1); // 0..B-1（删除后长度 B-1，add 合法位 0..B-1）
                if (ins == i) {
                    order.add(i, b);
                    continue;
                }
                order.add(ins, b);
                Score ns = evaluate(flattenBlocks(order), cfg, data);
                double delta = ns.value - cur.value;
                if (delta <= 0 || rnd.nextDouble() < Math.exp(-delta / Math.max(t, 1e-6))) {
                    cur = ns;
                    if (cur.value < bestV - 1e-7) { bestV = cur.value; best = new ArrayList<>(order); }
                } else {
                    order.remove(ins);
                    order.add(i, b);
                }
            }
        }
        order.clear();
        order.addAll(best);

        // 爬山：在副本上枚举所有块交换与块移动，每轮取最优改进排列；多轮至收敛
        for (int round = 0; round < 6; round++) {
            double base = evaluate(flattenBlocks(order), cfg, data).value;
            double bv = base;
            List<Block> bestPerm = null;

            for (int i = 0; i < B; i++) {
                for (int j = i + 1; j < B; j++) {
                    List<Block> trial = new ArrayList<>(order);
                    Collections.swap(trial, i, j);
                    double v = evaluate(flattenBlocks(trial), cfg, data).value;
                    if (v < bv - 1e-7) { bv = v; bestPerm = trial; }
                }
            }
            for (int i = 0; i < B; i++) {
                Block blk = order.get(i);
                for (int ins = 0; ins < B; ins++) {
                    if (ins == i) continue;
                    List<Block> trial = new ArrayList<>(order);
                    trial.remove(i);
                    trial.add(ins, blk);
                    double v = evaluate(flattenBlocks(trial), cfg, data).value;
                    if (v < bv - 1e-7) { bv = v; bestPerm = trial; }
                }
            }
            if (bestPerm == null) break;
            order.clear();
            order.addAll(bestPerm);
        }
    }

    private static List<DayPlan> flattenBlocks(List<Block> blocks) {
        List<DayPlan> out = new ArrayList<>();
        for (Block b : blocks) out.addAll(b.bins);
        return out;
    }

    // ================================================================ 第二级：场次级退火

    private static void runSceneSa(List<DayPlan> days, Config cfg, EngineData data, Random rnd,
                                  List<String> movable, Set<String> locked, int iterations) {
        Score cur = evaluate(days, cfg, data);
        double best = cur.value;
        List<DayPlan> bestSnap = copyDays(days);

        double t0 = 150_000.0;
        double tEnd = 250.0;
        for (int it = 0; it < iterations; it++) {
            double t = t0 * Math.pow(tEnd / t0, (double) it / Math.max(1, iterations - 1));
            int op = locked.isEmpty() ? rnd.nextInt(4) : rnd.nextInt(2);
            Runnable undo = null;
            if (op == 0) undo = opMove(days, cfg, data, rnd, movable);
            else if (op == 1) undo = opSwapScenes(days, cfg, data, rnd, movable);
            else if (op == 2) undo = opSwapDays(days, rnd);
            else undo = opMoveRange(days, rnd);

            if (undo == null) continue;
            Score ns = evaluate(days, cfg, data);
            double delta = ns.value - cur.value;
            if (delta <= 0 || rnd.nextDouble() < Math.exp(-delta / Math.max(t, 1e-6))) {
                cur = ns;
                if (cur.value < best - 1e-7) {
                    best = cur.value;
                    bestSnap = copyDays(days);
                }
            } else {
                undo.run();
            }
        }
        days.clear();
        days.addAll(bestSnap);
    }

    /** 把一个可移动场次移到随机拍摄日的随机位置（可开新日）。返回撤销动作。 */
    private static Runnable opMove(List<DayPlan> days, Config cfg, EngineData data,
                                    Random rnd, List<String> movable) {
        if (movable.isEmpty()) return null;
        String sid = movable.get(rnd.nextInt(movable.size()));
        int from = dayOf(days, sid);
        if (from < 0) return null;
        DayPlan fromDay = days.get(from);
        int fromPos = fromDay.sceneIds.indexOf(sid);
        fromDay.sceneIds.remove(fromPos);

        int D = days.size();
        boolean newDay = rnd.nextDouble() < 0.10;
        DayPlan toDay;
        if (newDay) {
            toDay = new DayPlan();
            days.add(toDay);
        } else {
            toDay = days.get(rnd.nextInt(D));
        }
        int toPos = rnd.nextInt(toDay.sceneIds.size() + 1);
        toDay.sceneIds.add(toPos, sid);

        if (!dayValid(toDay, cfg, data) || !dayValid(fromDay, cfg, data)) {
            toDay.sceneIds.remove(sid);
            fromDay.sceneIds.add(Math.min(fromPos, fromDay.sceneIds.size()), sid);
            if (newDay) days.remove(toDay);
            return null;
        }
        return () -> {
            toDay.sceneIds.remove(sid);
            fromDay.sceneIds.add(Math.min(fromPos, fromDay.sceneIds.size()), sid);
            if (newDay) days.remove(toDay);
        };
    }

    /** 交换两个可移动场次（同日换序或跨日对调）。 */
    private static Runnable opSwapScenes(List<DayPlan> days, Config cfg, EngineData data,
                                         Random rnd, List<String> movable) {
        if (movable.size() < 2) return null;
        String s1 = movable.get(rnd.nextInt(movable.size()));
        String s2 = movable.get(rnd.nextInt(movable.size()));
        if (s1.equals(s2)) return null;
        int d1 = dayOf(days, s1), d2 = dayOf(days, s2);
        if (d1 < 0 || d2 < 0) return null;
        DayPlan day1 = days.get(d1), day2 = days.get(d2);
        int p1 = day1.sceneIds.indexOf(s1), p2 = day2.sceneIds.indexOf(s2);

        if (d1 == d2) {
            Collections.swap(day1.sceneIds, p1, p2);
            if (!dayValid(day1, cfg, data)) {
                Collections.swap(day1.sceneIds, p1, p2);
                return null;
            }
            return () -> Collections.swap(day1.sceneIds, p1, p2);
        }
        String old1 = day1.sceneIds.get(p1);
        String old2 = day2.sceneIds.get(p2);
        day1.sceneIds.set(p1, s2);
        day2.sceneIds.set(p2, s1);
        if (!dayValid(day1, cfg, data) || !dayValid(day2, cfg, data)) {
            day1.sceneIds.set(p1, old1);
            day2.sceneIds.set(p2, old2);
            return null;
        }
        return () -> {
            day1.sceneIds.set(p1, old1);
            day2.sceneIds.set(p2, old2);
        };
    }

    /** 交换两个拍摄日的整体顺序。 */
    private static Runnable opSwapDays(List<DayPlan> days, Random rnd) {
        int D = days.size();
        if (D < 2) return null;
        int i = rnd.nextInt(D);
        int j0 = rnd.nextInt(D - 1);
        int j = j0 >= i ? j0 + 1 : j0;
        final int fi = i;
        final int fj = j;
        Collections.swap(days, fi, fj);
        return () -> Collections.swap(days, fi, fj);
    }

    /** 把连续若干个拍摄日作为一个区间搬到另一个位置。 */
    private static Runnable opMoveRange(List<DayPlan> days, Random rnd) {
        int D = days.size();
        if (D < 2) return null;
        int a = rnd.nextInt(D);
        int maxLen = Math.min(4, D - a);
        int len = 1 + rnd.nextInt(maxLen);
        int remaining = D - len;
        int to = rnd.nextInt(remaining + 1);
        if (to == a) return null;
        List<DayPlan> range = new ArrayList<>(days.subList(a, a + len));
        days.subList(a, a + len).clear();
        days.addAll(to, range);
        return () -> {
            days.subList(to, to + len).clear();
            days.addAll(a, range);
        };
    }

    // ================================================================ 爬山精修

    private static void polish(List<DayPlan> days, Config cfg, EngineData data,
                               List<String> movable, Set<String> locked) {
        double current = evaluate(days, cfg, data).value;
        for (int round = 0; round < 8; round++) {
            boolean improved = false;

            for (String sid : movable) {
                int from = dayOf(days, sid);
                if (from < 0) continue;
                double bestV = current;
                int bestTo = -1;
                for (int to = 0; to <= days.size(); to++) {
                    Runnable u = applyMoveAppend(days, sid, from, to, cfg, data);
                    if (u == null) continue;
                    double v = evaluate(days, cfg, data).value;
                    u.run();
                    if (v < bestV - 1e-7) {
                        bestV = v;
                        bestTo = to;
                    }
                }
                if (bestTo >= 0) {
                    Runnable applied = applyMoveAppend(days, sid, from, bestTo, cfg, data);
                    if (applied != null) {
                        current = bestV;
                        improved = true;
                    }
                }
            }

            double bestV = current;
            int bi = -1, bj = -1;
            int D = days.size();
            for (int i = 0; i < D; i++) {
                for (int j = i + 1; j < D; j++) {
                    Collections.swap(days, i, j);
                    double v = evaluate(days, cfg, data).value;
                    Collections.swap(days, i, j);
                    if (v < bestV - 1e-7) { bestV = v; bi = i; bj = j; }
                }
            }
            if (bi >= 0) {
                Collections.swap(days, bi, bj);
                current = bestV;
                improved = true;
            }

            bestV = current;
            int ba = -1, blen = 0, bto = -1;
            for (int a = 0; a < D; a++) {
                for (int len = 1; len <= Math.min(3, D - a); len++) {
                    int remaining = D - len;
                    for (int to = 0; to <= remaining; to++) {
                        if (to == a) continue;
                        List<DayPlan> range = new ArrayList<>(days.subList(a, a + len));
                        days.subList(a, a + len).clear();
                        days.addAll(to, range);
                        double v = evaluate(days, cfg, data).value;
                        days.subList(to, to + len).clear();
                        days.addAll(a, range);
                        if (v < bestV - 1e-7) { bestV = v; ba = a; blen = len; bto = to; }
                    }
                }
            }
            if (ba >= 0) {
                List<DayPlan> range = new ArrayList<>(days.subList(ba, ba + blen));
                days.subList(ba, ba + blen).clear();
                days.addAll(bto, range);
                current = bestV;
                improved = true;
            }

            if (!improved) break;
        }
    }

    /** 把 sid 从 from 日移出并追加到 to 日（to==days.size() 表示新开一天）。 */
    private static Runnable applyMoveAppend(List<DayPlan> days, String sid, int from, int to,
                                            Config cfg, EngineData data) {
        if (from < 0 || from >= days.size()) return null;
        DayPlan fromDay = days.get(from);
        int fromPos = fromDay.sceneIds.indexOf(sid);
        if (fromPos < 0) return null;
        fromDay.sceneIds.remove(fromPos);

        boolean newDay = to >= days.size();
        DayPlan toDay;
        if (newDay) {
            toDay = new DayPlan();
            days.add(toDay);
        } else {
            if (to < 0 || to >= days.size()) {
                fromDay.sceneIds.add(fromPos, sid);
                return null;
            }
            toDay = days.get(to);
        }
        toDay.sceneIds.add(sid);
        if (!dayValid(toDay, cfg, data) || !dayValid(fromDay, cfg, data)) {
            toDay.sceneIds.remove(sid);
            fromDay.sceneIds.add(Math.min(fromPos, fromDay.sceneIds.size()), sid);
            if (newDay) days.remove(toDay);
            return null;
        }
        return () -> {
            toDay.sceneIds.remove(sid);
            fromDay.sceneIds.add(Math.min(fromPos, fromDay.sceneIds.size()), sid);
            if (newDay) days.remove(toDay);
        };
    }

    /** 每个拍摄日内按 场景地 → 日/夜 → 场号 聚拢排序，降低日内转场。 */
    private static void maybeGroupByLocation(List<DayPlan> days, Config cfg, EngineData data) {
        double before = evaluate(days, cfg, data).value;
        List<List<String>> snapshot = new ArrayList<>();
        for (DayPlan d : days) snapshot.add(new ArrayList<>(d.sceneIds));

        for (DayPlan d : days) {
            d.sceneIds.sort(Comparator
                    .comparing((String sid) -> data.sceneById.get(sid).locationId)
                    .thenComparingInt(sid -> data.sceneById.get(sid).night ? 1 : 0)
                    .thenComparingInt(sid -> data.sceneById.get(sid).no));
        }
        double after = evaluate(days, cfg, data).value;
        if (after > before + 1e-7) {
            for (int i = 0; i < days.size(); i++) {
                days.get(i).sceneIds.clear();
                days.get(i).sceneIds.addAll(snapshot.get(i));
            }
        }
    }

    public static void compactEmptyDays(List<DayPlan> days) {
        days.removeIf(d -> d.sceneIds.isEmpty());
    }

    // ================================================================ 工具

    public static int dayOf(List<DayPlan> days, String sid) {
        for (int i = 0; i < days.size(); i++) {
            if (days.get(i).sceneIds.contains(sid)) return i;
        }
        return -1;
    }

    public static List<String> allSceneIds(EngineData data) {
        List<String> ids = new ArrayList<>(data.scenes.size());
        for (Scene s : data.scenes) ids.add(s.id);
        return ids;
    }

    public static List<DayPlan> copyDays(List<DayPlan> days) {
        List<DayPlan> r = new ArrayList<>(days.size());
        for (DayPlan d : days) r.add(d.copy());
        return r;
    }
}
