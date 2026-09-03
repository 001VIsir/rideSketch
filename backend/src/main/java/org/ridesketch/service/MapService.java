package org.ridesketch.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.Place;
import org.ridesketch.infrastructure.MapHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.*;

@Service
public class MapService {
    // Selected WGS84 access points keep the Beijing example usable with a browser-only token.
    private static final Map<String, String> BEIJING = Map.ofEntries(
            Map.entry("天安门", "116.3913,39.9065"), Map.entry("北海公园", "116.3860,39.9258"),
            Map.entry("颐和园", "116.275798,39.996719"), Map.entry("奥林匹克公园", "116.386756,40.000386"),
            Map.entry("南锣鼓巷", "116.396830,39.932149"), Map.entry("北京站", "116.420954,39.903599"),
            Map.entry("什刹海", "116.390065,39.935953"), Map.entry("鼓楼大街", "116.387918,39.947544"),
            Map.entry("复兴门", "116.350511,39.905948"), Map.entry("西单", "116.368204,39.905739"),
            Map.entry("北京西站", "116.315106,39.893541"), Map.entry("王府井", "116.405279,39.906950"),
            Map.entry("北京大学东门", "116.309726,39.990781"), Map.entry("中关村", "116.310379,39.982657"));
    private final MapHttpClient http;
    private final ObjectMapper json;
    private final String base;
    private final String token;

    public MapService(MapHttpClient http, ObjectMapper json,
                      @Value("${app.tianditu.base-url}") String base,
                      @Value("${app.tianditu.server-token}") String token) {
        this.http = http;
        this.json = json;
        this.base = base;
        this.token = token.trim();
    }

    public boolean enabled() {
        return !token.isBlank();
    }

    private JsonNode query(String path, String type, Map<String, Object> args) {
        if (!enabled()) throw new BusinessException("请配置天地图服务端密钥 TIANDITU_SERVER_TK，或直接点击地图选点");
        var uri = UriComponentsBuilder.fromUriString(base).path(path);
        try {
            if (type != null) uri.queryParam("type", type);
            uri.queryParam(type == null ? "ds" : "postStr", json.writeValueAsString(args));
            uri.queryParam("tk", token);
        } catch (JsonProcessingException ex) {
            throw new BusinessException("地点参数格式有误");
        }
        JsonNode data = http.get(uri.build().encode().toUri(), "天地图");
        JsonNode status = data.path("status");
        String code = status.isObject() ? status.path("infocode").asText() : status.asText("");
        if (data.has("error") || (!code.isBlank() && !Set.of("0", "1000").contains(code))) {
            throw new BusinessException("天地图未能完成查询，请检查地点、服务端授权和调用额度");
        }
        return data;
    }

    private static String keyword(String address, String city) {
        if (address == null || address.isBlank() || address.length() > 120 || (city != null && city.length() > 60))
            throw new BusinessException("请输入有效的地点名称");
        String text = address.trim();
        if (city == null || city.isBlank() || text.startsWith(city.replaceFirst("市$", ""))) return text;
        return city.trim() + text;
    }

    public List<Map<String, Object>> geocode(String address, String city) {
        String text = keyword(address, city);
        if (!enabled()) {
            String name = BEIJING.containsKey(text) ? text : text.replaceFirst("^北京市?", "");
            String location = BEIJING.get(name);
            if (location != null) return List.of(Map.of("formattedAddress", text, "location", location,
                    "city", "北京市", "province", "北京市", "district", "", "source", "offline"));
        }
        JsonNode data = query("/geocoder", null, Map.of("keyWord", text));
        JsonNode loc = data.path("location");
        if (!loc.hasNonNull("lon") || !loc.hasNonNull("lat")) return List.of();
        Place point = Place.parse(text, loc.get("lon").asText() + "," + loc.get("lat").asText());
        return List.of(Map.of("formattedAddress", text, "location", point.coordinates(),
                "city", loc.path("city").asText(city == null ? "" : city),
                "province", loc.path("province").asText(), "district", loc.path("district").asText()));
    }

    public Map<String, Object> regeo(String location) {
        var place = Place.parse("选点", location);
        JsonNode result = query("/geocoder", "geocode",
                Map.of("lon", place.lng(), "lat", place.lat(), "ver", 1)).path("result");
        if (!result.isObject()) throw new BusinessException("天地图未找到此位置的地址");
        JsonNode ac = result.path("addressComponent");
        return Map.of("formattedAddress", result.path("formatted_address").asText(),
                "province", ac.path("province").asText(), "city", ac.path("city").asText(),
                "district", ac.path("county").asText(ac.path("district").asText()));
    }

    public List<Map<String, Object>> search(String keyword, String city) {
        var data = query("/v2/search", "query", Map.of(
                "keyWord", keyword(keyword, city), "level", 12, "mapBound", "73,3,136,54",
                "queryType", 1, "start", 0, "count", 10));
        List<Map<String, Object>> places = new ArrayList<>();
        for (JsonNode poi : data.path("pois")) {
            String name = poi.path("name").asText("");
            String location = poi.path("lonlat").asText("");
            if (name.isBlank() || location.isBlank()) continue;
            places.add(Map.of("name", name, "location", Place.parse(name, location).coordinates(),
                    "address", poi.path("address").asText(), "city", poi.path("city").asText(),
                    "province", poi.path("province").asText(), "district", poi.path("county").asText(),
                    "type", poi.path("poiType").asText()));
        }
        return places;
    }
}
