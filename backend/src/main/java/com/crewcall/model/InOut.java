package com.crewcall.model;

/** 场景内外景。 */
public enum InOut {
    INTERIOR("内景"),
    EXTERIOR("外景");

    private final String label;

    InOut(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
