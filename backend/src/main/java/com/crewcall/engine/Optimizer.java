package com.crewcall.engine;

import com.crewcall.model.OptimizeConfig;
import com.crewcall.model.Schedule;
import com.crewcall.model.Scene;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 自动排期优化器（纯 Java、无外部求解器依赖）。
 *
 * <p>问题规模约 290 场 / 16 个场景块 / 100+ 拍摄日，是带硬约束的组合优化。
 * 算法按决策层级分四阶段，与问题结构对齐：
 * <ol>
 *   <li><b>构造</b>（{@link Construction}）：每个拍摄场景一个连续 Block，
 *       首次适应装箱满足日容量与童星工时，高片酬场次优先集中；</li>
 *   <li><b>贪心插入定块序</b>：逐块选择插入位置，每个候选都用
 *       {@link LayoutEngine} 的完整目标函数评估——档期窗口罚分、演员跨度成本、
 *       转场、夜戏周转间隔、雨备配对一并进入决策；</li>
 *   <li><b>块序邻域下降 + 扰动重启</b>：枚举全部相邻块交换 + 随机块移位，
 *       取最优改进；长期局部最优时从全局最优扰动重启；</li>
 *   <li><b>块内场次微调与重装箱抛光</b>：移动/互换只接受不破坏容量与童星
 *       工时的操作，最后逐块两种装箱策略抛光。</li>
 * </ol>
 * 硬约束破坏以 10 亿/条罚分，最终返回全局最优；数据供给充足时默认解零硬违规。
 * 默认预算下本机 2~4 秒完成。
 */
public class Optimizer {

    private static final int BLOCK_DESCENT_STEPS = 25;
    private static final int BLOCK_RESTARTS = 5;
    private static final int RANDOM_BLOCK_NEIGHBORS = 10;
    private static final int SCENE_SAMPLES_PER_ROUND = 6;

    private final LayoutEngine engine = new LayoutEngine();

    public OptimizationResult optimize(Catalog catalog, OptimizeConfig cfg) {
        long t0 = System.currentTimeMillis();
        Random rnd = new Random(cfg.seed());

        // 阶段 0：同场景成块 + 硬约束装箱
        List<Block> packed = Construction.build(catalog, cfg);

        // 阶段 1：贪心插入，直接以完整目标函数选择每个块的最佳位置
        List<Block> greedyOrder = greedyInsertion(packed, catalog, cfg);
        Schedule greedySchedule = engine.layout(catalog, flatten(greedyOrder), cfg);

        List<Block> best = copy(greedyOrder);
        Schedule bestSchedule = greedySchedule;
        double bestScore = bestSchedule.score().total();

        // 阶段 2：块顺序邻域下降（相邻交换全枚举 + 随机移位），含扰动重启
        for (int restart = 0; restart < BLOCK_RESTARTS; restart++) {
            List<Block> cur = restart == 0 ? copy(best) : kickOrder(best, rnd);
            double curScore = engine.layout(catalog, flatten(cur), cfg).score().total();

            for (int step = 0; step < BLOCK_DESCENT_STEPS; step++) {
                Cand neighbor = bestBlockNeighbor(cur, catalog, cfg, rnd);
                if (neighbor == null || neighbor.score() >= curScore - 1e-6) {
                    break; // 本地最优
                }
                cur = neighbor.blocks();
                curScore = neighbor.score();
                if (curScore < bestScore - 1e-6) {
                    best = copy(cur);
                    bestScore = curScore;
                    bestSchedule = engine.layout(catalog, flatten(best), cfg);
                }
            }
        }

        // 阶段 3：块内场次微调（所有移动/互换都保持容量与童星约束）
        List<Block> cur = copy(best);
        double curScore = bestScore;
        int rounds = Math.max(50, cfg.iterations() > 0 ? cfg.iterations() : 250);
        for (int round = 0; round < rounds; round++) {
            Cand bestCand = null;
            for (int sample = 0; sample < SCENE_SAMPLES_PER_ROUND; sample++) {
                List<Block> cand = copy(cur);
                if (!applyFeasibleSceneMove(cand, catalog, cfg, rnd)) {
                    continue;
                }
                compact(cand);
                Schedule sc = engine.layout(catalog, flatten(cand), cfg);
                double score = sc.score().total();
                if (bestCand == null || score < bestCand.score()) {
                    bestCand = new Cand(cand, score, sc);
                }
            }
            if (bestCand != null && bestCand.score() <= curScore + 1e-6) {
                cur = bestCand.blocks();
                curScore = bestCand.score();
                if (curScore < bestScore - 1e-6) {
                    best = copy(cur);
                    bestScore = curScore;
                    bestSchedule = bestCand.schedule();
                }
            }
        }

        // 阶段 4：逐块重装箱抛光（明星优先 / 工时降序），贪心接受更优者
        boolean improved = true;
        int guard = 0;
        while (improved && guard++ < 3) {
            improved = false;
            for (int bi = 0; bi < best.size(); bi++) {
                Block original = best.get(bi);
                for (boolean starPriority : new boolean[]{true, false}) {
                    Block repacked = Construction.repack(original, catalog, cfg, starPriority);
                    List<Block> trial = copy(best);
                    trial.set(bi, repacked);
                    compact(trial);
                    Schedule sc = engine.layout(catalog, flatten(trial), cfg);
                    if (sc.score().total() < bestScore - 1e-6) {
                        best = trial;
                        bestScore = sc.score().total();
                        bestSchedule = sc;
                        improved = true;
                    }
                }
            }
        }

        long millis = System.currentTimeMillis() - t0;
        bestSchedule = bestSchedule.withSolveMillis(millis);
        List<DayBin> bins = new ArrayList<>();
        for (Block b : best) {
            for (DayBin d : b.days()) {
                bins.add(d.copy());
            }
        }
        return new OptimizationResult(bestSchedule, bins);
    }

    private record Cand(List<Block> blocks, double score, Schedule schedule) {
    }

    /** 贪心插入：每轮把一个未放置块放到使全剧目标最优的位置。 */
    private List<Block> greedyInsertion(List<Block> pool, Catalog catalog, OptimizeConfig cfg) {
        List<Block> remaining = new ArrayList<>(pool);
        List<Block> ordered = new ArrayList<>();
        while (!remaining.isEmpty()) {
            Block chosen = null;
            int chosenPos = 0;
            double chosenScore = Double.MAX_VALUE;
            for (Block b : remaining) {
                for (int pos = 0; pos <= ordered.size(); pos++) {
                    List<Block> trial = new ArrayList<>(ordered);
                    trial.add(pos, b); // 块对象在评估中只读，可安全共享
                    double score = engine.layout(catalog, flatten(trial), cfg).score().total();
                    if (score < chosenScore) {
                        chosenScore = score;
                        chosen = b;
                        chosenPos = pos;
                    }
                }
            }
            ordered.add(chosenPos, chosen);
            remaining.remove(chosen);
        }
        return ordered;
    }

    /** 枚举当前顺序的全部相邻交换 + 若干随机移位，返回最优邻居。 */
    private Cand bestBlockNeighbor(List<Block> cur, Catalog catalog, OptimizeConfig cfg, Random rnd) {
        Cand best = null;
        for (int i = 0; i < cur.size() - 1; i++) {
            List<Block> c = copy(cur);
            Collections.swap(c, i, i + 1);
            Schedule sc = engine.layout(catalog, flatten(c), cfg);
            if (best == null || sc.score().total() < best.score()) {
                best = new Cand(c, sc.score().total(), sc);
            }
        }
        for (int k = 0; k < RANDOM_BLOCK_NEIGHBORS; k++) {
            List<Block> c = copy(cur);
            relocateRandom(c, rnd);
            Schedule sc = engine.layout(catalog, flatten(c), cfg);
            if (sc.score().total() < best.score()) {
                best = new Cand(c, sc.score().total(), sc);
            }
        }
        return best;
    }

    /** 从全局最优做随机块扰动（重启起点）。 */
    private List<Block> kickOrder(List<Block> best, Random rnd) {
        List<Block> k = copy(best);
        int ops = 2 + rnd.nextInt(3);
        for (int i = 0; i < ops; i++) {
            if (rnd.nextDouble() < 0.5 && k.size() >= 2) {
                Collections.swap(k, rnd.nextInt(k.size() - 1), rnd.nextInt(k.size() - 1));
            } else {
                relocateRandom(k, rnd);
            }
        }
        return k;
    }

    private void relocateRandom(List<Block> sol, Random rnd) {
        if (sol.size() < 2) {
            return;
        }
        int from = rnd.nextInt(sol.size());
        Block b = sol.remove(from);
        sol.add(rnd.nextInt(sol.size() + 1), b);
    }

    /** 应用一个保持硬约束的块内移动/互换；无法满足约束时返回 false（候选不变）。 */
    private boolean applyFeasibleSceneMove(List<Block> sol, Catalog catalog, OptimizeConfig cfg, Random rnd) {
        List<Block> eligible = sol.stream()
                .filter(b -> b.days().stream().anyMatch(d -> !d.isEmpty()))
                .toList();
        if (eligible.isEmpty()) {
            return false;
        }
        Block b = eligible.get(rnd.nextInt(eligible.size()));
        if (rnd.nextDouble() < 0.35 && b.days().size() >= 2) {
            return feasibleSwap(b, catalog, cfg, rnd);
        }
        return feasibleMove(b, catalog, cfg, rnd);
    }

    private boolean feasibleMove(Block b, Catalog catalog, OptimizeConfig cfg, Random rnd) {
        List<DayBin> nonEmpty = b.days().stream().filter(d -> !d.isEmpty()).toList();
        if (nonEmpty.isEmpty()) {
            return false;
        }
        DayBin from = nonEmpty.get(rnd.nextInt(nonEmpty.size()));
        String sceneId = from.sceneIds().get(rnd.nextInt(from.size()));
        Scene scene = catalog.scene(sceneId);
        for (int attempt = 0; attempt < 8; attempt++) {
            boolean fresh = rnd.nextDouble() < 0.2;
            DayBin target;
            if (fresh) {
                target = new DayBin();
            } else {
                target = b.days().get(rnd.nextInt(b.days().size()));
                if (target == from) {
                    continue;
                }
            }
            if (Construction.canAddScene(target, scene, catalog, cfg)) {
                from.remove(sceneId);
                target.add(sceneId);
                if (fresh) {
                    b.days().add(target);
                }
                return true;
            }
        }
        return false;
    }

    private boolean feasibleSwap(Block b, Catalog catalog, OptimizeConfig cfg, Random rnd) {
        List<DayBin> nonEmpty = b.days().stream().filter(d -> !d.isEmpty()).toList();
        if (nonEmpty.size() < 2) {
            return false;
        }
        DayBin a = nonEmpty.get(rnd.nextInt(nonEmpty.size()));
        DayBin c = nonEmpty.get(rnd.nextInt(nonEmpty.size()));
        if (a == c) {
            return false;
        }
        String idA = a.sceneIds().get(rnd.nextInt(a.size()));
        String idC = c.sceneIds().get(rnd.nextInt(c.size()));
        Scene sA = catalog.scene(idA);
        Scene sC = catalog.scene(idC);
        a.remove(idA);
        c.remove(idC);
        if (Construction.canAddScene(a, sC, catalog, cfg) && Construction.canAddScene(c, sA, catalog, cfg)) {
            a.add(idC);
            c.add(idA);
            return true;
        }
        // 不可行则回滚（候选副本随后被丢弃，回滚仅为保持语义整洁）
        a.add(idA);
        c.add(idC);
        return false;
    }

    /** 删除空日桶与空块（移动后可能产生）。 */
    static void compact(List<Block> sol) {
        for (Block b : sol) {
            b.days().removeIf(DayBin::isEmpty);
        }
        sol.removeIf(b -> b.days().isEmpty());
    }

    static List<DayBin> flatten(List<Block> blocks) {
        List<DayBin> flat = new ArrayList<>();
        for (Block b : blocks) {
            flat.addAll(b.days());
        }
        return flat;
    }

    static List<Block> copy(List<Block> blocks) {
        List<Block> r = new ArrayList<>();
        for (Block b : blocks) {
            r.add(b.copy());
        }
        return r;
    }

    /** 仅供日志：把方案转成可读的块序列。 */
    public static String describe(List<Block> sol, Catalog catalog) {
        StringBuilder sb = new StringBuilder();
        for (Block b : sol) {
            String locName = catalog.location(b.locationId()).name();
            sb.append(locName).append('[').append(b.days().size()).append("d] ");
        }
        return sb.toString();
    }
}
