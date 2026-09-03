package org.ridesketch.domain;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

/** path 使用 [经度, 纬度]。路线轨迹统一为 WGS84。 */
public record Roadbook(
        @NotBlank @Size(max = 60) String title,
        @NotNull @Pattern(regexp = "westlake|tianditu") String provider,
        @NotNull @Pattern(regexp = "riding|walking") String mode,
        @NotNull @Size(min = 2, max = 10) List<@NotNull Place> stops,
        @Positive long distanceMeters,
        @Positive long durationSeconds,
        Integer ascentMeters,
        @NotNull @Size(min = 2, max = 50000) List<@NotNull @Size(min = 2, max = 2) List<@NotNull Double>> path,
        @NotNull @Size(min = 1, max = 9) List<@NotNull Leg> legs,
        @NotNull @Size(max = 50000) List<@NotNull Double> elevations,
        @Valid Art art) {

    public record Art(@NotBlank @Size(max = 18) String name, @NotBlank @Size(max = 32) String source,
                      @Min(5) @Max(36) double targetKm,
                      @NotNull @Size(min = 3, max = 40) List<@NotNull @Size(min=2, max=2)
                              List<@NotNull @DecimalMin("-100") @DecimalMax("100") Double>> outline) {}

    public record Leg(int start, int end, long distanceMeters, long durationSeconds, List<String> directions) {}
}
