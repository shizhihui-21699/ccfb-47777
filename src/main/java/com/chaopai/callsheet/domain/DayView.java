package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;

/** 看板上的一个拍摄日列。 */
public class DayView {
    public int index;
    public String date;
    public String weekday;
    public List<String> sceneIds = new ArrayList<>();
    public double totalHours;
    public double extHours;
    public double intHours;
    public double childHours;
    public boolean night;
    public boolean rainSwapped;
    public String weatherNote;
    public CallDay call;
}
