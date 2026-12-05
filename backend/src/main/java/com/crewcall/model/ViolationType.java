package com.crewcall.model;

/** 排期校验问题类型。 */
public enum ViolationType {
    /** 当日总拍摄工时超过日容量。 */
    CAPACITY("日容量超限"),
    /** 童星当日拍摄时长超过法定/约定上限。 */
    CHILD_HOURS("童星工时超限"),
    /** 童星被排入夜戏（种子数据不产生，手动拖拽可能产生）。 */
    CHILD_NIGHT("童星夜戏"),
    /** 演员档期窗口（可用日期）被突破。 */
    ACTOR_WINDOW("演员档期冲突"),
    /** 外景日没有足够的雨天替补内景。 */
    RAIN_UNCOVERED("雨天替补缺失"),
    /** 雨备配对距离过远（可操作但不优）。 */
    RAIN_FAR("雨备距离过远"),
    /** 拖拽后场次与拍摄日主场景不一致。 */
    LOCATION_MISMATCH("场景不一致"),
    /** 场次丢失或重复。 */
    INCOMPLETE("场次分配不完整"),
    /** 夜戏后次日早班周转不足（布局层会自动插休整，理论上不出现）。 */
    NIGHT_TURNAROUND("夜戏周转不足");

    private final String label;

    ViolationType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
