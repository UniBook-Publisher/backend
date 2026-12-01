package com.unibook.publisher.production.controller;

import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.production.entity.response.CoverAiAnalysisResponse;
import com.unibook.publisher.production.service.CoverAiAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;

@RestController
@RequestMapping("/api/v1/covers/ai-analysis")
@Tag(name = "Cover AI analysis", description = "Multimodal AI inspection of book cover images and analysis history")
public class CoverAiAnalysisController {

    private final CoverAiAnalysisService coverAiAnalysisService;

    public CoverAiAnalysisController(CoverAiAnalysisService coverAiAnalysisService) {
        this.coverAiAnalysisService = coverAiAnalysisService;
    }

    @PostMapping(consumes = MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Analyze a cover image with AI",
            description = "Uploads a cover image (JPEG, PNG, WEBP), analyzes it using multimodal Spring AI, persists the result (or fallback), and returns structured feedback. Available to DESIGNER, EDITOR, CHIEF_EDITOR, ADMIN."
    )
    @ApiResponse(responseCode = "200", description = "Cover analysis completed (or fallback recorded)")
    @ApiResponse(responseCode = "400", description = "Empty file or unsupported image format", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Insufficient permissions", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Manuscript not found (when manuscriptId is provided)", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<CoverAiAnalysisResponse> analyzeCover(
            @RequestPart("file") MultipartFile file,
            @Parameter(description = "Optional manuscript ID to link the cover analysis")
            @RequestParam(value = "manuscriptId", required = false) UUID manuscriptId,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(coverAiAnalysisService.analyzeCover(file, manuscriptId, currentUser));
    }

    @GetMapping
    @Operation(
            summary = "Get cover AI analysis history",
            description = "Returns cover AI analysis history ordered by creation time descending, with optional verdict filter. Available to ADMIN."
    )
    @ApiResponse(responseCode = "200", description = "Analysis history retrieved")
    @ApiResponse(responseCode = "403", description = "Insufficient permissions", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<List<CoverAiAnalysisResponse>> getAnalysisHistory(
            @Parameter(description = "Optional filter by verdict (e.g. APPROVED_FOR_REVIEW, NEEDS_REVISION, REJECTED, MANUAL_REVIEW_REQUIRED)")
            @RequestParam(required = false) String verdict
    ) {
        return ResponseEntity.ok(coverAiAnalysisService.getAnalysisHistory(verdict));
    }
}
