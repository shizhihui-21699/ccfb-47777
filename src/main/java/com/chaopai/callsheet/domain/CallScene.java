package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;

/** 通告单中的一行场次时间安排。 */
public class CallScene {
    public String sceneId;
    public int no;
    public String title;
    public String locationName;
    public String inOut;
    public String dayNight;
    public String start;
    public String end;
    public double hours;
    public List<String> actorNames = new ArrayList<>();
}
