package org.ridesketch.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record BookRequest(
        @Size(max = 60) String title,
        @NotNull @Pattern(regexp = "westlake|tianditu") String provider,
        @NotNull @Pattern(regexp = "riding|walking") String mode,
        @Size(max = 10) List<@NotBlank @Size(max = 100) String> stops,
        @Size(max = 500) String prompt) {
}
