package org.ridesketch.service;

import lombok.RequiredArgsConstructor;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.*;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class RouteService {
    private final RegionalRouter regional;
    private final OfflineRouter offline;

    public Map<String, Object> riding(String origin, String destination) {
        return plan(origin, destination, null, "riding");
    }

    public Map<String, Object> walking(String origin, String destination) {
        return plan(origin, destination, null, "walking");
    }

    public Map<String, Object> plan(String origin, String destination, String waypoints, String mode) {
        List<Place> stops = new ArrayList<>();
        stops.add(Place.parse("起点", origin));
        if (waypoints != null && !waypoints.isBlank()) {
            for (String coordinate : waypoints.split(";", -1)) stops.add(Place.parse("途经点", coordinate));
        }
        stops.add(Place.parse("终点", destination));
        Roadbook book = build("路线", "tianditu", mode == null ? "riding" : mode, stops);
        return Map.of("path", book.path(), "pointCount", book.path().size(), "mode", book.mode(),
                "distanceMeters", book.distanceMeters(), "durationSeconds", book.durationSeconds(),
                "legs", book.legs(), "waypoints", waypoints == null ? "" : waypoints);
    }

    public Roadbook build(String title, String provider, String mode, List<Place> stops) {
        if (stops.size() < 2 || stops.size() > 10) throw new BusinessException("请选择 2–10 个地点");
        if (!Set.of("riding", "walking").contains(mode)) throw new BusinessException("仅支持骑行和步行");
        boolean walking = "walking".equals(mode);
        if ("westlake".equals(provider) && !stops.stream().allMatch(offline::westLake))
            throw new BusinessException("选点超出西湖离线地图范围，请切换天地图");
        boolean local = offline.covers(stops);
        List<Segment> segments = new ArrayList<>();
        for (int i = 1; i < stops.size(); i++) {
            Place from = stops.get(i - 1), to = stops.get(i);
            segments.add(local ? offline.route(from, to, walking) : regional.route(from, to, walking));
        }
        return assemble(title, provider, mode, stops, segments, local, null);
    }

    static Roadbook assemble(String title, String provider, String mode, List<Place> stops, List<Segment> segments,
                             boolean local, Roadbook.Art art) {
        List<List<Double>> path = new ArrayList<>();
        List<Roadbook.Leg> legs = new ArrayList<>();
        List<Double> elevations = new ArrayList<>();
        long distance = 0, seconds = 0;
        for (Segment segment : segments) {
            int skip = !path.isEmpty() && path.get(path.size() - 1).equals(segment.path().get(0)) ? 1 : 0;
            int start = path.size() - skip;
            path.addAll(segment.path().subList(skip, segment.path().size()));
            if (local) elevations.addAll(segment.elevations().subList(skip, segment.elevations().size()));
            distance += segment.distanceMeters();
            seconds += segment.durationSeconds();
            legs.add(new Roadbook.Leg(start, path.size() - 1, segment.distanceMeters(),
                    segment.durationSeconds(), segment.directions()));
        }
        if (path.size() > 50000) throw new BusinessException("路线过长，请拆成多份路书");
        double ascent = 0;
        for (int i = 1; i < elevations.size(); i++) ascent += Math.max(0, elevations.get(i) - elevations.get(i - 1));
        return new Roadbook(title, provider, mode, stops, distance, seconds,
                local ? (int)Math.round(ascent) : null, path, legs, elevations, art);
    }
}
