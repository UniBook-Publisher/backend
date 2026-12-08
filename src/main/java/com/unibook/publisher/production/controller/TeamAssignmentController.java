package com.unibook.publisher.production.controller;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.production.entity.request.AssignTeamMemberRequest;
import com.unibook.publisher.production.entity.response.TeamAssignmentResponse;
import com.unibook.publisher.production.entity.response.WorkerWorkloadResponse;
import com.unibook.publisher.production.service.TeamAssignmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/manuscripts")
@Tag(name = "Manuscript team", description = "Team workload inspection and assigning or removing editors and designers on manuscripts")
public class TeamAssignmentController {
    private final TeamAssignmentService teamAssignmentService;

    public TeamAssignmentController(TeamAssignmentService teamAssignmentService) {
        this.teamAssignmentService = teamAssignmentService;
    }

    @GetMapping("/team/workload")
    @Operation(summary = "Get workers workload", description = "Returns editors or designers with their current active projects count and list. Chief editor only")
    @ApiResponse(responseCode = "200", description = "Workload successfully retrieved")
    @ApiResponse(responseCode = "400", description = "Unsupported role filter", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Only the chief editor can view team workload", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<List<WorkerWorkloadResponse>> getWorkersWorkload(
            @Parameter(description = "Team role to inspect (EDITOR or DESIGNER)", required = true, example = "EDITOR")
            @RequestParam UserRole role
    ) {
        List<WorkerWorkloadResponse> workload = teamAssignmentService.getWorkersWorkload(role);
        return ResponseEntity.ok(workload);
    }

    @PutMapping("/{id}/team/{role}")
    @Operation(summary = "Assign or replace a team member", description = "Assigns or replaces the editor or designer assigned to the manuscript. Chief editor only")
    @ApiResponse(responseCode = "200", description = "Team member assigned")
    @ApiResponse(responseCode = "400", description = "Request validation error or invalid role", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Only the chief editor can manage manuscript team", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Manuscript not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<TeamAssignmentResponse> replaceTeamMember(
            @Parameter(description = "Manuscript ID", required = true, example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            @PathVariable UUID id,
            @Parameter(description = "Team role slot (EDITOR or DESIGNER)", required = true, example = "EDITOR")
            @PathVariable UserRole role,
            @Valid @RequestBody AssignTeamMemberRequest request
    ) {
        TeamAssignmentResponse response = teamAssignmentService.replaceAssignment(id, request.userId(), role);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}/team/{role}")
    @Operation(summary = "Unassign a team member", description = "Removes the currently assigned editor or designer from the manuscript. Chief editor only")
    @ApiResponse(responseCode = "204", description = "Team member unassigned")
    @ApiResponse(responseCode = "400", description = "Invalid team role", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Only the chief editor can manage manuscript team", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Manuscript not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<Void> unassignTeamMember(
            @Parameter(description = "Manuscript ID", required = true, example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
            @PathVariable UUID id,
            @Parameter(description = "Team role slot (EDITOR or DESIGNER)", required = true, example = "EDITOR")
            @PathVariable UserRole role
    ) {
        teamAssignmentService.unassign(id, role);
        return ResponseEntity.noContent().build();
    }
}