package com.unibook.publisher.identity.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.identity.entity.request.*;
import com.unibook.publisher.identity.entity.response.AuthResult;
import com.unibook.publisher.identity.entity.response.AvatarContent;
import com.unibook.publisher.identity.entity.response.CurrentUserResponse;
import com.unibook.publisher.identity.entity.response.UserResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface UserService {

    AuthResult register(RegisterRequest request, MultipartFile avatar);

    AuthResult login(LoginRequest request);

    AuthResult refreshToken(String request);

    void logout(String refreshToken);

    UserResponse getUserProfile(UUID userId);

    CurrentUserResponse getCurrentUser(UUID userId);

    UserResponse updateUserProfile(AuthenticatedUser currentUser, UserProfileUpdateRequest request, MultipartFile avatar);

    AvatarContent getAvatar(UUID userId);

    UserResponse createStaff(StaffRequest request);

    List<UserResponse> getUsers(UserRole role);

    void deleteUser(UUID id);
}
