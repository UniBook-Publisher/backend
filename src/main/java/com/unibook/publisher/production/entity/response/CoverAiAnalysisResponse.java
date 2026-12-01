package com.unibook.publisher.production.entity.response;

import com.unibook.publisher.production.entity.CoverAiAnalysis;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public record CoverAiAnalysisResponse(
        UUID id,
        UUID requestedByUserId,
        UUID manuscriptId,
        String fileName,
        String contentType,
        String verdict,
        int qualityScore,
        String typographyFeedback,
        String summary,
        List<String> recommendations,
        boolean fallback,
        long processingTimeMs,
        Instant createdAt
) {
    public static CoverAiAnalysisResponse from(CoverAiAnalysis entity) {
        List<String> recommendationList = entity.getRecommendations() == null || entity.getRecommendations().isBlank()
                ? List.of()
                : Arrays.stream(entity.getRecommendations().split("\n"))
                        .map(String::trim)
                        .filter(line -> !line.isEmpty())
                        .toList();

        return new CoverAiAnalysisResponse(
                entity.getId(),
                entity.getRequestedByUserId(),
                entity.getManuscriptId(),
                entity.getFileName(),
                entity.getContentType(),
                entity.getVerdict(),
                entity.getQualityScore(),
                entity.getTypographyFeedback(),
                entity.getSummary(),
                recommendationList,
                entity.isFallback(),
                entity.getProcessingTimeMs(),
                entity.getCreatedAt()
        );
    }
}
