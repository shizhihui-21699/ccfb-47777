package com.crewcall.web.dto;

import com.crewcall.model.Actor;
import com.crewcall.model.Location;
import com.crewcall.model.OptimizeConfig;
import com.crewcall.model.Scene;

import java.time.LocalDate;
import java.util.List;

/** 项目基础数据：剧本场次、场景、演员与当前排期配置。 */
public record ProjectView(
        String title,
        LocalDate startDate,
        OptimizeConfig config,
        List<Actor> actors,
        List<Location> locations,
        List<Scene> scenes
) {
}
