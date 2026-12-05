package com.crewcall.model;

/**
 * 拍摄场景（取景地 / 棚）。同一场景的戏尽量排在连续拍摄日，以减少转场。
 *
 * @param rainCover 该场景是否为可作雨天替补的内景（棚内/固定覆盖空间）
 */
public record Location(
        String id,
        String name,
        String zone,
        InOut inOut,
        boolean rainCover,
        String address
) {
}
