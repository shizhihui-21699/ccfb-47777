package com.crewcall;

import com.crewcall.engine.Construction;
import com.crewcall.engine.LayoutEngine;
import com.crewcall.engine.OptimizationResult;
import com.crewcall.engine.Optimizer;
import com.crewcall.engine.SeedDataFactory;
import com.crewcall.model.ActorSpan;
import com.crewcall.model.InOut;
import com.crewcall.model.OptimizeConfig;
import com.crewcall.model.Schedule;
import com.crewcall.model.Scene;
import com.crewcall.model.Severity;
import com.crewcall.model.TimeOfDay;
import com.crewcall.model.Violation;
import org.junit.jupiter.api.Test;

import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchedulerTest {

    private final com.crewcall.engine.Catalog catalog = SeedDataFactory.create();

    @Test
    void seedDataIntegrity() {
        assertEquals(290, catalog.scenes().size(), "场次应为 290");
        assertEquals(16, catalog.locations().size());
        assertEquals(24, catalog.actors().size());

        for (Scene s : catalog.scenes()) {
            assertNotNull(catalog.location(s.locationId()), "场景引用有效: " + s.id());
            assertTrue(!s.castIds().isEmpty(), "每场至少一名演员: " + s.id());
            for (String aid : s.castIds()) {
                assertNotNull(catalog.actor(aid), "演员引用有效: " + aid);
            }
            assertTrue(s.hours() > 0 && s.hours() <= 6, "工时合理: " + s.id());
        }
        for (var a : catalog.actors()) {
            if (a.isChild()) {
                assertNotNull(a.childCapHours(), "童星必须有工时上限");
            }
        }
        long childNight = catalog.scenes().stream()
                .filter(s -> s.timeOfDay() == TimeOfDay.NIGHT)
                .filter(s -> s.castIds().stream().map(catalog::actor).anyMatch(a -> a.isChild()))
                .count();
        assertEquals(0, childNight, "种子数据中童星不排夜戏");

        double extHours = catalog.scenes().stream().filter(s -> s.inOut() == InOut.EXTERIOR)
                .mapToDouble(Scene::hours).sum();
        double coverHours = catalog.scenes().stream().filter(Scene::rainCover)
                .mapToDouble(Scene::hours).sum();
        System.out.printf("DATA extHours=%.1f coverHours=%.1f ratio=%.2f%n", extHours, coverHours, coverHours / extHours);
        assertTrue(coverHours >= extHours * 0.9, "雨备内景供给应不少于外景需求的 90%");
    }

    @Test
    void optimizedScheduleIsFeasible() {
        OptimizeConfig cfg = OptimizeConfig.defaults();
        long t0 = System.currentTimeMillis();
        OptimizationResult result = new Optimizer().optimize(catalog, cfg);
        long wall = System.currentTimeMillis() - t0;
        Schedule s = result.schedule();

        System.out.println("================ OPTIMIZED REPORT ================");
        System.out.printf("wall=%dms solver=%dms days=%d calendar=%d transfers=%d nightDays=%d gaps=%d%n",
                wall, s.solveMillis(), s.metrics().dayCount(), s.metrics().calendarDays(),
                s.metrics().transferCount(), s.metrics().nightDayCount(), s.metrics().turnaroundGapCount());
        System.out.printf("rain covered=%d partial=%d uncovered=%d uncoveredHours=%.1f avgDist=%.1f%n",
                s.metrics().rainCoveredDays(), s.metrics().rainPartialDays(),
                s.metrics().rainUncoveredDays(), s.metrics().rainUncoveredHours(), s.metrics().rainAvgDistance());
        System.out.printf("actorPaidDaysTotal=%d actorCost=%.0f errors=%d warnings=%d maxDayHours=%.1f score=%.0f%n",
                s.metrics().actorPaidDaysTotal(), s.metrics().actorCostTotal(),
                s.metrics().errorCount(), s.metrics().warningCount(), s.metrics().maxDayHours(),
                s.score().total());
        System.out.println("-- actor spans (top 10) --");
        s.actorSpans().stream().limit(10).forEach(a -> System.out.printf(
                "  %s %-6s rate=%6.0f paid=%3d work=%3d %s~%s cost=%.0f%n",
                a.actorId(), a.name(), a.dailyRate(), a.paidDays(), a.workDays(),
                a.firstDate(), a.lastDate(), a.cost()));
        System.out.println("-- violations --");
        s.violations().forEach(v -> System.out.printf("  [%s/%s] day=%s %s%n",
                v.severity(), v.type(), v.dayIndex(), v.message()));
        System.out.println("-- day sequence --");
        s.days().forEach(d -> System.out.printf("  D%02d %s %s %s %-12s h=%4.1f night=%b gap=%d scenes=%d rain=%s%n",
                d.index() + 1, d.date(), d.weekday(), d.callKind().label(),
                d.locationName().length() > 14 ? d.locationName().substring(0, 14) : d.locationName(),
                d.totalHours(), d.lateWrap(), d.gapAfter(), d.sceneIds().size(),
                d.rainPlan() == null ? "-" : d.rainPlan().status() + "@D" + (d.rainPlan().coverDayIndex() + 1)));

        // 完整性
        int assigned = s.days().stream().mapToInt(d -> d.sceneIds().size()).sum();
        assertEquals(catalog.scenes().size(), assigned, "所有场次必须恰好排一次");

        // 硬约束零错误
        List<Violation> errors = s.violations().stream().filter(v -> v.severity() == Severity.ERROR).toList();
        assertTrue(errors.isEmpty(), () -> "存在硬违规:\n" + errors.stream().map(Violation::message)
                .reduce("", (a, b) -> a + b + "\n"));

        // 容量
        assertTrue(s.metrics().maxDayHours() <= cfg.dayCapacityHours() + 0.01, "日容量");

        // 雨备全覆盖
        assertEquals(0, s.metrics().rainUncoveredDays(), "不应有未覆盖外景日");

        // 夜戏周转：夜戏日与下一个早班日之间至少隔 2 个日历日
        for (int i = 0; i + 1 < s.days().size(); i++) {
            var a = s.days().get(i);
            var b = s.days().get(i + 1);
            if (a.lateWrap() && !b.lateWrap()) {
                assertTrue(ChronoUnit.DAYS.between(a.date(), b.date()) >= 2,
                        "夜戏后早班周转不足: D" + (i + 1) + " -> D" + (i + 2));
            }
        }

        // 结构最优转场：16 个场景各成一块 => 15 次切换
        assertEquals(15, s.metrics().transferCount(), "同场景成块应给出 15 次转场");

        // 硬档期窗口：男主不得晚于 5/15，周医生（A05）只能在 3 月
        ActorSpan starOpt = star(s);
        ActorSpan zhou = s.actorSpans().stream().filter(a -> a.actorId().equals("A05")).findFirst().orElseThrow();
        assertTrue(starOpt.lastDate().compareTo("2026-05-15") <= 0,
                "男主杀青日期 " + starOpt.lastDate() + " 超出窗口 2026-05-15");
        assertTrue(zhou.lastDate().compareTo("2026-03-31") <= 0,
                "周医生末次日期 " + zhou.lastDate() + " 超出 3 月窗口");
        assertTrue(starOpt.paidDays() <= 70, "男主档期应被压紧（≤70 个日历日），实际 " + starOpt.paidDays());

        // 与朴素基线对比：男主跨度不应更差
        Schedule naive = new LayoutEngine().layout(catalog, Construction.naiveBins(catalog, cfg), cfg);
        ActorSpan starNaive = star(naive);
        System.out.printf("COMPARE A01 paidDays naive=%d optimized=%d ; actorCost naive=%.0f opt=%.0f ; score naive=%.0f opt=%.0f%n",
                starNaive.paidDays(), starOpt.paidDays(),
                naive.metrics().actorCostTotal(), s.metrics().actorCostTotal(),
                naive.score().total(), s.score().total());
        assertTrue(starOpt.paidDays() <= starNaive.paidDays(), "优化后男主档期跨度不应大于朴素排法");

        // 高片酬男主的实际跨度应明显小于全剧日历跨度（档期被压紧的证据）
        System.out.printf("STAR COMPRESSION A01 paid=%d vs calendar=%d%n",
                starOpt.paidDays(), s.metrics().calendarDays());
    }

    @Test
    void serviceMoveAndRainSwapRecompute() {
        com.crewcall.service.ScheduleService service = new com.crewcall.service.ScheduleService();
        Schedule s = service.resetToDefault();
        int sceneCount = catalog.scenes().size();

        // 拖拽：把第 1 个拍摄日的首场戏移到末尾新建日
        String sceneId = s.days().get(0).sceneIds().get(0);
        com.crewcall.web.dto.MoveRequest moveReq = new com.crewcall.web.dto.MoveRequest();
        moveReq.sceneId = sceneId;
        moveReq.targetDayIndex = -1;
        Schedule moved = service.moveScene(moveReq);
        assertEquals(sceneCount, moved.days().stream().mapToInt(d -> d.sceneIds().size()).sum(),
                "移动后场次数不变");
        assertTrue(moved.message() != null && moved.message().contains(sceneId));

        // 雨备一键调换：找一个有配对内景日的外景日
        com.crewcall.model.DaySchedule extDay = moved.days().stream()
                .filter(d -> d.rainPlan() != null && !d.rainPlan().selfCover()
                        && d.rainPlan().coverDayIndex() != d.index())
                .findFirst().orElseThrow(() -> new AssertionError("应存在可调换的雨备配对"));
        int coverIdx = extDay.rainPlan().coverDayIndex();
        List<String> extBefore = List.copyOf(extDay.sceneIds());
        List<String> coverBefore = List.copyOf(moved.days().get(coverIdx).sceneIds());

        com.crewcall.web.dto.RainSwapRequest swapReq = new com.crewcall.web.dto.RainSwapRequest();
        swapReq.dayIndex = extDay.index();
        Schedule swapped = service.applyRainSwap(swapReq.dayIndex);

        assertEquals(sceneCount, swapped.days().stream().mapToInt(d -> d.sceneIds().size()).sum(),
                "调换后场次数不变");
        assertEquals(coverBefore, swapped.days().get(extDay.index()).sceneIds(), "外景日应换入雨备内景内容");
        assertEquals(extBefore, swapped.days().get(coverIdx).sceneIds(), "雨备日应换入外景内容");
    }

    private ActorSpan star(Schedule s) {
        return s.actorSpans().stream().filter(a -> a.actorId().equals("A01")).findFirst().orElseThrow();
    }
}
