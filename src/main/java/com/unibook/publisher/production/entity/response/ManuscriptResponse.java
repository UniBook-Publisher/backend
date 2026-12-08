package com.unibook.publisher.production.entity.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.identity.api.UserSummary;
import com.unibook.publisher.production.entity.Manuscript;
import com.unibook.publisher.production.entity.TeamAssignment;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import jakarta.annotation.Nullable;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record ManuscriptResponse(
        @JsonProperty("manuscript_id")
        UUID manuscriptId,

        String title,

        @JsonProperty("author_id")
        UUID authorId,

        @JsonProperty("author_display_name")
        String authorDisplayName,

        @Nullable
        AssignedMemberResponse assignedEditor,

        @Nullable
        AssignedMemberResponse assignedDesigner,

        ManuscriptStatus status,

        List<GenreResponse> genres,

        String annotation,

        @JsonProperty("draft_file_url")
        String draftFileUrl,

        @JsonProperty("submitted_at")
        Instant submittedAt
) {
    public static ManuscriptResponse from(Manuscript manuscript, Map<UUID, UserSummary> userMap) {
        return from(manuscript, userMap, Collections.emptyList());
    }

    public static ManuscriptResponse from(
            Manuscript manuscript,
            Map<UUID, UserSummary> userMap,
            List<TeamAssignment> assignments
    ) {
        Map<UUID, UserSummary> safeUserMap = userMap != null ? userMap : Collections.emptyMap();
        List<TeamAssignment> safeAssignments = assignments != null ? assignments : Collections.emptyList();

        UserSummary author = safeUserMap.get(manuscript.getAuthorId());

        AssignedMemberResponse assignedEditor = extractAssignedMember(
                safeAssignments,
                UserRole.EDITOR,
                safeUserMap
        );

        AssignedMemberResponse assignedDesigner = extractAssignedMember(
                safeAssignments,
                UserRole.DESIGNER,
                safeUserMap
        );

        List<GenreResponse> genreResponses = (manuscript.getGenres() != null)
                ? manuscript.getGenres().stream()
                .map(GenreResponse::from)
                .toList()
                : Collections.emptyList();

        return new ManuscriptResponse(
                manuscript.getManuscriptId(),
                manuscript.getTitle(),
                manuscript.getAuthorId(),
                author != null ? author.displayName() : null,
                assignedEditor,
                assignedDesigner,
                manuscript.getStatus(),
                genreResponses,
                manuscript.getAnnotation(),
                manuscript.getDraftFileUrl(),
                manuscript.getSubmittedAt()
        );
    }

    @Nullable
    private static AssignedMemberResponse extractAssignedMember(
            List<TeamAssignment> assignments,
            UserRole targetRole,
            Map<UUID, UserSummary> userMap
    ) {
        return assignments.stream()
                .filter(assignment -> assignment.getRole() == targetRole)
                .findFirst()
                .map(assignment -> {
                    UserSummary user = userMap.get(assignment.getUserId());
                    return new AssignedMemberResponse(
                            assignment.getUserId(),
                            user != null ? user.displayName() : null,
                            assignment.getAssignedAt()
                    );
                })
                .orElse(null);
    }
}