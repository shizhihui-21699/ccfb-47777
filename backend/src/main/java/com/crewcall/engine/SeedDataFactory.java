package com.crewcall.engine;

import com.crewcall.model.Actor;
import com.crewcall.model.ActorType;
import com.crewcall.model.InOut;
import com.crewcall.model.Location;
import com.crewcall.model.Scene;
import com.crewcall.model.TimeOfDay;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 内置示例剧本《雾港追光》数据工厂。
 *
 * <p>用固定随机种子确定性生成：16 个拍摄场景、24 名演员（含 2 名童星、
 * 1 名日酬 12 万且档期窗口紧张的男主）、290 场戏。数据分布刻意构造了
 * 排期冲突：男主横跨 7 个场景块、医院线演员有硬档期窗口、童星集中在学校、
 * 滨江/停车场等夜戏块、大量外景需要棚内雨备——所有难点都在数据里可复现。
 */
public final class SeedDataFactory {

    public static final String TITLE = "《雾港追光》";
    private static final long SEED = 20261206L;

    private SeedDataFactory() {
    }

    /** 每个场景块的生成规格：日戏/夜戏数量、常规演员（按概率出场）、重点演员（出场概率）、场次内容素材。 */
    private record LocSpec(String id, int dayN, int nightN,
                           List<String> regulars, Map<String, Double> stars, List<String> beats) {
    }

    public static Catalog create() {
        Random rnd = new Random(SEED);

        List<Actor> actors = buildActors();
        Map<String, Actor> actorMap = new LinkedHashMap<>();
        for (Actor a : actors) {
            actorMap.put(a.id(), a);
        }

        List<Location> locations = buildLocations();
        Map<String, Location> locMap = new LinkedHashMap<>();
        for (Location l : locations) {
            locMap.put(l.id(), l);
        }

        List<LocSpec> specs = buildSpecs();
        List<Scene> generated = new ArrayList<>();
        int seq = 1;
        for (LocSpec spec : specs) {
            Location loc = locMap.get(spec.id());
            int total = spec.dayN() + spec.nightN();
            for (int k = 0; k < total; k++) {
                boolean night = k >= spec.dayN();
                TimeOfDay tod = night ? TimeOfDay.NIGHT : TimeOfDay.DAY;

                List<String> cast = pickCast(spec, night, actorMap, rnd);
                double hours = Math.round((1.5 + rnd.nextDouble() * 2.9) * 10.0) / 10.0;
                int pages = Math.max(1, (int) Math.round(hours / 1.1));
                String beat = spec.beats().get(rnd.nextInt(spec.beats().size()));
                String title = beat;
                String note = buildNote(tod, cast, actorMap, loc);
                boolean rainCover = loc.rainCover() && loc.inOut() == InOut.INTERIOR;

                generated.add(new Scene(
                        String.format("S%03d", seq++),
                        0, // 剧本场号稍后按剧本顺序置换赋值
                        title,
                        spec.id(),
                        loc.inOut(),
                        tod,
                        hours,
                        pages,
                        List.copyOf(cast),
                        rainCover,
                        note
                ));
            }
        }

        // 剧本场号：按一个独立的确定性置换分配，模拟剧本顺序与拍摄分组不一致。
        List<Integer> perm = new ArrayList<>();
        for (int i = 0; i < generated.size(); i++) {
            perm.add(i);
        }
        Random scriptRnd = new Random(SEED ^ 0x9E3779B9L);
        java.util.Collections.shuffle(perm, scriptRnd);
        List<Scene> scenes = new ArrayList<>(generated.size());
        for (int scriptNo = 1; scriptNo <= generated.size(); scriptNo++) {
            Scene s = generated.get(perm.get(scriptNo - 1));
            scenes.add(new Scene(s.id(), scriptNo, s.title(), s.locationId(), s.inOut(),
                    s.timeOfDay(), s.hours(), s.pages(), s.castIds(), s.rainCover(), s.note()));
        }
        // 按剧本场号排序返回，贴近剧本台账顺序。
        scenes.sort((a, b) -> Integer.compare(a.scriptNo(), b.scriptNo()));

        return new Catalog(TITLE, actors, locations, scenes);
    }

    private static List<Actor> buildActors() {
        List<Actor> a = new ArrayList<>();
        // —— 高片酬主演：日酬即“档期压缩”的权重；男主合约窗口到 5 月中（相对全周期仍很紧）——
        a.add(new Actor("A01", "陆沉", "男主角·刑警", ActorType.ADULT, 120_000, null,
                LocalDate.of(2026, 3, 2), LocalDate.of(2026, 5, 15)));
        a.add(new Actor("A02", "苏晚", "女主角·急诊医生", ActorType.ADULT, 85_000, null,
                LocalDate.of(2026, 3, 2), LocalDate.of(2026, 7, 15)));
        // —— 中生代配角（档期基本覆盖全周期）——
        a.add(new Actor("A03", "沈伯", "沈家老宅主人", ActorType.ADULT, 35_000, null, null, null));
        a.add(new Actor("A04", "林峥", "刑警队长", ActorType.ADULT, 28_000, null,
                LocalDate.of(2026, 3, 2), LocalDate.of(2026, 7, 15)));
        a.add(new Actor("A05", "周敏", "医院主治医生", ActorType.ADULT, 22_000, null,
                LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 31))); // 硬档期窗口：只在 3 月
        a.add(new Actor("A06", "陈律师", "沈家代理律师", ActorType.ADULT, 18_000, null, null, null));
        a.add(new Actor("A11", "钱总", "地产商人", ActorType.ADULT, 15_000, null, null, null));
        a.add(new Actor("A09", "麦姐", "咖啡馆老板", ActorType.ADULT, 12_000, null, null, null));
        a.add(new Actor("A10", "赵磊", "涉案混混", ActorType.ADULT, 8_000, null, null, null));
        a.add(new Actor("A20", "阿坤", "嫌疑人", ActorType.ADULT, 6_000, null, null, null));
        a.add(new Actor("A12", "小吴", "年轻警员", ActorType.ADULT, 6_000, null, null, null));
        // —— 童星：每日拍摄时长硬上限（9 岁 6h，12 岁 8h），且种子数据只排日戏 ——
        a.add(new Actor("A07", "小豆", "童星·苏晚之子(9岁)", ActorType.CHILD, 9_000, 6.0, null, null));
        a.add(new Actor("A08", "朵朵", "童星·学生(12岁)", ActorType.CHILD, 7_000, 8.0, null, null));
        // —— 其他配角/特约 ——
        a.add(new Actor("A21", "外婆", "苏晚母亲", ActorType.ADULT, 4_500, null, null, null));
        a.add(new Actor("A13", "张护士", "急诊护士", ActorType.ADULT, 4_000, null, null, null));
        a.add(new Actor("A14", "王老师", "小学班主任", ActorType.ADULT, 5_000, null, null, null));
        a.add(new Actor("A15", "福伯", "老宅管家", ActorType.ADULT, 5_000, null, null, null));
        a.add(new Actor("A19", "小刘", "警员", ActorType.ADULT, 3_500, null, null, null));
        a.add(new Actor("A16", "老郑", "收费站员", ActorType.ADULT, 3_000, null, null, null));
        a.add(new Actor("A17", "老陈", "码头船工", ActorType.ADULT, 3_000, null, null, null));
        a.add(new Actor("A22", "交警", "执勤交警", ActorType.ADULT, 3_000, null, null, null));
        a.add(new Actor("A23", "小周", "高铁乘务员", ActorType.ADULT, 3_000, null, null, null));
        a.add(new Actor("A18", "许记者", "社会新闻记者", ActorType.ADULT, 2_500, null, null, null));
        a.add(new Actor("A24", "阿贵", "集市小贩/群头", ActorType.ADULT, 2_500, null, null, null));
        return a;
    }

    private static List<Location> buildLocations() {
        List<Location> l = new ArrayList<>();
        l.add(new Location("L01", "明清街·古街外景", "横店基地", InOut.EXTERIOR, false, "横店影视城明清街区块"));
        l.add(new Location("L02", "江南水乡·河道码头", "横店基地", InOut.EXTERIOR, false, "横店水乡码头"));
        l.add(new Location("L03", "七号棚·警局指挥中心", "横店基地", InOut.INTERIOR, true, "横店七号摄影棚"));
        l.add(new Location("L04", "八号棚·苏晚公寓", "横店基地", InOut.INTERIOR, true, "横店八号摄影棚"));
        l.add(new Location("L05", "九号棚·医院病房走廊", "横店基地", InOut.INTERIOR, true, "横店九号摄影棚"));
        l.add(new Location("L06", "市第一医院·门诊大楼门口", "江城市区", InOut.EXTERIOR, false, "江城市第一医院正门"));
        l.add(new Location("L07", "滨江步道·夜景带", "滨江新区", InOut.EXTERIOR, false, "滨江大道观景平台"));
        l.add(new Location("L08", "中环写字楼·办公区", "江城市区", InOut.INTERIOR, true, "中环国际大厦 22F"));
        l.add(new Location("L09", "地下停车场·B2", "江城市区", InOut.INTERIOR, true, "中环国际大厦 B2 车库"));
        l.add(new Location("L10", "实验小学·教室", "江城市区", InOut.INTERIOR, true, "江城实验小学三年级教室"));
        l.add(new Location("L11", "实验小学·操场", "江城市区", InOut.EXTERIOR, false, "江城实验小学操场"));
        l.add(new Location("L12", "老街咖啡馆", "江城市区", InOut.INTERIOR, true, "槐树街 17 号"));
        l.add(new Location("L13", "城郊公路·收费站", "城郊", InOut.EXTERIOR, false, "G320 城郊收费站"));
        l.add(new Location("L14", "沈家老宅·内厅", "城郊古镇", InOut.INTERIOR, true, "古镇沈家老宅"));
        l.add(new Location("L15", "沈家老宅·庭院", "城郊古镇", InOut.EXTERIOR, false, "古镇沈家老宅庭院"));
        l.add(new Location("L16", "高铁站·候车大厅", "江城市区", InOut.INTERIOR, true, "江城站候车大厅"));
        return l;
    }

    private static List<LocSpec> buildSpecs() {
        List<LocSpec> s = new ArrayList<>();
        s.add(new LocSpec("L01", 22, 12,
                List.of("A24", "A12"),
                Map.of("A01", 0.78, "A04", 0.45, "A10", 0.4, "A19", 0.3),
                List.of("古街跟踪", "街头盘问", "集市对峙", "胡同狂奔", "证人指认", "布控埋伏", "雨夜追凶", "古街收网", "小贩传话", "跟踪失窃")));
        s.add(new LocSpec("L02", 14, 6,
                List.of("A17", "A24"),
                Map.of("A20", 0.6, "A10", 0.35),
                List.of("码头交易", "船工证词", "河道追逐", "集装箱追查", "夜渡接头", "水乡埋伏")));
        s.add(new LocSpec("L03", 24, 6,
                List.of("A12", "A19"),
                Map.of("A01", 0.68, "A04", 0.7, "A06", 0.25),
                List.of("案情分析会", "调阅监控", "审讯嫌疑人", "部署抓捕", "走廊争执", "深夜研判", "线索拼合", "汇报案情")));
        s.add(new LocSpec("L04", 18, 8,
                List.of("A21"),
                Map.of("A02", 0.8, "A07", 0.62, "A08", 0.25),
                List.of("母子早餐", "深夜回家", "辅导作业", "接孩子放学", "公寓谈心", "发现旧物", "夜读病历", "外婆唠叨")));
        s.add(new LocSpec("L05", 18, 4,
                List.of("A13"),
                Map.of("A02", 0.75, "A05", 0.72),
                List.of("急诊抢救", "病房查房", "医生办公室", "护士站交接", "深夜会诊", "病人家属", "走廊奔忙", "病历疑点")));
        s.add(new LocSpec("L06", 10, 0,
                List.of("A13", "A22"),
                Map.of("A02", 0.7, "A05", 0.6),
                List.of("门诊外接诊", "医院门口争执", "救护车抵达", "家属等候", "出院送别")));
        s.add(new LocSpec("L07", 0, 18,
                List.of("A19"),
                Map.of("A01", 0.85, "A20", 0.6, "A02", 0.3),
                List.of("滨江夜遇", "步道追逐", "江边对峙", "夜景取证", "暗中跟踪", "夜谈线索", "码头远景", "熄灯前的约定")));
        s.add(new LocSpec("L08", 16, 2,
                List.of("A18"),
                Map.of("A04", 0.5, "A06", 0.55, "A11", 0.6),
                List.of("写字楼调查", "办公室对峙", "调取合同", "记者暗访", "深夜加班", "电梯偶遇")));
        s.add(new LocSpec("L09", 4, 12,
                List.of(),
                Map.of("A01", 0.75, "A04", 0.55, "A10", 0.5, "A20", 0.45),
                List.of("车库接头", "停车场伏击", "车内取证", "黑暗追踪", "车灯对峙", "地下追逐", "货物交接")));
        s.add(new LocSpec("L10", 14, 0,
                List.of("A14"),
                Map.of("A07", 0.9, "A08", 0.8, "A02", 0.35, "A21", 0.3),
                List.of("课堂朗读", "教室课间", "老师家访", "考试发卷", "手工课", "家长会", "课间游戏", "默写课文")));
        s.add(new LocSpec("L11", 12, 0,
                List.of("A14", "A24"),
                Map.of("A07", 0.85, "A08", 0.85, "A02", 0.3),
                List.of("操场跑步", "体育课", "跳绳比赛", "操场谈话", "放学集合", "升旗仪式", "篮球赛", "跳远测试")));
        s.add(new LocSpec("L12", 12, 4,
                List.of("A09"),
                Map.of("A01", 0.55, "A02", 0.6, "A07", 0.25),
                List.of("咖啡馆密谈", "麦姐证词", "交换线索", "窗边观察", "午后咖啡", "夜间打烊", "孩子的画")));
        s.add(new LocSpec("L13", 5, 7,
                List.of("A16", "A22"),
                Map.of("A01", 0.75, "A10", 0.55),
                List.of("收费站盘查", "公路追逐", "车辆拦截", "夜路追踪", "收费亭取证", "路障设卡")));
        s.add(new LocSpec("L14", 12, 8,
                List.of("A15"),
                Map.of("A02", 0.6, "A03", 0.8, "A11", 0.4, "A06", 0.4),
                List.of("老宅开门", "厅堂对峙", "翻找旧箱", "家规揭晓", "深夜密谈", "管家引路", "遗嘱风波", "烛影摇红")));
        s.add(new LocSpec("L15", 6, 6,
                List.of("A15"),
                Map.of("A01", 0.75, "A02", 0.65, "A03", 0.7),
                List.of("庭院初见", "古井线索", "庭院对峙", "雨夜庭院", "真相大白", "终局收网", "晨光告别")));
        s.add(new LocSpec("L16", 10, 0,
                List.of("A23"),
                Map.of("A06", 0.45, "A11", 0.45, "A18", 0.5, "A02", 0.4),
                List.of("高铁站送别", "候车大厅追踪", "检票口对峙", "列车进站", "远行", "记者围访")));
        return s;
    }

    private static List<String> pickCast(LocSpec spec, boolean night, Map<String, Actor> actorMap, Random rnd) {
        List<String> cast = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String rid : spec.regulars()) {
            if (rnd.nextDouble() < 0.55 && seen.add(rid)) {
                cast.add(rid);
            }
        }
        // 重点演员按 id 排序后抽取：Map.of 不保证迭代顺序，排序保证跨 JVM 生成结果完全确定。
        List<Map.Entry<String, Double>> starEntries = new ArrayList<>(spec.stars().entrySet());
        starEntries.sort(java.util.Comparator.comparing(Map.Entry::getKey));
        for (Map.Entry<String, Double> e : starEntries) {
            if (rnd.nextDouble() < e.getValue() && seen.add(e.getKey())) {
                cast.add(e.getKey());
            }
        }
        // 合规：童星不排夜戏（种子数据层面保证，且在兜底之后再检查一次）。
        if (night) {
            cast.removeIf(id -> {
                Actor ac = actorMap.get(id);
                return ac != null && ac.isChild();
            });
        }
        if (cast.isEmpty()) {
            // 兜底只选成人演员，绝不能为夜戏补进童星。
            String fallback = firstAdult(spec.regulars(), actorMap);
            if (fallback == null) {
                fallback = firstAdult(spec.stars().keySet(), actorMap);
            }
            if (fallback != null) {
                cast.add(fallback);
            }
        }
        if (night) {
            cast.removeIf(id -> {
                Actor ac = actorMap.get(id);
                return ac != null && ac.isChild();
            });
        }
        if (cast.isEmpty()) {
            // 理论不可达：所有含夜戏的规格都配置了成人演员。
            cast.add("A01");
        }
        // 单场演员规模控制在 1..5 人（多余的去重保留）。
        return new ArrayList<>(cast.subList(0, Math.min(5, cast.size())));
    }

    private static String firstAdult(java.util.Collection<String> ids, Map<String, Actor> actorMap) {
        for (String id : ids) {
            Actor a = actorMap.get(id);
            if (a != null && !a.isChild()) {
                return id;
            }
        }
        return null;
    }

    private static String buildNote(TimeOfDay tod, List<String> cast, Map<String, Actor> actorMap, Location loc) {
        List<String> tags = new ArrayList<>();
        if (tod == TimeOfDay.NIGHT) {
            tags.add("夜戏需灯光/发电车");
        }
        boolean child = cast.stream().map(actorMap::get).anyMatch(Actor::isChild);
        if (child) {
            tags.add("含童星，按工时上限排期");
        }
        if (loc.inOut() == InOut.EXTERIOR) {
            tags.add("外景，需雨天替补预案");
        }
        if (loc.rainCover()) {
            tags.add("可作雨备内景");
        }
        return tags.isEmpty() ? null : String.join("；", tags);
    }
}
