package com.crewcall.engine;

import com.crewcall.model.Schedule;

import java.util.List;

/** 优化结果：完整排期视图 + 可继续编辑的拍摄日桶（扁平顺序）。 */
public record OptimizationResult(Schedule schedule, List<DayBin> bins) {
}
