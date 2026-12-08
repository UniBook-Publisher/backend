package com.unibook.publisher.production.entity.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.unibook.publisher.production.enums.ManuscriptStatus;

import java.util.UUID;

public record ActiveProjectSummary(
        @JsonProperty("manuscript_id")
        UUID manuscriptId,

        String title,

        ManuscriptStatus status
) {
}
