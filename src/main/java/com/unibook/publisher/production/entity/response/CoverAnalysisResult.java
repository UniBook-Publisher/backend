package com.unibook.publisher.production.entity.response;

import java.util.List;

public record CoverAnalysisResult(
        String verdict,
        int qualityScore,
        String typographyFeedback,
        String summary,
        List<String> recommendations
) {
}
