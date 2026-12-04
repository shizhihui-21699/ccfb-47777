import com.chaopai.callsheet.domain.*;
import com.chaopai.callsheet.engine.*;
import com.chaopai.callsheet.seed.SeedData;

import java.time.LocalDate;
import java.util.*;

/** 引擎离线自检：打印排期指标、约束校验、锁定优化、雨天替换。不依赖 Spring。 */
public class EngineCheck {

    static int failures = 0;

    public static void main(String[] args) {
        var actors = SeedData.actors();
        var locs = SeedData.locations();
        var scenes = SeedData.scenes();
        EngineData data = new EngineData(actors, locs, scenes);

        double totalHours = scenes.stream().mapToDouble(s -> s.hours).sum();
        long extCount = scenes.stream().filter(s -> s.exterior).count();
        long nightCount = scenes.stream().filter(s -> s.night).count();
        System.out.printf("数据集: 演员%d 地点%d 场次%d 总工时%.1fh 外景%d 夜戏%d%n",
                actors.size(), locs.size(), scenes.size(), totalHours, extCount, nightCount);

        Config cfg = new Config();
        long t0 = System.currentTimeMillis();
        Schedule sch = Scheduler.globalSchedule(data, cfg);
        long ms = System.currentTimeMillis() - t0;
        Score sc = Scheduler.evaluate(sch.days, cfg, data);
        System.out.printf("%n[默认均衡] 耗时%dms  天数=%d  转场=%d  区块=%d  夜戏日=%d%n",
                ms, sc.days, sc.transitions, sc.locationBlocks, sc.nightDays);
        System.out.printf("  演员档期费=%,.0f  转场费=%,.0f  日成本=%,.0f  夜附加=%,.0f  合计=%,.0f  评分=%,.0f%n",
                sc.actorCost, sc.transitionCost, sc.dayCost, sc.nightCost,
                sc.actorCost + sc.transitionCost + sc.dayCost + sc.nightCost, sc.value);
        System.out.printf("  雨天缺口=%.1fh(罚分%,.0f) 容量超载=%.2fh 童星超载=%.2fh 硬可行=%s%n",
                sc.rainGapHours, sc.rainPenalty, sc.overloadHours, sc.childOverloadHours, sc.hardFeasible());

        System.out.println("  演员档期 TOP8:");
        actors.stream()
                .sorted((a, b) -> Double.compare(sc.actorCosts[b.idx], sc.actorCosts[a.idx]))
                .limit(8)
                .forEach(a -> System.out.printf("    %-4s %-12s 日酬%,7.0f 首D%02d 末D%02d 档期%2d天 实拍%2d天 费用%,10.0f%n",
                        a.id, a.name, a.dailyRate, sc.firstDay[a.idx] + 1, sc.lastDay[a.idx] + 1,
                        sc.spanDays[a.idx], sc.shootDays[a.idx], sc.actorCosts[a.idx]));
        var topStar = actors.stream().max(Comparator.comparingDouble(a -> a.dailyRate)).orElseThrow();
        System.out.printf("  >> 最高片酬 %s 档期压到 %d 天%n", topStar.name, sc.spanDays[topStar.idx]);

        LocalDate start = LocalDate.parse(cfg.startDate);
        List<RainPlan> plans = RainPlanner.buildPlans(sch.days, cfg, data, start);
        long covered = plans.stream().filter(p -> p.feasible).count();
        System.out.printf("  雨天预案: 外景日 %d, 可配对 %d%n", plans.size(), covered);
        plans.stream().filter(p -> !p.feasible).limit(5)
                .forEach(p -> System.out.printf("    缺口 D%d ext=%.1f backup=%.1f%n",
                        p.dayIndex + 1, p.extHours, p.backupHours));

        System.out.println("  前 10 个拍摄日:");
        for (int i = 0; i < Math.min(10, sch.days.size()); i++) {
            DayPlan d = sch.days.get(i);
            double h = 0;
            List<String> locSeq = new ArrayList<>();
            boolean night = false;
            for (String sid : d.sceneIds) {
                Scene s = data.sceneById.get(sid);
                h += s.hours;
                if (s.night) night = true;
                String ln = data.locById.get(s.locationId).name;
                if (locSeq.isEmpty() || !locSeq.get(locSeq.size() - 1).equals(ln)) locSeq.add(ln);
            }
            LocalDate dt = DateUtil.dateOf(start, i, 0);
            System.out.printf("    D%02d %s(%s) %2d场 %4.1fh %s %s | %s%n",
                    i + 1, dt, DateUtil.weekday(dt), d.sceneIds.size(), h,
                    night ? "夜" : "日", d.rainSwapped ? "雨替" : "    ",
                    String.join(" → ", locSeq));
        }
        System.out.println("  末 3 个拍摄日:");
        for (int i = Math.max(0, sch.days.size() - 3); i < sch.days.size(); i++) {
            DayPlan d = sch.days.get(i);
            double h = 0;
            for (String sid : d.sceneIds) h += data.sceneById.get(sid).hours;
            System.out.printf("    D%02d %2d场 %.1fh%n", i + 1, d.sceneIds.size(), h);
        }

        // 断言硬约束
        check("所有场次恰好排一次", allAssignedOnce(sch, scenes));
        check("硬约束全部满足", sc.hardFeasible());
        check("雨天替补无缺口", sc.rainGapHours <= 1e-6);
        check("天数在合理区间(30-120)", sc.days >= 30 && sc.days <= 120);

        // 锁定优化：把第 3 天的第一场锁住，优化后该场仍在第 3 天（索引 2）
        Schedule copy = sch.copyDeep();
        String lockedSid = copy.days.get(2).sceneIds.get(0);
        int lockedDayBefore = Scheduler.dayOf(copy.days, lockedSid);
        copy.locked.put(lockedSid, true);
        Schedule refined = Scheduler.refineSchedule(copy, data, cfg);
        int lockedDayAfter = Scheduler.dayOf(refined.days, lockedSid);
        Score rs = Scheduler.evaluate(refined.days, cfg, data);
        System.out.printf("%n[锁定优化] 锁定 %s(原D%d) 优化后在 D%d, 硬可行=%s, 评分=%,.0f (原=%,.0f)%n",
                lockedSid, lockedDayBefore + 1, lockedDayAfter + 1, rs.hardFeasible(), rs.value, sc.value);
        check("锁定场次保持在原拍摄日", lockedDayAfter == lockedDayBefore);
        check("锁定优化后硬约束满足", rs.hardFeasible());

        // 雨天替换演练：找第一个外景日
        int extDay = -1;
        for (int i = 0; i < sch.days.size(); i++) {
            if (sch.days.get(i).sceneIds.stream().map(data.sceneById::get).anyMatch(s -> s.exterior)) {
                extDay = i; break;
            }
        }
        Schedule rain = sch.copyDeep();
        try {
            SwapReport rep = RainPlanner.applySwap(rain, extDay, cfg, data, start);
            Score rsc = Scheduler.evaluate(rain.days, cfg, data);
            System.out.printf("%n[雨天替换] D%d %s%n 移动外景%d场 替补内景%d场; 替换后天数=%d 硬可行=%s 雨天缺口=%.1f%n",
                    extDay + 1, rep.date, rep.movedExt.size(), rep.movedBackup.size(),
                    rain.days.size(), rsc.hardFeasible(), rsc.rainGapHours);
            System.out.println("  " + rep.summary);
            check("雨天替换后硬约束满足", rsc.hardFeasible());
            check("雨天替换后场次仍齐全", allAssignedOnce(rain, scenes));
        } catch (Exception e) {
            System.out.println("[雨天替换] 失败: " + e.getMessage());
            failures++;
        }

        // 策略对比：明星优先 vs 场景集中（各打印块骨架与最终两级结果）
        runPreset(data, cfg, "均衡默认", 1.0, 1.0, 1.0, 40_000);
        runPreset(data, cfg, "明星档期优先", 1.0, 3.0, 0.35, 60_000);
        runPreset(data, cfg, "场景集中优先", 1.0, 0.4, 4.0, 12_000);

        System.out.println(failures == 0 ? "\n✅ ALL CHECKS PASSED" : "\n❌ " + failures + " CHECKS FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void runPreset(EngineData data, Config base, String name, double wDay, double wActor, double wTr, int iters) {
        Config c = base.copy();
        c.wDay = wDay; c.wActor = wActor; c.wTransition = wTr;
        c.saIterations = iters;
        var star = data.actors.stream().max(Comparator.comparingDouble(a -> a.dailyRate)).orElseThrow();

        long t0 = System.currentTimeMillis();
        Schedule block = Scheduler.blockOnlySchedule(data, c);
        Score bs = Scheduler.evaluate(block.days, c, data);
        long tb = System.currentTimeMillis() - t0;

        long t1 = System.currentTimeMillis();
        Schedule s = Scheduler.globalSchedule(data, c);
        Score sc = Scheduler.evaluate(s.days, c, data);
        long tf = System.currentTimeMillis() - t1;

        System.out.printf("%n[策略:%s] 块骨架 %dms: 天数=%d 转场=%d 演员费=%,.0f %s档期=%d天 雨缺=%.1f 硬可行=%s%n",
                name, tb, bs.days, bs.transitions, bs.actorCost, star.name, bs.spanDays[star.idx], bs.rainGapHours, bs.hardFeasible());
        System.out.printf("           最终两级 %dms: 天数=%d 转场=%d 区块=%d 演员费=%,.0f 总=%,.0f %s档期=%d天 雨缺=%.1f 硬可行=%s%n",
                tf, sc.days, sc.transitions, sc.locationBlocks, sc.actorCost,
                sc.actorCost + sc.transitionCost + sc.dayCost + sc.nightCost,
                star.name, sc.spanDays[star.idx], sc.rainGapHours, sc.hardFeasible());
        // 前三大片酬演员跨度
        data.actors.stream().sorted((x, y) -> Double.compare(y.dailyRate, x.dailyRate)).limit(3)
                .forEach(a -> System.out.printf("             %s(日酬%.0f): 块骨架%2d天 -> 最终%2d天%n",
                        a.name, a.dailyRate, bs.spanDays[a.idx], sc.spanDays[a.idx]));
    }

    static boolean allAssignedOnce(Schedule sch, List<Scene> scenes) {
        Map<String, Integer> count = new HashMap<>();
        for (DayPlan d : sch.days) for (String sid : d.sceneIds) count.merge(sid, 1, Integer::sum);
        if (count.size() != scenes.size()) return false;
        for (Scene s : scenes) if (count.getOrDefault(s.id, 0) != 1) return false;
        return true;
    }

    static void check(String name, boolean ok) {
        System.out.println((ok ? "  ✅ " : "  ❌ ") + name);
        if (!ok) failures++;
    }
}
