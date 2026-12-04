package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * 一场戏（剧本场次）。
 * no 为剧本场号（即剧本顺序）；hours 为预计净拍摄工时；
 * exterior 标识内外景；night 标识日戏/夜戏；actorIds 为出场演员。
 */
public class Scene {
    public String id;
    /** 剧本场号，从 1 开始 */
    public int no;
    /** 剧情/调度简述，用于场次条与详情 */
    public String title;
    public String locationId;
    public boolean exterior;
    public boolean night;
    public double hours;
    public List<String> actorIds = new ArrayList<>();
    public int idx;

    public Scene() {}

    public Scene(String id, int no, String title, String locationId, boolean exterior,
                 boolean night, double hours, List<String> actorIds, int idx) {
        this.id = id;
        this.no = no;
        this.title = title;
        this.locationId = locationId;
        this.exterior = exterior;
        this.night = night;
        this.hours = hours;
        this.actorIds = actorIds;
        this.idx = idx;
    }

    public String lightLabel() {
        return night ? "夜戏" : "日戏";
    }

    public String inOutLabel() {
        return exterior ? "外" : "内";
    }
}
