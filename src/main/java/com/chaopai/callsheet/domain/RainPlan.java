package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;

/** 外景日与雨天替补内景的配对预案。 */
public class RainPlan {
    public int dayIndex;
    public String date;
    public List<String> extSceneIds = new ArrayList<>();
    public List<Integer> extNos = new ArrayList<>();
    public double extHours;
    public List<String> backupSceneIds = new ArrayList<>();
    public List<Integer> backupNos = new ArrayList<>();
    public List<Integer> backupDayIndexes = new ArrayList<>();
    public double backupHours;
    public boolean feasible;
    public double gapHours;
}
