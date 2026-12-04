package com.unibook.publisher.identity.controller;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.identity.entity.request.UserProfileUpdateRequest;
import com.unibook.publisher.identity.entity.response.AvatarContent;
import com.unibook.publisher.identity.entity.response.CurrentUserResponse;
import com.unibook.publisher.identity.entity.response.UserResponse;
import com.unibook.publisher.identity.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "User profiles and user directory")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/{id}/profile")
    @Operation(summary = "Get user profile", description = "Returns the account data and profile of the user")
        @ApiResponse(responseCode = "200", description = "Profile found")
        @ApiResponse(responseCode = "404", description = "User not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<UserResponse> getUserProfile(
            @Parameter(description = "User ID", required = true, example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(userService.getUserProfile(id));
    }

    @GetMapping
    @Operation(summary = "Get users", description = "Returns all users, optionally filtered by role. Chief editor or administrator only")
        @ApiResponse(responseCode = "200", description = "Users successfully retrieved")
        @ApiResponse(responseCode = "403", description = "Only a chief editor or an administrator can list users", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<List<UserResponse>> getUsers(
            @Parameter(description = "Filter: return only users with this role", example = "EDITOR")
            @RequestParam(required = false) UserRole role
    ) {
        return ResponseEntity.ok(userService.getUsers(role));
    }

    @GetMapping("/me")
    @Operation(summary = "Get current user profile", description = "Returns the profile of the authenticated user")
    @ApiResponse(responseCode = "200", description = "Current user profile found")
    @ApiResponse(responseCode = "404", description = "User not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<CurrentUserResponse> getCurrentUser(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(userService.getCurrentUser(user.id()));
    }

    @PutMapping(value = "/me", consumes = MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Update own profile", description = "Replaces the profile fields of the authenticated user. Accepts JSON part 'data' and an optional image part 'avatar' (.jpg, .png, .webp, up to 2 MB) that replaces the current avatar")
        @ApiResponse(responseCode = "200", description = "Profile successfully updated")
        @ApiResponse(responseCode = "400", description = "Request validation error or invalid avatar file", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
        @ApiResponse(responseCode = "404", description = "User not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<UserResponse> updateCurrentUserProfile(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestPart("data") @Valid UserProfileUpdateRequest request,
            @RequestPart(value = "avatar", required = false) MultipartFile avatar
    ) {
        return ResponseEntity.ok(userService.updateUserProfile(currentUser, request, avatar));
    }

    @GetMapping("/{id}/avatar")
    @Operation(summary = "Get user avatar", description = "Streams the avatar image of the user from the storage. Public endpoint, can be used directly in <img src>")
        @ApiResponse(responseCode = "200", description = "Avatar image")
        @ApiResponse(responseCode = "404", description = "User or avatar not found", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<InputStreamResource> getAvatar(
            @Parameter(description = "User ID", required = true, example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
            @PathVariable UUID id
    ) {
        AvatarContent avatar = userService.getAvatar(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(avatar.contentType()))
                .cacheControl(CacheControl.noCache())
                .body(new InputStreamResource(avatar.stream()));
    }
}
