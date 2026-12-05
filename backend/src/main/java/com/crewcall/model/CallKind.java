package com.crewcall.model;

/** 拍摄日呼叫班次：早班（正常 daylight  schedule）/ 晚班（含夜戏，下午集合）。 */
public enum CallKind {
    EARLY("早班"),
    LATE("晚班");

    private final String label;

    CallKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
