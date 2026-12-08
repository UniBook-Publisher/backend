package com.unibook.publisher.production.entity.response;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.UUID;

public record AssignedMemberResponse(
        @JsonProperty("user_id")
        UUID userId,

        @JsonProperty("display_name")
        String displayName,

        @JsonProperty("assigned_at")
        Instant assignedAt
) {
}
