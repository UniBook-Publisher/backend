package com.unibook.publisher.production.api;

import com.unibook.publisher.production.enums.ManuscriptStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProductionStatsDto(
        long totalManuscripts,
        long submitted,
        long postponed,
        long inProgress,
        long textApproved,
        long inDesign,
        long published,
        long rejected,
        long totalChapters,
        long totalRevisions,
        long openThreads,
        long resolvedThreads,
        List<RecentManuscriptItem> recentManuscripts,
        List<GenreCountItem> topGenres
) {
    public record RecentManuscriptItem(
            UUID manuscriptId,
            String title,
            ManuscriptStatus status,
            Instant submittedAt
    ) {
    }

    public record GenreCountItem(
            String name,
            long count
    ) {
    }
}
