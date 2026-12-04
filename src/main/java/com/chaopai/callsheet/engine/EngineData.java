package com.chaopai.callsheet.engine;

import com.chaopai.callsheet.domain.Actor;
import com.chaopai.callsheet.domain.Config;
import com.chaopai.callsheet.domain.DayPlan;
import com.chaopai.callsheet.domain.Location;
import com.chaopai.callsheet.domain.Scene;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** 引擎所需的只读数据索引。 */
public class EngineData {
    public final List<Actor> actors;
    public final Map<String, Actor> actorById = new HashMap<>();
    public final List<Location> locations;
    public final Map<String, Location> locById = new HashMap<>();
    public final List<Scene> scenes;
    public final Map<String, Scene> sceneById = new HashMap<>();

    public EngineData(List<Actor> actors, List<Location> locations, List<Scene> scenes) {
        this.actors = actors;
        this.locations = locations;
        this.scenes = scenes;
        for (Actor a : actors) actorById.put(a.id, a);
        for (Location l : locations) locById.put(l.id, l);
        for (Scene s : scenes) sceneById.put(s.id, s);
    }

    public double childLimit(Actor a, Config cfg) {
        return a.childMaxHours > 0 ? a.childMaxHours : cfg.childMaxHours;
    }
}
