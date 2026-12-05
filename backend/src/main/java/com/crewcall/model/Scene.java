package com.crewcall.model;

import java.util.List;

/**
 * 剧本中的一场戏（场次条）。全片约 290 场。
 *
 * @param scriptNo   剧本场号（剧本顺序，与拍摄顺序无关——排期正是要重排它）
 * @param title      场次内容简述
 * @param locationId 所属拍摄场景
 * @param hours      预估拍摄工时（用于日容量与童星工时核算）
 * @param pages      剧本页数（参考）
 * @param castIds    出场演员 id
 * @param rainCover  是否属于可雨天替补的内景戏
 * @param note       制作备注（可空）
 */
public record Scene(
        String id,
        int scriptNo,
        String title,
        String locationId,
        InOut inOut,
        TimeOfDay timeOfDay,
        double hours,
        int pages,
        List<String> castIds,
        boolean rainCover,
        String note
) {
}
