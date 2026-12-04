package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;

/** 通告单中一个拍摄日的完整 call sheet 信息。 */
public class CallDay {
    public int dayIndex;
    public String date;
    public String weekday;
    /** 剧组集合 call time（HH:mm，跨天加“次日”） */
    public String crewCall;
    public String crewWrap;
    public boolean lateCall;
    public String lateReason;
    public List<CallScene> scenes = new ArrayList<>();
    public List<ActorCall> actorCalls = new ArrayList<>();
    public List<String> notes = new ArrayList<>();
}
