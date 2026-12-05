package com.crewcall.web.dto;

/** 自动排期请求；所有字段可空，空则沿用默认/当前配置。 */
public class OptimizeRequest {
    /** ISO 日期，如 2026-03-02。 */
    public String startDate;
    public Double dayCapacityHours;
    public Double weightTransfer;
    public Double weightActor;
    public Double weightBase;
    public Double weightRain;
    public Integer iterations;
    public Long seed;
}
