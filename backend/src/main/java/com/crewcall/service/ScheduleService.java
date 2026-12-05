package com.crewcall.service;

import com.crewcall.engine.Catalog;
import com.crewcall.engine.Construction;
import com.crewcall.engine.DayBin;
import com.crewcall.engine.LayoutEngine;
import com.crewcall.engine.OptimizationResult;
import com.crewcall.engine.Optimizer;
import com.crewcall.engine.SeedDataFactory;
import com.crewcall.model.ActorSpan;
import com.crewcall.model.Comparison;
import com.crewcall.model.OptimizeConfig;
import com.crewcall.model.RainPlan;
import com.crewcall.model.Schedule;
import com.crewcall.web.dto.MoveRequest;
import com.crewcall.web.dto.OptimizeRequest;
import com.crewcall.web.dto.RainSwapRequest;
import com.crewcall.web.dto.ProjectView;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 排期状态服务：持有项目数据与“当前排期”（内存态）。
 * 启动即自动优化出一版推荐排期；前端的拖拽、雨备调换都在同一套
 * {@link LayoutEngine} 约束口径下重算并返回完整新状态。
 */
@Service
public class ScheduleService {

    private static final Logger log = LoggerFactory.getLogger(ScheduleService.class);
    private static final String STAR_ACTOR_ID = "A01";

    private final Catalog catalog = SeedDataFactory.create();
    private final LayoutEngine layoutEngine = new LayoutEngine();

    private volatile OptimizeConfig config = OptimizeConfig.defaults();
    private volatile List<DayBin> bins = List.of();
    private volatile Schedule current;
    private volatile Schedule naiveSchedule;

    @PostConstruct
    void init() {
        log.info("载入剧本数据：{}，演员 {} 名，场景 {} 个，场次 {} 场",
                catalog.title(), catalog.actors().size(), catalog.locations().size(), catalog.scenes().size());
        Schedule s = optimizeInternal(OptimizeConfig.defaults());
        logSummary("初始自动排期", s);
    }

    public ProjectView project() {
        return new ProjectView(catalog.title(), config.startDate(), config,
                catalog.actors(), catalog.locations(), catalog.scenes());
    }

    public Schedule current() {
        return current;
    }

    public synchronized Schedule optimize(OptimizeRequest req) {
        OptimizeConfig cfg = mergeConfig(req);
        Schedule s = optimizeInternal(cfg);
        logSummary("自动排期（权重 T/A/B/R = {}/{}/{}/{}）".formatted(
                cfg.weightTransfer(), cfg.weightActor(), cfg.weightBase(), cfg.weightRain()), s);
        return s;
    }

    public synchronized Schedule resetToDefault() {
        config = OptimizeConfig.defaults();
        Schedule s = optimizeInternal(config);
        logSummary("恢复默认最优排期", s);
        return s;
    }

    private Schedule optimizeInternal(OptimizeConfig cfg) {
        this.config = cfg;
        OptimizationResult result = new Optimizer().optimize(catalog, cfg);
        this.bins = result.bins();
        this.naiveSchedule = layoutEngine.layout(catalog, Construction.naiveBins(catalog, cfg), cfg);
        Schedule s = result.schedule().withComparison(buildComparison(result.schedule(), naiveSchedule));
        s = s.withMessage("自动排期完成：%d 个拍摄日、%d 个日历日，转场 %d 次，雨备覆盖 %d/%d 外景日，硬违规 %d，求解 %dms"
                .formatted(s.metrics().dayCount(), s.metrics().calendarDays(), s.metrics().transferCount(),
                        s.metrics().rainCoveredDays(), s.metrics().exteriorDayCount(),
                        s.metrics().errorCount(), s.solveMillis()));
        this.current = s;
        return s;
    }

    /** 拖拽移动场次。targetDayIndex=-1 或等于当前日数表示新建拍摄日。 */
    public synchronized Schedule moveScene(MoveRequest req) {
        if (req == null || req.sceneId == null || req.targetDayIndex == null) {
            throw new IllegalArgumentException("sceneId 与 targetDayIndex 不能为空");
        }
        String sceneId = req.sceneId;
        int target = req.targetDayIndex;

        List<DayBin> next = new ArrayList<>();
        for (DayBin b : bins) {
            next.add(b.copy());
        }
        int src = indexOfScene(next, sceneId);
        if (src < 0) {
            throw new IllegalArgumentException("未找到场次：" + sceneId);
        }
        boolean newDay = target == -1 || target == next.size();
        DayBin srcBin = next.get(src);

        if (newDay) {
            srcBin.remove(sceneId);
            DayBin fresh = new DayBin();
            fresh.add(sceneId);
            next.add(fresh);
        } else {
            if (target < 0 || target >= next.size()) {
                throw new IllegalArgumentException("目标拍摄日序号非法：" + target);
            }
            DayBin tgt = next.get(target);
            int pos = req.position == null ? tgt.size()
                    : Math.max(0, Math.min(req.position, tgt.size()));
            if (target == src) {
                srcBin.remove(sceneId);
                srcBin.add(Math.min(pos, srcBin.size()), sceneId);
            } else {
                tgt.add(pos, sceneId);
                srcBin.remove(sceneId);
            }
        }
        next.removeIf(DayBin::isEmpty);

        this.bins = next;
        int movedTo = indexOfScene(next, sceneId);
        return rebuild("已把场次 " + sceneId + " 移到第 " + (movedTo + 1) + " 拍摄日，已重新校验约束");
    }

    /** 应用雨天预案：外景日与其配对内景日互换整日内容。 */
    public synchronized Schedule applyRainSwap(int dayIndex) {
        Schedule cur = this.current;
        if (dayIndex < 0 || dayIndex >= cur.days().size()) {
            throw new IllegalArgumentException("拍摄日序号非法：" + dayIndex);
        }
        var day = cur.days().get(dayIndex);
        RainPlan plan = day.rainPlan();
        if (plan == null) {
            return rebuild("第 " + (dayIndex + 1) + " 日不是外景日，无需雨备调换");
        }
        if (plan.selfCover() || plan.coverDayIndex() == dayIndex) {
            return rebuild("第 " + (dayIndex + 1) + " 日当日已有内景戏可直接顶替，无需调换");
        }
        int coverIndex = plan.coverDayIndex();
        if (coverIndex < 0 || coverIndex >= bins.size()) {
            return rebuild("第 " + (dayIndex + 1) + " 日的雨备配对无效，请重新自动排期");
        }
        List<DayBin> next = new ArrayList<>();
        for (DayBin b : bins) {
            next.add(b.copy());
        }
        List<String> extContent = new ArrayList<>(next.get(dayIndex).sceneIds());
        List<String> coverContent = new ArrayList<>(next.get(coverIndex).sceneIds());
        next.get(dayIndex).replaceWith(coverContent);
        next.get(coverIndex).replaceWith(extContent);

        this.bins = next;
        return rebuild("已应用雨天预案：第 " + (dayIndex + 1) + " 日（外景）与第 "
                + (coverIndex + 1) + " 日（雨备内景）互换当日拍摄内容");
    }

    private Schedule rebuild(String message) {
        Schedule s = layoutEngine.layout(catalog, bins, config);
        Comparison cmp = buildComparison(s, naiveSchedule);
        s = s.withComparison(cmp).withMessage(message);
        this.current = s;
        return s;
    }

    private OptimizeConfig mergeConfig(OptimizeRequest req) {
        OptimizeConfig base = this.config;
        if (req == null) {
            return base;
        }
        LocalDate start = base.startDate();
        if (req.startDate != null && !req.startDate.isBlank()) {
            start = LocalDate.parse(req.startDate.trim());
        }
        double cap = req.dayCapacityHours != null && req.dayCapacityHours > 0
                ? req.dayCapacityHours : base.dayCapacityHours();
        double wT = req.weightTransfer != null ? req.weightTransfer : base.weightTransfer();
        double wA = req.weightActor != null ? req.weightActor : base.weightActor();
        double wB = req.weightBase != null ? req.weightBase : base.weightBase();
        double wR = req.weightRain != null ? req.weightRain : base.weightRain();
        int iters = req.iterations != null && req.iterations > 0 ? req.iterations : base.iterations();
        long seed = req.seed != null ? req.seed : base.seed();
        return new OptimizeConfig(start, cap,
                base.transferCostPerSwitch(), base.baseDayCost(),
                base.rainUncoveredHourCost(), base.rainDistanceCost(), base.rainFarDayCost(),
                wT, wA, wB, wR, iters, seed,
                base.rainWindowDays(), base.childNoNight()).clampWeights();
    }

    private Comparison buildComparison(Schedule currentSchedule, Schedule naive) {
        ActorSpan starNow = findStar(currentSchedule);
        ActorSpan starNaive = naive == null ? null : findStar(naive);
        return new Comparison(
                naive == null ? currentSchedule.score().total() : naive.score().total(),
                currentSchedule.score().total(),
                starNaive == null ? 0 : starNaive.paidDays(),
                starNow == null ? 0 : starNow.paidDays(),
                naive == null ? currentSchedule.metrics().actorCostTotal() : naive.metrics().actorCostTotal(),
                currentSchedule.metrics().actorCostTotal(),
                naive == null ? 0 : naive.metrics().rainUncoveredDays(),
                currentSchedule.metrics().rainUncoveredDays(),
                naive == null ? 0 : naive.metrics().transferCount(),
                currentSchedule.metrics().transferCount());
    }

    private ActorSpan findStar(Schedule s) {
        return s.actorSpans().stream().filter(a -> STAR_ACTOR_ID.equals(a.actorId())).findFirst().orElse(null);
    }

    private static int indexOfScene(List<DayBin> bins, String sceneId) {
        for (int i = 0; i < bins.size(); i++) {
            if (bins.get(i).sceneIds().contains(sceneId)) {
                return i;
            }
        }
        return -1;
    }

    private void logSummary(String tag, Schedule s) {
        var m = s.metrics();
        log.info("[{}] 拍摄日={} 日历日={} 转场={} 夜戏日={} 周转间隔={} 雨备覆盖={}/{} 硬违规={} 预警={} 总分={}",
                tag, m.dayCount(), m.calendarDays(), m.transferCount(), m.nightDayCount(),
                m.turnaroundGapCount(), m.rainCoveredDays(), m.exteriorDayCount(),
                m.errorCount(), m.warningCount(), Math.round(s.score().total()));
        s.actorSpans().stream().limit(6).forEach(a -> log.info("  演员 {}({}) 日酬{} 跨度{}天/工作{}天 成本{} 日期 {}~{}",
                a.name(), a.actorId(), (long) a.dailyRate(), a.paidDays(), a.workDays(),
                (long) a.cost(), a.firstDate(), a.lastDate()));
        s.violations().stream().limit(10).forEach(v -> log.warn("  [{}] {}", v.type(), v.message()));
    }
}
