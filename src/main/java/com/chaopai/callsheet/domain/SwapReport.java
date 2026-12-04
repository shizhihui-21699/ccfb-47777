package com.chaopai.callsheet.domain;

import java.util.ArrayList;
import java.util.List;

/** 雨天演练替换报告。 */
public class SwapReport {
    public int dayIndex;
    public String date;
    public List<String> movedExt = new ArrayList<>();
    public List<String> movedBackup = new ArrayList<>();
    public String summary;
}
