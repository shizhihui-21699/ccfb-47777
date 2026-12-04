package com.chaopai.callsheet.domain;

/** 拍摄场景（取景地 / 棚景）。exterior=true 为外景，false 为内景。 */
public class Location {
    public String id;
    public String name;
    public boolean exterior;
    public int idx;

    public Location() {}

    public Location(String id, String name, boolean exterior, int idx) {
        this.id = id;
        this.name = name;
        this.exterior = exterior;
        this.idx = idx;
    }

    public String kindLabel() {
        return exterior ? "外景" : "内景";
    }
}
