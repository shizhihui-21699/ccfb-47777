package com.chaopai.callsheet.seed;

import com.chaopai.callsheet.domain.Actor;
import com.chaopai.callsheet.domain.Location;
import com.chaopai.callsheet.domain.Scene;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 确定性演示数据集：一部 360 场的都市悬疑剧《潮起滨江》。
 *
 * 选角不是全场随机，而是按“演员故事线 ↔ 场景地弧光”分配核心阵容：
 * 每位高片酬主演集中在若干地点（弧光）里，排期引擎把这些地点块相邻排列时，
 * 就能把他从进组到杀青的档期压到很短；若为了场景集中把所有地点按剧本/地理
 * 顺序摊开，明星档期就会拉长——这正是页面上三种取舍策略要展示的权衡。
 * 固定随机种子，每次启动生成完全相同的剧本拆解。
 */
public final class SeedData {

    public static final long SEED = 20261205L;

    private SeedData() {}

    public static List<Actor> actors() {
        // 日酬单位：元/天。主演按进组到杀青的跨天档期计费，片酬越高权重越大。
        return List.of(
                new Actor("a01", "陆衍", "领衔主演·男一", 180_000, false, 0, 90, 0),
                new Actor("a02", "苏晚", "领衔主演·女一", 150_000, false, 0, 90, 1),
                new Actor("a03", "周牧", "主演·男二", 70_000, false, 0, 60, 2),
                new Actor("a04", "林岚", "主演·女二", 55_000, false, 0, 60, 3),
                new Actor("a05", "陈敬山", "主演·老戏骨", 40_000, false, 0, 75, 4),
                new Actor("a06", "赵琪", "配角", 26_000, false, 0, 45, 5),
                new Actor("a07", "孙磊", "配角", 22_000, false, 0, 45, 6),
                new Actor("a08", "何秀兰", "配角", 16_000, false, 0, 45, 7),
                new Actor("a09", "郑凯", "配角", 14_000, false, 0, 40, 8),
                new Actor("a10", "唐糖", "配角", 12_000, false, 0, 40, 9),
                new Actor("a11", "陆念", "童星", 12_000, true, 8.0, 60, 10),
                new Actor("a12", "小豆", "童星", 9_000, true, 7.0, 60, 11),
                new Actor("a13", "老周", "特约", 8_000, false, 0, 30, 12),
                new Actor("a14", "阿明", "特约", 6_000, false, 0, 30, 13),
                new Actor("a15", "王姐", "特约", 5_000, false, 0, 30, 14),
                new Actor("a16", "方律师", "配角", 10_000, false, 0, 40, 15)
        );
    }

    public static List<Location> locations() {
        return List.of(
                new Location("L01", "沈氏集团总部·总裁办公室", false, 0),
                new Location("L02", "沈家老宅·正厅", false, 1),
                new Location("L03", "市第一医院·走廊病房", false, 2),
                new Location("L04", "旧城茶馆·内堂", false, 3),
                new Location("L05", "滨江公安分局·审讯室", false, 4),
                new Location("L06", "江城大学·阶梯教室", false, 5),
                new Location("L07", "滨江公寓·客厅", false, 6),
                new Location("L08", "废弃仓库·内景", false, 7),
                new Location("L09", "锦江酒店·宴会厅", false, 8),
                new Location("L10", "市博物馆·展厅", false, 9),
                new Location("L11", "沈家厨房·餐厅", false, 10),
                new Location("L12", "电视台·演播室", false, 11),
                new Location("L13", "滨江路·夜景步道", true, 12),
                new Location("L14", "老城巷弄·青石板街", true, 13),
                new Location("L15", "江边码头·货场", true, 14),
                new Location("L16", "江城大学·操场", true, 15),
                new Location("L17", "市第一医院·正门广场", true, 16),
                new Location("L18", "商业步行街", true, 17),
                new Location("L19", "山间公路·弯道", true, 18),
                new Location("L20", "火车站·站前广场", true, 19)
        );
    }

    private static final String[] ACTIONS = {
            "对峙", "重逢", "争吵", "密谋", "追逐", "告白", "调查取证", "深夜谈话",
            "告别", "发现线索", "谈判", "救援", "回忆闪回", "争执", "跟踪", "对峙摊牌",
            "庆功", "审讯", "托付", "雨中奔跑", "秘密交接", "误会解除", "生日家宴",
            "车祸后", "庭审前", "验收工地", "直播风波", "父女和解", "兄弟反目"
    };

    /**
     * 演员故事线弧光：每个演员集中出现的场景地及在该地的出场概率。
     * 未列入的地点只以小概率客串，保证剧本生活感但不稀释档期压缩的效果。
     */
    private record Arc(double prob, String[] locations) {}

    private static final Map<String, Arc> ACTOR_ARC = Map.ofEntries(
            Map.entry("a01", new Arc(0.66, new String[]{"L01", "L02", "L07", "L09", "L13", "L19", "L20"})),
            Map.entry("a02", new Arc(0.62, new String[]{"L02", "L04", "L07", "L10", "L14", "L18", "L20"})),
            Map.entry("a03", new Arc(0.58, new String[]{"L03", "L05", "L08", "L15", "L17"})),
            Map.entry("a04", new Arc(0.55, new String[]{"L03", "L06", "L16", "L17"})),
            Map.entry("a05", new Arc(0.50, new String[]{"L01", "L02", "L09", "L11"})),
            Map.entry("a06", new Arc(0.46, new String[]{"L04", "L10", "L12", "L18"})),
            Map.entry("a07", new Arc(0.48, new String[]{"L05", "L08", "L15", "L19"})),
            Map.entry("a08", new Arc(0.44, new String[]{"L02", "L11", "L03"})),
            Map.entry("a09", new Arc(0.42, new String[]{"L05", "L08", "L15", "L19"})),
            Map.entry("a10", new Arc(0.45, new String[]{"L06", "L12", "L16", "L18"})),
            Map.entry("a11", new Arc(0.40, new String[]{"L02", "L07", "L11", "L16", "L20"})),
            Map.entry("a12", new Arc(0.38, new String[]{"L06", "L11", "L14", "L16"})),
            Map.entry("a13", new Arc(0.40, new String[]{"L04", "L08", "L15"})),
            Map.entry("a14", new Arc(0.38, new String[]{"L05", "L08", "L15"})),
            Map.entry("a15", new Arc(0.36, new String[]{"L09", "L12", "L18"})),
            Map.entry("a16", new Arc(0.42, new String[]{"L01", "L09", "L20"}))
    );

    /** 每个地点的“默认核心阵容”，用于保证每场至少 2 人且选角贴合。 */
    private static final Map<String, String[]> LOC_CORE = Map.ofEntries(
            Map.entry("L01", new String[]{"a01", "a16", "a05", "a06"}),
            Map.entry("L02", new String[]{"a01", "a02", "a05", "a08", "a11"}),
            Map.entry("L03", new String[]{"a03", "a04", "a11", "a08"}),
            Map.entry("L04", new String[]{"a02", "a06", "a13"}),
            Map.entry("L05", new String[]{"a07", "a09", "a14", "a03"}),
            Map.entry("L06", new String[]{"a10", "a12", "a04"}),
            Map.entry("L07", new String[]{"a01", "a02", "a11"}),
            Map.entry("L08", new String[]{"a07", "a09", "a14", "a13"}),
            Map.entry("L09", new String[]{"a01", "a02", "a05", "a16", "a15"}),
            Map.entry("L10", new String[]{"a02", "a03", "a06", "a10"}),
            Map.entry("L11", new String[]{"a05", "a08", "a11", "a12"}),
            Map.entry("L12", new String[]{"a10", "a06", "a15"}),
            Map.entry("L13", new String[]{"a01", "a02", "a03"}),
            Map.entry("L14", new String[]{"a02", "a10", "a12"}),
            Map.entry("L15", new String[]{"a07", "a09", "a14", "a13"}),
            Map.entry("L16", new String[]{"a10", "a12", "a11", "a04"}),
            Map.entry("L17", new String[]{"a03", "a04", "a11"}),
            Map.entry("L18", new String[]{"a02", "a10", "a06", "a15"}),
            Map.entry("L19", new String[]{"a01", "a07", "a09"}),
            Map.entry("L20", new String[]{"a01", "a02", "a11", "a16"})
    );

    public static List<Scene> scenes() {
        Random rnd = new Random(SEED);
        List<Location> locs = locations();
        List<Actor> actorList = actors();

        // 1) 生成剧本顺序里的“场景地 run”：每个地点先保证至少出现一段，
        //    之后按随机长度续 run，直到凑满 360 场。剧本本身在地点间反复切。
        List<String> scriptLocRun = new ArrayList<>();
        for (Location l : locs) {
            int runLen = 2 + rnd.nextInt(3); // 每个地点开局 2-4 场
            for (int k = 0; k < runLen; k++) scriptLocRun.add(l.id);
        }
        while (scriptLocRun.size() < 360) {
            String lid = locs.get(rnd.nextInt(locs.size())).id;
            int runLen = 1 + rnd.nextInt(4);
            for (int k = 0; k < runLen && scriptLocRun.size() < 360; k++) {
                scriptLocRun.add(lid);
            }
        }
        while (scriptLocRun.size() > 360) scriptLocRun.remove(scriptLocRun.size() - 1);

        List<Scene> scenes = new ArrayList<>(360);
        for (int i = 0; i < 360; i++) {
            int no = i + 1;
            String lid = scriptLocRun.get(i);
            Location loc = byId(locs, lid);

            // 日/夜：滨江路夜景步道以夜戏为主；其余按内外景给不同夜戏比例
            double nightProb = "L13".equals(lid) ? 0.85 : (loc.exterior ? 0.34 : 0.24);
            boolean night = rnd.nextDouble() < nightProb;

            // 工时：多数为短场（0.4-1.6h 净拍摄），约 10% 是重头场（合计 1.6-3.6h）
            double hours = 0.4 + rnd.nextDouble() * 1.2;
            if (rnd.nextDouble() < 0.10) {
                hours += 1.2 + rnd.nextDouble() * 1.8;
            }
            hours = Math.round(hours * 2.0) / 2.0;
            hours = Math.max(0.5, Math.min(4.0, hours));

            List<String> cast = pickCast(rnd, lid, actorList);

            String action = ACTIONS[rnd.nextInt(ACTIONS.length)];
            String first = actorName(actorList, cast.get(0));
            String second = cast.size() > 1 ? actorName(actorList, cast.get(1)) : "";
            String title = second.isEmpty()
                    ? first + "·" + action
                    : first + "与" + second + "·" + action;

            scenes.add(new Scene(
                    String.format("s%03d", no), no, title, lid,
                    loc.exterior, night, hours, cast, i));
        }
        return scenes;
    }

    private static List<String> pickCast(Random rnd, String locationId, List<Actor> actors) {
        List<String> cast = new ArrayList<>();
        for (Actor a : actors) {
            Arc arc = ACTOR_ARC.get(a.id);
            double p;
            if (arc != null && contains(arc.locations(), locationId)) {
                p = arc.prob();
            } else {
                // 非弧光地点：少量客串/串场
                p = a.child ? 0.03 : 0.06;
            }
            if (rnd.nextDouble() < p) cast.add(a.id);
        }
        // 保证至少两名出场演员：优先从该地点核心阵容补
        if (cast.size() < 2) {
            List<String> core = List.of(LOC_CORE.getOrDefault(locationId, new String[0]));
            for (String aid : core) {
                if (!cast.contains(aid)) cast.add(aid);
                if (cast.size() >= 2) break;
            }
        }
        if (cast.size() < 2) {
            List<Actor> shuffled = new ArrayList<>(actors);
            java.util.Collections.shuffle(shuffled, rnd);
            for (Actor a : shuffled) {
                if (!cast.contains(a.id)) cast.add(a.id);
                if (cast.size() >= 2) break;
            }
        }
        // 每场最多 6 人，避免单场工时约束失真
        if (cast.size() > 6) cast = new ArrayList<>(cast.subList(0, 6));
        return cast;
    }

    private static boolean contains(String[] arr, String v) {
        for (String s : arr) if (s.equals(v)) return true;
        return false;
    }

    private static Location byId(List<Location> locs, String id) {
        for (Location l : locs) if (l.id.equals(id)) return l;
        throw new IllegalStateException("unknown location " + id);
    }

    private static String actorName(List<Actor> actors, String id) {
        for (Actor a : actors) if (a.id.equals(id)) return a.name;
        return id;
    }
}
