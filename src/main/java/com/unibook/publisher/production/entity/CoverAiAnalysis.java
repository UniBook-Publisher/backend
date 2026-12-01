package com.unibook.publisher.production.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "cover_ai_analyses",
        indexes = {
                @Index(name = "idx_cover_ai_analyses_user_id", columnList = "requested_by_user_id"),
                @Index(name = "idx_cover_ai_analyses_verdict", columnList = "verdict"),
                @Index(name = "idx_cover_ai_analyses_created_at", columnList = "created_at")
        }
)
@NoArgsConstructor
@Getter
@Setter
public class CoverAiAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "requested_by_user_id", nullable = false)
    private UUID requestedByUserId;

    @Column(name = "manuscript_id")
    private UUID manuscriptId;

    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "verdict", nullable = false, length = 64)
    private String verdict;

    @Column(name = "quality_score", nullable = false)
    private int qualityScore;

    @Column(name = "typography_feedback", nullable = false, columnDefinition = "TEXT")
    private String typographyFeedback;

    @Column(name = "summary", nullable = false, columnDefinition = "TEXT")
    private String summary;

    @Column(name = "recommendations", nullable = false, columnDefinition = "TEXT")
    private String recommendations;

    @Column(name = "is_fallback", nullable = false)
    private boolean isFallback;

    @Column(name = "processing_time_ms", nullable = false)
    private long processingTimeMs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public CoverAiAnalysis(
            UUID requestedByUserId,
            UUID manuscriptId,
            String fileName,
            String contentType,
            String verdict,
            int qualityScore,
            String typographyFeedback,
            String summary,
            String recommendations,
            boolean isFallback,
            long processingTimeMs,
            Instant createdAt
    ) {
        this.requestedByUserId = requestedByUserId;
        this.manuscriptId = manuscriptId;
        this.fileName = fileName;
        this.contentType = contentType;
        this.verdict = verdict;
        this.qualityScore = qualityScore;
        this.typographyFeedback = typographyFeedback;
        this.summary = summary;
        this.recommendations = recommendations;
        this.isFallback = isFallback;
        this.processingTimeMs = processingTimeMs;
        this.createdAt = createdAt;
    }
}
