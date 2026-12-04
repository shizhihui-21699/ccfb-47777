package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;

/** 一个拍摄日（通告日）。sceneIds 为当天场次条的有序排列。 */
public class DayPlan {
    public List<String> sceneIds = new ArrayList<>();
    /** 该日是否经历过“模拟下雨”替换 */
    public boolean rainSwapped;
    public String weatherNote;

    public DayPlan() {}

    public DayPlan(List<String> sceneIds) {
        this.sceneIds = sceneIds;
    }

    public DayPlan copy() {
        DayPlan d = new DayPlan();
        d.sceneIds = new ArrayList<>(sceneIds);
        d.rainSwapped = rainSwapped;
        d.weatherNote = weatherNote;
        return d;
    }
}
