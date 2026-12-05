package com.crewcall.web.dto;

/** 拖拽移动场次请求。targetDayIndex=-1 表示在末尾新建拍摄日。 */
public class MoveRequest {
    public String sceneId;
    public Integer targetDayIndex;
    /** 插入到目标日场次序列的位置（可空，默认追加）。 */
    public Integer position;
}
