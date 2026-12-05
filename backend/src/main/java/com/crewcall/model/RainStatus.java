package com.crewcall.model;

/** 雨天替补配对状态。 */
public enum RainStatus {
    /** 找到工时足够的未来内景日（或当日内景自补）。 */
    COVERED("已落实雨备"),
    /** 找到替补但工时不足。 */
    PARTIAL("雨备工时不足"),
    /** 没有可配对的内景日。 */
    UNCOVERED("无雨备");

    private final String label;

    RainStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
