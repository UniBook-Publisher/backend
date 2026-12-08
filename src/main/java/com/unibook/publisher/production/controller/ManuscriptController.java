package com.unibook.publisher.production.controller;

import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.production.entity.request.*;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import com.unibook.publisher.production.entity.response.ManuscriptResponse;
import com.unibook.publisher.production.service.ManuscriptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;

@RestController
@RequestMapping("/api/v1/manuscripts")
@Tag(name = "Manuscripts", description = "Manuscript submission and the chief editor's decisions on submitted manuscripts")
public class ManuscriptController {
    private final ManuscriptService manuscriptService;

    public ManuscriptController(ManuscriptService manuscriptService) {
        this.manuscriptService = manuscriptService;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get manuscript by ID", description = "Returns the manuscript data including its genres")
        @ApiResponse(responseCode = "200", description = "Manuscript found")
        @ApiResponse(responseCode = "404", description = "Manuscript not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ManuscriptResponse> getManuscriptsById(
            @Parameter(description = "Manuscript ID", required = true, example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        ManuscriptResponse manuscriptResponse = manuscriptService.getManuscriptById(id, currentUser);
        return ResponseEntity.ok(manuscriptResponse);
    }

    @GetMapping
    @Operation(summary = "Get manuscripts", description = "Returns all manuscripts, optionally filtered by status")
    @ApiResponse(responseCode = "200", description = "Manuscripts successfully retrieved")
    public ResponseEntity<List<ManuscriptResponse>> getManuscripts(
            @Parameter(description = "Filter: return only manuscripts with this status", example = "SUBMITTED")
            @RequestParam(required = false) ManuscriptStatus status
    ) {
        List<ManuscriptResponse> manuscripts = manuscriptService.getManuscripts(status);
        return ResponseEntity.ok(manuscripts);
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a manuscript", description = "Moves the manuscript to IN_PROGRESS, assigns the editor and triggers contract creation. Chief editor only")
        @ApiResponse(responseCode = "200", description = "Manuscript approved")
        @ApiResponse(responseCode = "400", description = "Request validation error", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "403", description = "Only the chief editor can approve a manuscript", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "404", description = "Manuscript not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "422", description = "The transition to IN_PROGRESS is not allowed from the current status", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ManuscriptResponse> approveManuscript(
            @Parameter(description = "Manuscript ID", required = true, example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody ManuscriptApprovalRequest request
    ) {
        ManuscriptResponse response = manuscriptService.approveManuscript(id, currentUser, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a manuscript", description = "Moves the manuscript to REJECTED and notifies the author with the reason. Chief editor only")
        @ApiResponse(responseCode = "200", description = "Manuscript rejected")
        @ApiResponse(responseCode = "400", description = "Request validation error", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "403", description = "Only the chief editor can reject a manuscript", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "404", description = "Manuscript not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "422", description = "The transition to REJECTED is not allowed from the current status", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ManuscriptResponse> rejectManuscript(
            @Parameter(description = "Manuscript ID", required = true, example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody ManuscriptRejectionRequest request
    ) {
        ManuscriptResponse response = manuscriptService.rejectManuscript(id, currentUser, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/postpone")
    @Operation(summary = "Postpone a manuscript", description = "Moves the manuscript to POSTPONED and notifies the author with a comment. Chief editor only")
        @ApiResponse(responseCode = "200", description = "Manuscript postponed")
        @ApiResponse(responseCode = "400", description = "Request validation error", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "403", description = "Only the chief editor can postpone a manuscript", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "404", description = "Manuscript not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "422", description = "The transition to POSTPONED is not allowed from the current status", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ManuscriptResponse> postponeManuscript(
            @Parameter(description = "Manuscript ID", required = true, example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody ManuscriptPostponementRequest request
    ) {
        ManuscriptResponse response = manuscriptService.postponeManuscript(id, currentUser, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping(consumes = MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Submit a manuscript", description = "Registers a new manuscript from the author with status SUBMITTED. Accepts JSON part 'data' and a required draft file part 'draft' (.pdf, .docx, .txt, .md, up to 10 MB)")
        @ApiResponse(responseCode = "200", description = "Manuscript successfully submitted")
        @ApiResponse(responseCode = "400", description = "Request validation error or invalid draft file", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ManuscriptResponse> submitManuscript(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestPart("data") ManuscriptSubmissionRequest request,
            @RequestPart("draft") MultipartFile draft
    ) {
        ManuscriptResponse response = manuscriptService.submitManuscript(currentUser, request, draft);
        return ResponseEntity.ok(response);
    }

    @PutMapping(value = "/{id}", consumes = MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Update a manuscript", description = "Replaces the title, annotation and genres of the manuscript. Accepts JSON part 'data' and an optional draft file part 'draft' that replaces the current draft")
        @ApiResponse(responseCode = "200", description = "Manuscript successfully updated")
        @ApiResponse(responseCode = "400", description = "Request validation error or invalid draft file", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "404", description = "Manuscript or one of the genres not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ManuscriptResponse> updateManuscript(
            @Parameter(description = "Manuscript ID", required = true, example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            @PathVariable UUID id,
            @Valid @RequestPart("data") ManuscriptUpdateRequest request,
            @RequestPart(value = "draft", required = false) MultipartFile draft
    ) {
        return ResponseEntity.ok(manuscriptService.updateManuscript(id, request, draft));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a manuscript")
        @ApiResponse(responseCode = "204", description = "Manuscript successfully deleted")
        @ApiResponse(responseCode = "404", description = "Manuscript not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<Void> deleteManuscript(
            @Parameter(description = "Manuscript ID", required = true, example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            @PathVariable UUID id
    ) {
        manuscriptService.deleteManuscript(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/my")
    @Operation(summary = "Get my manuscripts", description = "Returns manuscripts created by the authenticated user, optionally filtered by status")
        @ApiResponse(responseCode = "200", description = "My manuscripts successfully retrieved")
        @ApiResponse(responseCode = "400", description = "Request validation error", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "401", description = "User is not authenticated", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<List<ManuscriptResponse>> getMyManuscripts(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Parameter(description = "Filter: return only manuscripts with this status", example = "SUBMITTED")
            @RequestParam(required = false) ManuscriptStatus status
    ) {
        return ResponseEntity.ok(manuscriptService.getMyManuscripts(currentUser, status));
    }
}
