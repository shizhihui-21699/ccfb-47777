package com.crewcall.engine;

import com.crewcall.model.Actor;
import com.crewcall.model.Location;
import com.crewcall.model.OptimizeConfig;
import com.crewcall.model.Scene;
import com.crewcall.model.TimeOfDay;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 初始排法构造。
 *
 * <p>结构性决策：<b>每个拍摄场景（Location）生成一个连续 Block</b>，
 * 块内用首次适应装箱把场次分进拍摄日，并保证日容量与童星工时硬约束。
 * 装箱顺序把“出场演员最高日酬”的场次排在前面，使高片酬演员的戏
 * 集中在该场景块最前面的若干拍摄日——这是压缩主演档期的第一个杠杆。
 * 块内日序把纯日戏日排在含夜戏日之前，减少夜戏→早班的周转间隔。
 */
public final class Construction {

    private Construction() {
    }

    /** 优化器的初始解：按台账场景顺序建块，块内明星优先装箱。 */
    public static List<Block> build(Catalog catalog, OptimizeConfig cfg) {
        List<Block> blocks = new ArrayList<>();
        for (Location loc : catalog.locations()) {
            List<Scene> scenes = new ArrayList<>(catalog.scenesOfLocation(loc.id()));
            scenes.sort(Comparator
                    .comparingDouble((Scene s) -> maxActorRate(s, catalog)).reversed()
                    .thenComparing(Scene::hours, Comparator.reverseOrder()));
            List<DayBin> bins = pack(scenes, catalog, cfg);
            orderDayNight(bins, catalog);
            blocks.add(new Block(loc.id(), bins));
        }
        return blocks;
    }

    /** 传统朴素排法（对比基线）：同场景成块、按场次工时降序装箱，不做明星集中与块顺序优化。 */
    public static List<DayBin> naiveBins(Catalog catalog, OptimizeConfig cfg) {
        List<DayBin> all = new ArrayList<>();
        for (Location loc : catalog.locations()) {
            List<Scene> scenes = new ArrayList<>(catalog.scenesOfLocation(loc.id()));
            scenes.sort(Comparator.comparingDouble(Scene::hours).reversed());
            List<DayBin> bins = pack(scenes, catalog, cfg);
            orderDayNight(bins, catalog);
            all.addAll(bins);
        }
        return all;
    }

    /** 对一个块的现有场次重新装箱（抛光算子）。starPriority=true 时高片酬场次优先。 */
    public static Block repack(Block block, Catalog catalog, OptimizeConfig cfg, boolean starPriority) {
        List<Scene> scenes = new ArrayList<>();
        for (DayBin bin : block.days()) {
            for (String sid : bin.sceneIds()) {
                Scene s = catalog.scene(sid);
                if (s != null) {
                    scenes.add(s);
                }
            }
        }
        if (starPriority) {
            scenes.sort(Comparator
                    .comparingDouble((Scene s) -> maxActorRate(s, catalog)).reversed()
                    .thenComparing(Scene::hours, Comparator.reverseOrder()));
        } else {
            scenes.sort(Comparator.comparingDouble(Scene::hours).reversed());
        }
        List<DayBin> bins = pack(scenes, catalog, cfg);
        orderDayNight(bins, catalog);
        return new Block(block.locationId(), bins);
    }

    /** 首次适应装箱；容量与童星日工时为硬约束。 */
    private static List<DayBin> pack(List<Scene> ordered, Catalog catalog, OptimizeConfig cfg) {        List<DayBin> bins = new ArrayList<>();
        for (Scene s : ordered) {
            boolean placed = false;
            for (DayBin bin : bins) {
                if (canAdd(bin, s, catalog, cfg)) {
                    bin.add(s.id());
                    placed = true;
                    break;
                }
            }
            if (!placed) {
                DayBin bin = new DayBin();
                bin.add(s.id());
                bins.add(bin);
            }
        }
        return bins;
    }

    /** 判断把 scene 加入 bin 是否满足日容量与童星工时硬约束（供邻域移动保持可行性）。 */
    public static boolean canAddScene(DayBin bin, Scene scene, Catalog catalog, OptimizeConfig cfg) {
        return canAdd(bin, scene, catalog, cfg);
    }

    private static boolean canAdd(DayBin bin, Scene scene, Catalog catalog, OptimizeConfig cfg) {
        double hours = binHours(bin, catalog) + scene.hours();
        if (hours > cfg.dayCapacityHours() + 1e-6) {
            return false;
        }
        for (String aid : scene.castIds()) {
            Actor a = catalog.actor(aid);
            if (a != null && a.isChild() && a.childCapHours() != null) {
                double used = childHoursInBin(bin, aid, catalog);
                double add = scene.castIds().contains(aid) ? scene.hours() : 0;
                if (used + add > a.childCapHours() + 1e-6) {
                    return false;
                }
            }
        }
        return true;
    }

    private static double binHours(DayBin bin, Catalog catalog) {
        double sum = 0;
        for (String sid : bin.sceneIds()) {
            Scene s = catalog.scene(sid);
            if (s != null) {
                sum += s.hours();
            }
        }
        return sum;
    }

    private static double childHoursInBin(DayBin bin, String actorId, Catalog catalog) {
        double sum = 0;
        for (String sid : bin.sceneIds()) {
            Scene s = catalog.scene(sid);
            if (s != null && s.castIds().contains(actorId)) {
                sum += s.hours();
            }
        }
        return sum;
    }

    private static void orderDayNight(List<DayBin> bins, Catalog catalog) {
        // 稳定排序：不含夜戏的日桶在前，含夜戏的在后。
        bins.sort(Comparator.comparingInt(b -> hasNight(b, catalog) ? 1 : 0));
    }

    static boolean hasNight(DayBin bin, Catalog catalog) {
        for (String sid : bin.sceneIds()) {
            Scene s = catalog.scene(sid);
            if (s != null && s.timeOfDay() == TimeOfDay.NIGHT) {
                return true;
            }
        }
        return false;
    }

    static double maxActorRate(Scene s, Catalog catalog) {
        double max = 0;
        for (String aid : s.castIds()) {
            Actor a = catalog.actor(aid);
            if (a != null) {
                max = Math.max(max, a.dailyRate());
            }
        }
        return max;
    }
}
