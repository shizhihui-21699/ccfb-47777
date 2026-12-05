package com.crewcall.model;

/** 日戏 / 夜戏。 */
public enum TimeOfDay {
    DAY("日戏"),
    NIGHT("夜戏");

    private final String label;

    TimeOfDay(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
