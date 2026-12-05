package com.crewcall.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个“场景块”：同一拍摄场景（取景地/棚）的连续若干拍摄日。
 * 块内所有场次都属于该 location，因此块内连拍天然省转场；
 * 优化主要决定块的全局顺序、块内日序与场次装箱。
 */
public class Block {

    private final String locationId;
    private final List<DayBin> days;

    public Block(String locationId, List<DayBin> days) {
        this.locationId = locationId;
        this.days = days;
    }

    public String locationId() {
        return locationId;
    }

    public List<DayBin> days() {
        return days;
    }

    public Block copy() {
        List<DayBin> copied = new ArrayList<>();
        for (DayBin d : days) {
            copied.add(d.copy());
        }
        return new Block(locationId, copied);
    }

    public List<DayBin> flattenDays() {
        return days;
    }
}
