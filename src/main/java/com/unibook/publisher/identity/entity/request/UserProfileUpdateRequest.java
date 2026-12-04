package com.unibook.publisher.identity.entity.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Request to replace the fields of a user profile")
public record UserProfileUpdateRequest(
        @Schema(description = "Name shown in the user profile", example = "Taras Shevchenko", minLength = 2, maxLength = 100)
        @NotBlank
        @Size(min = 2, max = 100)
        @JsonProperty("display_name")
        String displayName,

        @Schema(description = "Short biography", example = "Poet and prose writer", maxLength = 1000, nullable = true)
        @Size(max = 1000)
        String bio,

        @Schema(description = "Preferred interface locale: 'uk' or 'uk-UA'", example = "uk-UA", maxLength = 5, nullable = true)
        @Size(max = 5)
        @Pattern(regexp = "^[a-z]{2}(-[A-Z]{2})?$", message = "Формат: 'uk' або 'uk-UA'")
        @JsonProperty("preferred_locale")
        String preferredLocale
) {
}
