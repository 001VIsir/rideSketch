package org.ridesketch.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.Place;
import org.ridesketch.domain.Segment;
import org.ridesketch.infrastructure.MapHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;

/** Optional user-hosted routing service. No implicit calls to a public routing API. */
@Service
public class RegionalRouter {
    private final MapHttpClient http;
    private final String base;

    public RegionalRouter(MapHttpClient http, @Value("${app.routing.graphhopper-url}") String base) {
        this.http = http;
        this.base = base.trim();
    }

    public boolean enabled() {
        return !base.isBlank();
    }

    public Segment route(Place from, Place to, boolean walking) {
        if (!enabled()) throw new BusinessException("路线超出内置路网，请配置覆盖目标城市的 GraphHopper 服务");
        if (from.coordinates().equals(to.coordinates())) throw new BusinessException("相邻地点不能相同");
        var uri = UriComponentsBuilder.fromUriString(base).path("/route")
                .queryParam("profile", walking ? "foot" : "bike")
                .queryParam("point", from.lat() + "," + from.lng())
                .queryParam("point", to.lat() + "," + to.lng())
                .queryParam("points_encoded", false).queryParam("instructions", true)
                .queryParam("locale", "zh_CN").build().encode().toUri();
        var result = http.get(uri, "区域路网").path("paths").path(0);
        List<List<Double>> points = new ArrayList<>();
        for (JsonNode coord : result.path("points").path("coordinates")) {
            if (!coord.path(0).isNumber() || !coord.path(1).isNumber())
                throw new BusinessException("区域路网返回无效轨迹");
            var point = new Place("轨迹点", coord.get(0).asDouble(), coord.get(1).asDouble());
            points.add(List.of(point.lng(), point.lat()));
        }
        long meters = Math.round(result.path("distance").asDouble());
        long seconds = Math.round(result.path("time").asLong() / 1000d);
        if (points.size() < 2 || meters <= 0 || seconds <= 0)
            throw new BusinessException(from.name() + " 到 " + to.name() + " 未找到可用路线，请调整地点");
        List<String> instructions = new ArrayList<>();
        for (JsonNode step : result.path("instructions")) {
            String instruction = step.path("text").asText("");
            if (!instruction.isBlank()) instructions.add(instruction);
        }
        return new Segment(points, List.of(), meters, seconds, instructions);
    }
}
