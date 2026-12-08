package com.unibook.publisher.production.entity.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

@Schema(description = "Request to assign or replace a team member for a specific manuscript role")
public record AssignTeamMemberRequest(
        @NotNull(message = "User ID is required")
        @JsonProperty("user_id")
        @Schema(description = "ID of the user to assign", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID userId
) {
}
