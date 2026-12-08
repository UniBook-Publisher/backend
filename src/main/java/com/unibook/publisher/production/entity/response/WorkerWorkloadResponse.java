package com.unibook.publisher.production.entity.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.unibook.publisher.common.enums.UserRole;

import java.util.List;
import java.util.UUID;

public record WorkerWorkloadResponse(
        @JsonProperty("user_id")
        UUID userId,

        @JsonProperty("display_name")
        String displayName,

        UserRole role,

        @JsonProperty("active_projects_count")
        int activeProjectsCount,

        @JsonProperty("active_projects")
        List<ActiveProjectSummary> activeProjects
) {
}