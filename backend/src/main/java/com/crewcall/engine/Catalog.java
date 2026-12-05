package com.crewcall.engine;

import com.crewcall.model.Actor;
import com.crewcall.model.Location;
import com.crewcall.model.Scene;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 剧组项目的不可变基础数据：演员、场景、剧本场次。 */
public class Catalog {

    private final String title;
    private final List<Actor> actors;
    private final List<Location> locations;
    private final List<Scene> scenes;

    private final Map<String, Actor> actorsById = new LinkedHashMap<>();
    private final Map<String, Location> locationsById = new LinkedHashMap<>();
    private final Map<String, Scene> scenesById = new LinkedHashMap<>();
    private final Map<String, List<Scene>> scenesByLocation = new LinkedHashMap<>();

    public Catalog(String title, List<Actor> actors, List<Location> locations, List<Scene> scenes) {
        this.title = title;
        this.actors = List.copyOf(actors);
        this.locations = List.copyOf(locations);
        this.scenes = List.copyOf(scenes);
        for (Actor a : actors) {
            actorsById.put(a.id(), a);
        }
        for (Location l : locations) {
            locationsById.put(l.id(), l);
            scenesByLocation.put(l.id(), new ArrayList<>());
        }
        for (Scene s : scenes) {
            scenesById.put(s.id(), s);
            scenesByLocation.computeIfAbsent(s.locationId(), k -> new ArrayList<>()).add(s);
        }
    }

    public String title() {
        return title;
    }

    public List<Actor> actors() {
        return actors;
    }

    public List<Location> locations() {
        return locations;
    }

    public List<Scene> scenes() {
        return scenes;
    }

    public Actor actor(String id) {
        return actorsById.get(id);
    }

    public Location location(String id) {
        return locationsById.get(id);
    }

    public Scene scene(String id) {
        return scenesById.get(id);
    }

    public Map<String, Scene> scenesById() {
        return scenesById;
    }

    public Map<String, Actor> actorsById() {
        return actorsById;
    }

    public Map<String, Location> locationsById() {
        return locationsById;
    }

    public List<Scene> scenesOfLocation(String locationId) {
        return scenesByLocation.getOrDefault(locationId, List.of());
    }
}
