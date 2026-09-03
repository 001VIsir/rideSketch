package org.ridesketch.controller;

import lombok.RequiredArgsConstructor;
import org.ridesketch.common.Result;
import org.springframework.beans.factory.annotation.Value;
import org.ridesketch.service.MapService;
import org.ridesketch.service.RegionalRouter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v2/map")
@RequiredArgsConstructor
public class MapController {

    private final MapService mapService;

    private final RegionalRouter regional;
    @Value("${app.tianditu.web-token}")
    private String webToken;

    @GetMapping("/client")
    public Result<Map<String, Object>> client() {
        return Result.ok(Map.of("webToken", webToken.trim(), "geocoding", mapService.enabled(),
                "regionalRouting", regional.enabled()));
    }

    @GetMapping("/geocode")
    public Result<List<Map<String, Object>>> geocode(@RequestParam String address, @RequestParam(required = false) String city) {
        return Result.ok(mapService.geocode(address, city));
    }

    @GetMapping("/regeo")
    public Result<Map<String, Object>> regeo(@RequestParam String location) {
        return Result.ok(mapService.regeo(location));
    }

    @GetMapping("/search")
    public Result<List<Map<String, Object>>> search(@RequestParam String keyword, @RequestParam(required = false) String city) {
        return Result.ok(mapService.search(keyword, city));
    }
}
