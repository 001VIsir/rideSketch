package org.ridesketch.dto;

import jakarta.validation.constraints.NotBlank;

public record PatternRequest(
        @NotBlank(message = "图案类型不能为空")
        String pattern,
        String city,
        String center,
        Double distanceKm,
        Double rotateDeg,
        String description) {
}
