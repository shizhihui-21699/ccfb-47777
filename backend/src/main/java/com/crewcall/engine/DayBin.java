package com.crewcall.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 一个拍摄日桶：包含当天要拍的场次 id（有序，即通告单上的拍摄顺序）。
 * 排期问题的核心决策就是把全部场次划分进若干 DayBin 并排序这些桶。
 */
public class DayBin {

    private final List<String> sceneIds;

    public DayBin() {
        this.sceneIds = new ArrayList<>();
    }

    public DayBin(List<String> sceneIds) {
        this.sceneIds = new ArrayList<>(sceneIds);
    }

    public DayBin copy() {
        return new DayBin(sceneIds);
    }

    public List<String> sceneIds() {
        return sceneIds;
    }

    public int size() {
        return sceneIds.size();
    }

    public boolean isEmpty() {
        return sceneIds.isEmpty();
    }

    public void add(String sceneId) {
        sceneIds.add(sceneId);
    }

    public void add(int index, String sceneId) {
        sceneIds.add(Math.max(0, Math.min(index, sceneIds.size())), sceneId);
    }

    public boolean remove(String sceneId) {
        return sceneIds.remove(sceneId);
    }

    public void replaceWith(List<String> other) {
        sceneIds.clear();
        sceneIds.addAll(other);
    }

    @Override
    public String toString() {
        return "DayBin" + sceneIds;
    }
}
