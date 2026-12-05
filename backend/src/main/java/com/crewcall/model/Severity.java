package com.crewcall.model;

/** 问题严重级别：ERROR 为硬约束破坏（优化器必须消除），WARN 为可接受但需人工确认。 */
public enum Severity {
    ERROR,
    WARN
}
