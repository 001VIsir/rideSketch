package org.ridesketch.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ridesketch.common.Result;
import org.ridesketch.dto.PatternRequest;
import org.ridesketch.dto.RoutePlanRequest;
import org.ridesketch.service.PatternService;
import org.ridesketch.service.RouteService;
import org.ridesketch.service.ArtPlanner;
import org.ridesketch.domain.Roadbook;
import org.ridesketch.dto.ArtRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v2/routes")
@RequiredArgsConstructor
public class RouteController {

    private final RouteService routeService;
    private final ArtPlanner art;

    @PostMapping("/pattern/ride")
    public Result<Roadbook> ride(@Valid @RequestBody ArtRequest req) {
        return Result.ok(art.plan(req));
    }

    private final PatternService patternService;

    @GetMapping("/riding")
    public Result<Map<String, Object>> riding(@RequestParam String origin, @RequestParam String destination) {
        return Result.ok(routeService.riding(origin, destination));
    }

    @GetMapping("/walking")
    public Result<Map<String, Object>> walking(@RequestParam String origin, @RequestParam String destination) {
        return Result.ok(routeService.walking(origin, destination));
    }

    @PostMapping("/plan")
    public Result<Map<String, Object>> plan(@Valid @RequestBody RoutePlanRequest req) {
        return Result.ok(routeService.plan(req.origin(), req.destination(), req.waypoints(), req.mode()));
    }

    @GetMapping("/patterns")
    public Result<List<Map<String, Object>>> patterns() {
        return Result.ok(patternService.listTemplates());
    }

    @PostMapping("/pattern")
    public Result<Map<String, Object>> pattern(@Valid @RequestBody PatternRequest req) {
        return Result.ok(patternService.generate(req.pattern(), req.center(), req.distanceKm(), req.rotateDeg()));
    }
}
