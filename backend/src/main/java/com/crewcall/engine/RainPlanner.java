package com.crewcall.engine;

import com.crewcall.model.RainStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 雨天替补配对器。
 *
 * <p>制作上可操作的口径：每个含外景的拍摄日需要一个<b>未来的</b>（或当日的）
 * 雨备内景日，雨备内景工时尽量 ≥ 外景工时；一个内景日只能作为一个外景日的
 * 预案（启用即整日互换）。配对质量直接决定雨天预案是否好用：<b>工时充足优先，
 * 其次就近</b>。算法：当日自补 → 外景日按时间顺序就近贪心（先选工时足够者）
 * → 对配对做两两交换的局部优化。块顺序层面的“超窗距离”成本由
 * {@link LayoutEngine} 的目标函数负责，驱动优化器把内外景块交错排列，
 * 本配对器只负责在给定顺序下给出最优配对。
 */
public final class RainPlanner {

    /** 配对输入：某拍摄日的三类工时。 */
    public record Demand(int index, double extHours, double coverHours) {
    }

    /** 配对结果（coverIndex=-1 表示无候选）。 */
    public record Assignment(int extIndex, int coverIndex, RainStatus status, boolean selfCover, int distance) {
    }

    public List<Assignment> assign(List<Demand> days,
                                   double deficitCostPerHour,
                                   double distanceCost) {
        int n = days.size();
        Map<Integer, Demand> byIndex = new HashMap<>();
        for (Demand d : days) {
            byIndex.put(d.index(), d);
        }
        boolean[] usedCover = new boolean[n];
        Map<Integer, Integer> coverOfExt = new HashMap<>();
        Map<Integer, Boolean> selfFlag = new HashMap<>();

        // 1) 当日自带足够内景：直接自补。
        for (Demand d : days) {
            if (d.extHours() > 1e-6 && d.coverHours() >= d.extHours() - 1e-6) {
                coverOfExt.put(d.index(), d.index());
                selfFlag.put(d.index(), true);
                usedCover[d.index()] = true;
            }
        }

        // 2) 其余外景日按时间顺序贪心：先在“工时足够”的未来内景日中就近选；
        //    没有足够者时，在所有候选中选缺口/距离综合成本最低者（PARTIAL）。
        List<Demand> extDemands = new ArrayList<>();
        for (Demand d : days) {
            if (d.extHours() > 1e-6 && !coverOfExt.containsKey(d.index())) {
                extDemands.add(d);
            }
        }
        extDemands.sort(Comparator.comparingInt(Demand::index));
        for (Demand ext : extDemands) {
            Demand bestEnough = null;
            double bestEnoughDist = Double.MAX_VALUE;
            Demand bestAny = null;
            double bestAnyCost = Double.MAX_VALUE;
            for (Demand c : days) {
                if (usedCover[c.index()] || c.coverHours() <= 1e-6) {
                    continue;
                }
                if (c.index() < ext.index()) {
                    continue; // 雨备必须是尚未拍摄的未来日（或当日）
                }
                int dist = c.index() - ext.index();
                if (c.coverHours() >= ext.extHours() - 1e-6) {
                    if (dist < bestEnoughDist) {
                        bestEnoughDist = dist;
                        bestEnough = c;
                    }
                } else {
                    double cost = deficit(ext, c) * deficitCostPerHour + dist * distanceCost;
                    if (cost < bestAnyCost) {
                        bestAnyCost = cost;
                        bestAny = c;
                    }
                }
            }
            Demand chosen = bestEnough != null ? bestEnough : bestAny;
            if (chosen != null) {
                coverOfExt.put(ext.index(), chosen.index());
                selfFlag.put(ext.index(), false);
                usedCover[chosen.index()] = true;
            } else {
                coverOfExt.put(ext.index(), -1);
                selfFlag.put(ext.index(), false);
            }
        }

        // 3) 两两交换优化：以“缺口重罚 + 距离”为成本，在保持未来约束下降低总成本。
        List<Integer> matchedExt = new ArrayList<>(coverOfExt.keySet());
        for (int pass = 0; pass < 4; pass++) {
            boolean changed = false;
            for (int i = 0; i < matchedExt.size(); i++) {
                for (int j = i + 1; j < matchedExt.size(); j++) {
                    int e1 = matchedExt.get(i);
                    int e2 = matchedExt.get(j);
                    int c1 = coverOfExt.get(e1);
                    int c2 = coverOfExt.get(e2);
                    if (c1 < 0 || c2 < 0 || c1 == e1 || c2 == e2) {
                        continue; // 自补/未匹配不参与交换
                    }
                    Demand de1 = byIndex.get(e1), de2 = byIndex.get(e2);
                    Demand dc1 = byIndex.get(c1), dc2 = byIndex.get(c2);
                    double oldCost = pairCost(de1, dc1, deficitCostPerHour, distanceCost)
                            + pairCost(de2, dc2, deficitCostPerHour, distanceCost);
                    if (c2 < e1 || c1 < e2) {
                        continue; // 交换后必须仍满足未来约束
                    }
                    double newCost = pairCost(de1, dc2, deficitCostPerHour, distanceCost)
                            + pairCost(de2, dc1, deficitCostPerHour, distanceCost);
                    if (newCost < oldCost - 1e-6) {
                        coverOfExt.put(e1, c2);
                        coverOfExt.put(e2, c1);
                        changed = true;
                    }
                }
            }
            if (!changed) {
                break;
            }
        }

        // 4) 组装结果并按外景日序号排序。
        List<Assignment> assignments = new ArrayList<>();
        List<Integer> extIndices = new ArrayList<>(coverOfExt.keySet());
        extIndices.sort(Integer::compare);
        for (int e : extIndices) {
            int c = coverOfExt.get(e);
            boolean self = selfFlag.getOrDefault(e, false) && c == e;
            if (c < 0) {
                assignments.add(new Assignment(e, -1, RainStatus.UNCOVERED, false, -1));
                continue;
            }
            Demand ext = byIndex.get(e);
            Demand cover = byIndex.get(c);
            RainStatus status = cover.coverHours() >= ext.extHours() - 1e-6
                    ? RainStatus.COVERED : RainStatus.PARTIAL;
            assignments.add(new Assignment(e, c, status, self, c - e));
        }
        return assignments;
    }

    private static double deficit(Demand ext, Demand cover) {
        return Math.max(0, ext.extHours() - cover.coverHours());
    }

    /** 配对成本：工时缺口重罚（保证充足优先），距离次要。 */
    private static double pairCost(Demand ext, Demand cover,
                                  double deficitCostPerHour, double distanceCost) {
        int dist = cover.index() - ext.index();
        return deficit(ext, cover) * deficitCostPerHour + dist * distanceCost;
    }
}
