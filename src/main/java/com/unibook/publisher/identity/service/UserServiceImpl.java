package com.unibook.publisher.identity.service;

import com.unibook.publisher.common.audit.AuditAction;
import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.exception.conflict.EmailAlreadyExistsException;
import com.unibook.publisher.common.exception.notfound.AvatarNotFoundException;
import com.unibook.publisher.common.exception.notfound.UserNotFoundException;
import com.unibook.publisher.common.exception.security.InvalidCredentialsException;
import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.common.security.jwt.JwtService;
import com.unibook.publisher.identity.entity.RefreshToken;
import com.unibook.publisher.identity.entity.User;
import com.unibook.publisher.identity.entity.UserProfile;
import com.unibook.publisher.identity.entity.request.*;
import com.unibook.publisher.identity.entity.response.AuthResponse;
import com.unibook.publisher.identity.entity.response.AuthResult;
import com.unibook.publisher.identity.entity.response.AvatarContent;
import com.unibook.publisher.identity.entity.response.CurrentUserResponse;
import com.unibook.publisher.identity.entity.response.UserResponse;
import com.unibook.publisher.identity.repository.RefreshTokenRepository;
import com.unibook.publisher.identity.repository.UserRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final UserDetailsService userDetailsService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AvatarStorageService avatarStorageService;

    public UserServiceImpl(
            UserRepository userRepository,
            UserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenRepository refreshTokenRepository,
            AvatarStorageService avatarStorageService
    ) {
        this.userRepository = userRepository;
        this.userDetailsService = userDetailsService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenRepository = refreshTokenRepository;
        this.avatarStorageService = avatarStorageService;
    }

    @Override
    @Transactional
    public AuthResult register(RegisterRequest request, MultipartFile avatar) {
        boolean hasAvatar = avatar != null && !avatar.isEmpty();
        if (hasAvatar)
            avatarStorageService.validate(avatar);

        if (userRepository.existsByEmail(request.email()))
            throw new EmailAlreadyExistsException(request.email());

        User user = new User();
        user.setEmail(request.email());
        user.setHashedPassword(passwordEncoder.encode(request.password()));
        user.setRole(UserRole.AUTHOR);

        UserProfile profile = new UserProfile();
        profile.setDisplayName(request.displayName());
        profile.setBio(request.bio());
        profile.setPreferredLocale(request.preferredLocale());

        user.setProfile(profile);

        User savedUser = userRepository.saveAndFlush(user);
        if (!hasAvatar)
            return toAuthResult(savedUser);

        // Якщо завантаження у MinIO впаде, виняток відкотить транзакцію і користувач не буде створений
        String avatarKey = avatarStorageService.upload(savedUser.getId(), avatar);
        try {
            savedUser.getProfile().setAvatarKey(avatarKey);
            savedUser = userRepository.saveAndFlush(savedUser);
            return toAuthResult(savedUser);
        } catch (RuntimeException e) {
            avatarStorageService.deleteQuietly(avatarKey);
            throw e;
        }
    }

    @Override
    @Transactional
    public AuthResult login(LoginRequest request) {
        User user = userRepository.getByEmail(request.email())
                .orElseThrow(InvalidCredentialsException::new);

        if (!passwordEncoder.matches(request.password(), user.getHashedPassword()))
            throw new InvalidCredentialsException();

        return toAuthResult(user);
    }

    @Override
    @Transactional
    public AuthResult refreshToken(String refreshToken) {
        if (refreshToken == null || !jwtService.isRefreshToken(refreshToken))
            throw new InvalidCredentialsException();

        String jti;
        try {
            jti = jwtService.extractJti(refreshToken);
        } catch (Exception e) {
            throw new InvalidCredentialsException();
        }

        RefreshToken token = refreshTokenRepository.findByJti(jti)
                .orElseThrow(InvalidCredentialsException::new);

        if (token.isRevoked()) {
            refreshTokenRepository.revokeAllByUserId(token.getUserId());
            throw new InvalidCredentialsException();
        }

        if (token.getExpiresAt().isBefore(Instant.now())) {
            token.setRevoked(true);
            throw new InvalidCredentialsException();
        }

        token.setRevoked(true);

        String email = jwtService.extractUsername(refreshToken);
        User user = userRepository.getByEmail(email)
                .orElseThrow(InvalidCredentialsException::new);

        return toAuthResult(user);
    }

    @Override
    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) return;

        try {
            if (jwtService.isRefreshToken(refreshToken)) {
                String jti = jwtService.extractJti(refreshToken);
                refreshTokenRepository.findByJti(jti).ifPresent(token -> token.setRevoked(true));
            }
        } catch (Exception _) { }
    }

    @Override
    public UserResponse getUserProfile(UUID userId) {
        User user = userRepository.findByIdWithProfile(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        return UserResponse.from(user);
    }

    @Override
    public CurrentUserResponse getCurrentUser(UUID userId) {
        User user = userRepository.findByIdWithProfile(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        return CurrentUserResponse.from(user);
    }

    @Override
    @Transactional
    @AuditAction("UPDATE_USER_PROFILE")
    public UserResponse updateUserProfile(AuthenticatedUser currentUser, UserProfileUpdateRequest request, MultipartFile avatar) {
        UUID userId = currentUser.id();

        boolean hasAvatar = avatar != null && !avatar.isEmpty();
        if (hasAvatar)
            avatarStorageService.validate(avatar);

        User user = userRepository.findByIdWithProfile(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        UserProfile profile = user.getProfile();
        String oldAvatarKey = profile.getAvatarKey();
        String newAvatarKey = hasAvatar ? avatarStorageService.upload(userId, avatar) : null;

        try {
            profile.setDisplayName(request.displayName());
            profile.setBio(request.bio());
            profile.setPreferredLocale(request.preferredLocale());
            if (newAvatarKey != null)
                profile.setAvatarKey(newAvatarKey);

            User savedUser = userRepository.saveAndFlush(user);

            if (newAvatarKey != null)
                avatarStorageService.deleteAfterCommit(oldAvatarKey);

            return UserResponse.from(savedUser);
        } catch (RuntimeException e) {
            avatarStorageService.deleteQuietly(newAvatarKey);
            throw e;
        }
    }

    @Override
    public AvatarContent getAvatar(UUID userId) {
        User user = userRepository.findByIdWithProfile(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        String avatarKey = user.getProfile().getAvatarKey();
        if (avatarKey == null)
            throw new AvatarNotFoundException(userId);

        return avatarStorageService.load(avatarKey);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    @AuditAction("CREATE_STAFF")
    public UserResponse createStaff(StaffRequest request) {
        if (userRepository.existsByEmail(request.email()))
            throw new EmailAlreadyExistsException(request.email());

        User user = new User();
        user.setEmail(request.email());
        user.setHashedPassword(passwordEncoder.encode(request.password()));
        user.setRole(request.role());

        UserProfile profile = new UserProfile();
        profile.setDisplayName(request.displayName());
        profile.setBio(request.bio());
        profile.setPreferredLocale(request.preferredLocale());

        user.setProfile(profile);

        User savedUser = userRepository.save(user);

        return UserResponse.from(savedUser);
    }

    @Override
    @PreAuthorize("hasAnyRole('ADMIN', 'CHIEF_EDITOR')")
    public List<UserResponse> getUsers(UserRole role) {
        List<User> userList = (role == null)
                ? userRepository.findAllWithProfile()
                : userRepository.findByRoleWithProfile(role);

        return userList.stream().map(UserResponse::from).toList();
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    @AuditAction("DELETE_USER")
    public void deleteUser(UUID id) {
        if (!userRepository.existsById(id))
            throw new UserNotFoundException(id);

        refreshTokenRepository.deleteAllByUserId(id);
        userRepository.deleteById(id);
    }

    private AuthResult toAuthResult(User user) {
        UserDetails details = userDetailsService.loadUserByUsername(user.getEmail());

        String jti = UUID.randomUUID().toString();
        String accessToken = jwtService.generateAccessToken(details);
        String refreshToken = jwtService.generateRefreshToken(details, jti);

        Instant expiresAt = Instant.now().plusSeconds(jwtService.getRefreshExpirationInSeconds());
        RefreshToken tokenEntity = new RefreshToken(jti, user.getId(), expiresAt);
        refreshTokenRepository.save(tokenEntity);

        long expiresIn = jwtService.getAccessExpirationInSeconds();

        AuthResponse response = new AuthResponse(
                user.getId(),
                user.getRole(),
                accessToken,
                expiresIn
        );

        return new AuthResult(response, refreshToken);
    }
}