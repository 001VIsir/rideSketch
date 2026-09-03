package org.ridesketch.dto;

import jakarta.validation.constraints.NotBlank;

public record RoutePlanRequest(
        @NotBlank(message = "起点不能为空")
        String origin,
        @NotBlank(message = "终点不能为空")
        String destination,
        String waypoints,
        String mode) {
}
