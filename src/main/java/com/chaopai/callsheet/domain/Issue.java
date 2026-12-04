package com.chaopai.callsheet.domain;

/** 约束/规则体检条目。level: OK / WARN / ERROR / INFO。 */
public class Issue {
    public String level;
    public String code;
    public String message;

    public Issue() {}

    public Issue(String level, String code, String message) {
        this.level = level;
        this.code = code;
        this.message = message;
    }
}
