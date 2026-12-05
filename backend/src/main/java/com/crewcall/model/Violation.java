package com.crewcall.model;

import java.util.List;

/** 一条校验问题。dayIndex 为拍摄日序号（从 0 开始，不含休整日），可空（全剧级）。 */
public record Violation(
        ViolationType type,
        Severity severity,
        Integer dayIndex,
        String message,
        List<String> sceneIds
) {
    public static Violation error(ViolationType type, Integer dayIndex, String message, List<String> sceneIds) {
        return new Violation(type, Severity.ERROR, dayIndex, message, sceneIds == null ? List.of() : sceneIds);
    }

    public static Violation warn(ViolationType type, Integer dayIndex, String message, List<String> sceneIds) {
        return new Violation(type, Severity.WARN, dayIndex, message, sceneIds == null ? List.of() : sceneIds);
    }
}
