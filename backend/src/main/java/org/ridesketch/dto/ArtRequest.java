package org.ridesketch.dto;

import jakarta.validation.constraints.*;

public record ArtRequest(@NotBlank @Pattern(regexp="北京|杭州|西湖|上海|南宁") String city,
                         @Size(max=20) String pattern, @Size(max=500) String description,
                         @Min(5) @Max(36) Double distanceKm, @Min(-180) @Max(180) Double rotateDeg) {}
