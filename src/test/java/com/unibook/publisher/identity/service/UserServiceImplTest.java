package com.unibook.publisher.identity.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.exception.badrequest.InvalidFileTypeException;
import com.unibook.publisher.common.exception.conflict.EmailAlreadyExistsException;
import com.unibook.publisher.common.exception.notfound.AvatarNotFoundException;
import com.unibook.publisher.common.exception.notfound.UserNotFoundException;
import com.unibook.publisher.common.exception.security.InvalidCredentialsException;
import com.unibook.publisher.common.exception.storage.FileStorageException;
import com.unibook.publisher.common.security.jwt.JwtService;
import com.unibook.publisher.identity.entity.RefreshToken;
import com.unibook.publisher.identity.entity.User;
import com.unibook.publisher.identity.entity.UserProfile;
import com.unibook.publisher.identity.entity.request.*;
import com.unibook.publisher.identity.entity.response.AuthResult;
import com.unibook.publisher.identity.entity.response.AvatarContent;
import com.unibook.publisher.identity.entity.response.CurrentUserResponse;
import com.unibook.publisher.identity.entity.response.UserResponse;
import com.unibook.publisher.identity.repository.RefreshTokenRepository;
import com.unibook.publisher.identity.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.unibook.publisher.testutil.TestUsers.asUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private AvatarStorageService avatarStorageService;

    @Spy
    private PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @InjectMocks
    private UserServiceImpl userService;

    private User buildUser(UUID id, String email, String rawPassword, UserRole role, String displayName) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setHashedPassword(passwordEncoder.encode(rawPassword));
        user.setRole(role);

        UserProfile profile = new UserProfile();
        profile.setId(UUID.randomUUID());
        profile.setDisplayName(displayName != null ? displayName : "Default Name");
        profile.setBio("Bio text");
        profile.setAvatarKey("unibook/avatars/" + id + "/old.png");
        profile.setPreferredLocale("uk-UA");

        user.setProfile(profile);
        return user;
    }

    @Nested
    @DisplayName("Реєстрація користувача")
    class RegisterTests {

        @Test
        @DisplayName("Успішна реєстрація нового автора")
        void register_Success() {
            RegisterRequest request = registerRequest();
            UUID generatedId = UUID.randomUUID();
            User savedUser = buildUser(generatedId, request.email(), request.password(), UserRole.AUTHOR, request.displayName());

            when(userRepository.existsByEmail(request.email())).thenReturn(false);
            when(userRepository.saveAndFlush(any(User.class))).thenReturn(savedUser);
            mockTokenGeneration(request.email());

            AuthResult result = userService.register(request, null);

            assertThat(result).isNotNull();
            assertThat(result.response().userId()).isEqualTo(generatedId);
            assertThat(result.response().role()).isEqualTo(UserRole.AUTHOR);
            assertThat(result.response().accessToken()).isNotNull();
            assertThat(result.response().expiresIn()).isNotNull();
            assertThat(result.refreshToken()).isEqualTo("refresh-token");

            verify(userRepository, times(1)).saveAndFlush(any(User.class));
            verify(refreshTokenRepository, times(1)).save(any(RefreshToken.class));
            verifyNoInteractions(avatarStorageService);
        }

        @Test
        @DisplayName("Успішна реєстрація з аватаркою: файл завантажується в сховище, ключ зберігається в профілі")
        void register_WithAvatar_UploadsAvatarAndStoresKey() {
            RegisterRequest request = registerRequest();
            MockMultipartFile avatar = new MockMultipartFile("avatar", "me.png", "image/png", new byte[]{1, 2, 3});
            UUID generatedId = UUID.randomUUID();
            User savedUser = buildUser(generatedId, request.email(), request.password(), UserRole.AUTHOR, request.displayName());
            savedUser.getProfile().setAvatarKey(null);
            String avatarKey = "unibook/avatars/" + generatedId + "/new.png";

            when(userRepository.existsByEmail(request.email())).thenReturn(false);
            when(userRepository.saveAndFlush(any(User.class))).thenReturn(savedUser);
            when(avatarStorageService.upload(generatedId, avatar)).thenReturn(avatarKey);
            mockTokenGeneration(request.email());

            AuthResult result = userService.register(request, avatar);

            assertThat(result.response().userId()).isEqualTo(generatedId);
            assertThat(savedUser.getProfile().getAvatarKey()).isEqualTo(avatarKey);
            assertThat(savedUser.getProfile().getAvatarUrl()).isEqualTo("/api/v1/users/" + generatedId + "/avatar");

            verify(avatarStorageService).validate(avatar);
            verify(userRepository, times(2)).saveAndFlush(any(User.class));
            verify(avatarStorageService, never()).deleteQuietly(any());
        }

        @Test
        @DisplayName("Порожня частина avatar ігнорується - користувач реєструється без аватарки")
        void register_EmptyAvatarPart_RegistersWithoutAvatar() {
            RegisterRequest request = registerRequest();
            MockMultipartFile emptyAvatar = new MockMultipartFile("avatar", "", "application/octet-stream", new byte[0]);
            User savedUser = buildUser(UUID.randomUUID(), request.email(), request.password(), UserRole.AUTHOR, request.displayName());

            when(userRepository.existsByEmail(request.email())).thenReturn(false);
            when(userRepository.saveAndFlush(any(User.class))).thenReturn(savedUser);
            mockTokenGeneration(request.email());

            userService.register(request, emptyAvatar);

            verify(userRepository, times(1)).saveAndFlush(any(User.class));
            verifyNoInteractions(avatarStorageService);
        }

        @Test
        @DisplayName("Некоректна аватарка відхиляється до будь-яких змін у БД")
        void register_InvalidAvatar_ThrowsBeforeSaving() {
            RegisterRequest request = registerRequest();
            MockMultipartFile avatar = new MockMultipartFile("avatar", "me.gif", "image/gif", new byte[]{1});
            doThrow(new InvalidFileTypeException("bad")).when(avatarStorageService).validate(avatar);

            assertThatThrownBy(() -> userService.register(request, avatar))
                    .isInstanceOf(InvalidFileTypeException.class);

            verify(userRepository, never()).existsByEmail(any());
            verify(userRepository, never()).saveAndFlush(any());
            verify(avatarStorageService, never()).upload(any(), any());
        }

        @Test
        @DisplayName("Помилка завантаження аватарки в сховище пробрасується, щоб транзакція реєстрації відкотилась")
        void register_AvatarUploadFails_PropagatesException() {
            RegisterRequest request = registerRequest();
            MockMultipartFile avatar = new MockMultipartFile("avatar", "me.png", "image/png", new byte[]{1});
            UUID generatedId = UUID.randomUUID();
            User savedUser = buildUser(generatedId, request.email(), request.password(), UserRole.AUTHOR, request.displayName());

            when(userRepository.existsByEmail(request.email())).thenReturn(false);
            when(userRepository.saveAndFlush(any(User.class))).thenReturn(savedUser);
            when(avatarStorageService.upload(generatedId, avatar)).thenThrow(new FileStorageException("avatars/x.png"));

            assertThatThrownBy(() -> userService.register(request, avatar))
                    .isInstanceOf(FileStorageException.class);

            verify(refreshTokenRepository, never()).save(any());
            verify(avatarStorageService, never()).deleteQuietly(any());
        }

        @Test
        @DisplayName("Якщо після завантаження аватарки падає БД - файл видаляється зі сховища")
        void register_DbFailsAfterUpload_DeletesUploadedAvatar() {
            RegisterRequest request = registerRequest();
            MockMultipartFile avatar = new MockMultipartFile("avatar", "me.png", "image/png", new byte[]{1});
            UUID generatedId = UUID.randomUUID();
            User savedUser = buildUser(generatedId, request.email(), request.password(), UserRole.AUTHOR, request.displayName());
            String avatarKey = "unibook/avatars/" + generatedId + "/new.png";

            when(userRepository.existsByEmail(request.email())).thenReturn(false);
            when(userRepository.saveAndFlush(any(User.class)))
                    .thenReturn(savedUser)
                    .thenThrow(new IllegalStateException("db down"));
            when(avatarStorageService.upload(generatedId, avatar)).thenReturn(avatarKey);

            assertThatThrownBy(() -> userService.register(request, avatar))
                    .isInstanceOf(IllegalStateException.class);

            verify(avatarStorageService).deleteQuietly(avatarKey);
            verify(refreshTokenRepository, never()).save(any());
        }

        @Test
        @DisplayName("Помилка, коли пошта вже зайнята")
        void register_EmailAlreadyExists_ThrowsException() {
            RegisterRequest request = new RegisterRequest(
                    "author@gmail.com", "password", "Name", null, "uk-UA"
            );
            when(userRepository.existsByEmail(request.email())).thenReturn(true);

            assertThatThrownBy(() -> userService.register(request, null))
                    .isInstanceOf(EmailAlreadyExistsException.class)
                    .hasMessageContaining("вже існує");

            verify(userRepository, never()).saveAndFlush(any());
            verify(refreshTokenRepository, never()).save(any());
        }

        private RegisterRequest registerRequest() {
            return new RegisterRequest(
                    "author@gmail.com",
                    "password123",
                    "Taras Shevchenko",
                    "Bio text",
                    "uk-UA"
            );
        }

        private void mockTokenGeneration(String email) {
            UserDetails userDetails = org.springframework.security.core.userdetails.User
                    .withUsername(email)
                    .password("password123")
                    .roles("AUTHOR")
                    .build();
            when(userDetailsService.loadUserByUsername(email)).thenReturn(userDetails);
            when(jwtService.generateAccessToken(any(UserDetails.class))).thenReturn("access-token");
            when(jwtService.generateRefreshToken(any(UserDetails.class), anyString())).thenReturn("refresh-token");
            when(jwtService.getAccessExpirationInSeconds()).thenReturn(1800L);
            when(jwtService.getRefreshExpirationInSeconds()).thenReturn(604800L);
        }
    }

    @Nested
    @DisplayName("Автентифікація")
    class LoginTests {

        @Test
        @DisplayName("Успішний вхід з правильними кредами")
        void login_Success() {
            String rawPassword = "password123";
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "author@gmail.com", rawPassword, UserRole.AUTHOR, "Artur");

            LoginRequest request = new LoginRequest("author@gmail.com", rawPassword);
            when(userRepository.getByEmail(request.email())).thenReturn(Optional.of(user));

            UserDetails userDetails = org.springframework.security.core.userdetails.User
                    .withUsername(request.email())
                    .password(request.password())
                    .roles("AUTHOR")
                    .build();
            when(userDetailsService.loadUserByUsername(request.email())).thenReturn(userDetails);
            when(jwtService.generateAccessToken(any(UserDetails.class))).thenReturn("access-token");
            when(jwtService.generateRefreshToken(any(UserDetails.class), anyString())).thenReturn("refresh-token");
            when(jwtService.getAccessExpirationInSeconds()).thenReturn(1800L);
            when(jwtService.getRefreshExpirationInSeconds()).thenReturn(604800L);

            AuthResult result = userService.login(request);

            assertThat(result).isNotNull();
            assertThat(result.response().userId()).isEqualTo(userId);
            assertThat(result.response().role()).isEqualTo(UserRole.AUTHOR);
            assertThat(result.response().accessToken()).isNotNull();
            assertThat(result.response().expiresIn()).isNotNull();
            assertThat(result.refreshToken()).isEqualTo("refresh-token");

            verify(refreshTokenRepository, times(1)).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("Помилка, якщо користувача з такою поштою не існує")
        void login_UserNotFound_ThrowsException() {
            LoginRequest request = new LoginRequest("unknown@gmail.com", "pwd");
            when(userRepository.getByEmail(request.email())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.login(request))
                    .isInstanceOf(InvalidCredentialsException.class)
                    .hasMessageContaining("Неправильна пошта або пароль");
        }

        @Test
        @DisplayName("Помилка, якщо пароль не збігається")
        void login_WrongPassword_ThrowsException() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "author@gmail.com", "correctPassword", UserRole.AUTHOR, "Artur");

            LoginRequest request = new LoginRequest("author@gmail.com", "wrongPassword");
            when(userRepository.getByEmail(request.email())).thenReturn(Optional.of(user));

            assertThatThrownBy(() -> userService.login(request))
                    .isInstanceOf(InvalidCredentialsException.class)
                    .hasMessageContaining("Неправильна пошта або пароль");
        }
    }

    @Nested
    @DisplayName("Оновлення токенів та Stateful перевірка")
    class RefreshTokenTests {

        @Test
        @DisplayName("Успішна ротація токенів")
        void refreshToken_Success() {
            UUID userId = UUID.randomUUID();
            String refreshToken = "valid-refresh-token";
            String jti = "valid-jti";
            String email = "author@gmail.com";
            User user = buildUser(userId, email, "password123", UserRole.AUTHOR, "Artur");

            RefreshToken tokenEntity = new RefreshToken(jti, userId, Instant.now().plusSeconds(3600));

            when(jwtService.isRefreshToken(refreshToken)).thenReturn(true);
            when(jwtService.extractJti(refreshToken)).thenReturn(jti);
            when(refreshTokenRepository.findByJti(jti)).thenReturn(Optional.of(tokenEntity));
            when(jwtService.extractUsername(refreshToken)).thenReturn(email);
            when(userRepository.getByEmail(email)).thenReturn(Optional.of(user));

            UserDetails userDetails = org.springframework.security.core.userdetails.User
                    .withUsername(email)
                    .password("password123")
                    .roles("AUTHOR")
                    .build();

            when(userDetailsService.loadUserByUsername(email)).thenReturn(userDetails);
            when(jwtService.generateAccessToken(any(UserDetails.class))).thenReturn("new-access-token");
            when(jwtService.generateRefreshToken(any(UserDetails.class), anyString())).thenReturn("new-refresh-token");
            when(jwtService.getAccessExpirationInSeconds()).thenReturn(1800L);
            when(jwtService.getRefreshExpirationInSeconds()).thenReturn(604800L);

            AuthResult result = userService.refreshToken(refreshToken);

            assertThat(result).isNotNull();
            assertThat(result.response().userId()).isEqualTo(userId);
            assertThat(result.response().role()).isEqualTo(UserRole.AUTHOR);
            assertThat(result.response().accessToken()).isEqualTo("new-access-token");
            assertThat(result.response().expiresIn()).isEqualTo(1800L);
            assertThat(result.refreshToken()).isEqualTo("new-refresh-token");

            assertThat(tokenEntity.isRevoked()).isTrue();
            verify(refreshTokenRepository, times(1)).save(any(RefreshToken.class));
        }

        @Test
        @DisplayName("Виявлення повторного використання (Reuse Detection): відкликаються всі сесії при спробі використати анульований токен")
        void refreshToken_AlreadyRevoked_RevokesAllUserTokensAndThrowsException() {
            UUID userId = UUID.randomUUID();
            String refreshToken = "revoked-refresh-token";
            String jti = "revoked-jti";

            RefreshToken tokenEntity = new RefreshToken(jti, userId, Instant.now().plusSeconds(3600));
            tokenEntity.setRevoked(true);

            when(jwtService.isRefreshToken(refreshToken)).thenReturn(true);
            when(jwtService.extractJti(refreshToken)).thenReturn(jti);
            when(refreshTokenRepository.findByJti(jti)).thenReturn(Optional.of(tokenEntity));

            assertThatThrownBy(() -> userService.refreshToken(refreshToken))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(refreshTokenRepository, times(1)).revokeAllByUserId(userId);
            verify(userRepository, never()).getByEmail(any());
        }

        @Test
        @DisplayName("Помилка, якщо токен протерміновано в БД")
        void refreshToken_ExpiredToken_MarksRevokedAndThrowsException() {
            UUID userId = UUID.randomUUID();
            String refreshToken = "expired-refresh-token";
            String jti = "expired-jti";

            RefreshToken tokenEntity = new RefreshToken(jti, userId, Instant.now().minusSeconds(10));

            when(jwtService.isRefreshToken(refreshToken)).thenReturn(true);
            when(jwtService.extractJti(refreshToken)).thenReturn(jti);
            when(refreshTokenRepository.findByJti(jti)).thenReturn(Optional.of(tokenEntity));

            assertThatThrownBy(() -> userService.refreshToken(refreshToken))
                    .isInstanceOf(InvalidCredentialsException.class);

            assertThat(tokenEntity.isRevoked()).isTrue();
            verify(userRepository, never()).getByEmail(any());
        }

        @Test
        @DisplayName("Помилка, якщо refresh token недійсний за структурою JWT")
        void refreshToken_InvalidJwtStructure_ThrowsException() {
            String refreshToken = "invalid-refresh-token";

            when(jwtService.isRefreshToken(refreshToken)).thenReturn(false);

            assertThatThrownBy(() -> userService.refreshToken(refreshToken))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(refreshTokenRepository, never()).findByJti(any());
            verify(userRepository, never()).getByEmail(any());
        }

        @Test
        @DisplayName("Помилка, якщо refresh token дорівнює null")
        void refreshToken_NullToken_ThrowsException() {
            assertThatThrownBy(() -> userService.refreshToken(null))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        @Test
        @DisplayName("Помилка, якщо під час витягування JTI виникає виняток (покриття catch блоку)")
        void refreshToken_ExtractJtiThrowsException_ThrowsInvalidCredentialsException() {
            String refreshToken = "valid-format-token";

            when(jwtService.isRefreshToken(refreshToken)).thenReturn(true);
            when(jwtService.extractJti(refreshToken)).thenThrow(new RuntimeException("Corrupted JTI claim"));

            assertThatThrownBy(() -> userService.refreshToken(refreshToken))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(refreshTokenRepository, never()).findByJti(any());
        }
    }

    @Nested
    @DisplayName("Вихід із системи (Logout)")
    class LogoutTests {

        @Test
        @DisplayName("Успішний logout: токен позначається як відкликаний")
        void logout_Success() {
            UUID userId = UUID.randomUUID();
            String refreshToken = "valid-refresh-token";
            String jti = "valid-jti";

            RefreshToken tokenEntity = new RefreshToken(jti, userId, Instant.now().plusSeconds(3600));

            when(jwtService.isRefreshToken(refreshToken)).thenReturn(true);
            when(jwtService.extractJti(refreshToken)).thenReturn(jti);
            when(refreshTokenRepository.findByJti(jti)).thenReturn(Optional.of(tokenEntity));

            userService.logout(refreshToken);

            assertThat(tokenEntity.isRevoked()).isTrue();
        }

        @Test
        @DisplayName("Logout з порожнім токеном не робить дій в БД")
        void logout_NullOrBlankToken_DoesNothing() {
            userService.logout(null);
            userService.logout("  ");

            verifyNoInteractions(refreshTokenRepository);
        }

        @Test
        @DisplayName("Logout з недійсним токеном обробляється мовчки без винятку")
        void logout_InvalidToken_HandlesGracefully() {
            String refreshToken = "malformed-token";
            when(jwtService.isRefreshToken(refreshToken)).thenThrow(new RuntimeException("Parsing failed"));

            userService.logout(refreshToken);

            verify(refreshTokenRepository, never()).findByJti(any());
        }

        @Test
        @DisplayName("Logout, якщо токен не є refresh-токеном, не виконує дій у БД")
        void logout_NotRefreshToken_DoesNothing() {
            String token = "access-token";

            when(jwtService.isRefreshToken(token)).thenReturn(false);

            userService.logout(token);

            verify(jwtService, never()).extractJti(any());
            verify(refreshTokenRepository, never()).findByJti(any());
        }

        @Test
        @DisplayName("Logout, якщо токен відсутній у БД, завершується без помилок (порожній Optional)")
        void logout_TokenNotFoundInDb_DoesNotThrow() {
            String refreshToken = "valid-refresh-token";
            String jti = "non-existent-jti";

            when(jwtService.isRefreshToken(refreshToken)).thenReturn(true);
            when(jwtService.extractJti(refreshToken)).thenReturn(jti);
            when(refreshTokenRepository.findByJti(jti)).thenReturn(Optional.empty());

            userService.logout(refreshToken);

            verify(refreshTokenRepository, times(1)).findByJti(jti);
        }

        @Test
        @DisplayName("Logout, якщо виникає виняток під час перевірки токена (покриття catch блоку)")
        void logout_ExceptionInJwtService_EntersCatchBlock() {
            String refreshToken = "malformed-token";

            when(jwtService.isRefreshToken(refreshToken)).thenThrow(new RuntimeException("Parsing error"));

            userService.logout(refreshToken);

            verify(refreshTokenRepository, never()).findByJti(any());
        }
    }

    @Nested
    @DisplayName("Отримання та оновлення профілю")
    class ProfileTests {

        @Test
        @DisplayName("Успішне отримання профілю користувача")
        void getUserProfile_Success() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "user@gmail.com", "pass", UserRole.AUTHOR, "User Display");

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.of(user));

            UserResponse response = userService.getUserProfile(userId);

            assertThat(response.userId()).isEqualTo(userId);
            assertThat(response.displayName()).isEqualTo("User Display");
            assertThat(response.role()).isEqualTo(UserRole.AUTHOR);
            assertThat(response.bio()).isEqualTo("Bio text");
        }

        @Test
        @DisplayName("Помилка отримання профілю, якщо користувача не знайдено")
        void getUserProfile_UserNotFound_ThrowsException() {
            UUID userId = UUID.randomUUID();
            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getUserProfile(userId))
                    .isInstanceOf(UserNotFoundException.class);
        }

        @Test
        @DisplayName("Успішне отримання поточного профілю користувача")
        void getCurrentUser_Success() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "user@gmail.com", "pass", UserRole.AUTHOR, "User Display");

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.of(user));

            CurrentUserResponse response = userService.getCurrentUser(userId);

            assertThat(response.userId()).isEqualTo(userId);
            assertThat(response.email()).isEqualTo("user@gmail.com");
            assertThat(response.displayName()).isEqualTo("User Display");
            assertThat(response.role()).isEqualTo(UserRole.AUTHOR);
            assertThat(response.bio()).isEqualTo("Bio text");
        }

        @Test
        @DisplayName("Помилка отримання поточного профілю користувача, якщо користувача не знайдено")
        void getCurrentUser_UserNotFound_ThrowsException() {
            UUID userId = UUID.randomUUID();
            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getCurrentUser(userId))
                    .isInstanceOf(UserNotFoundException.class);
        }

        @Test
        @DisplayName("Успішне оновлення даних профілю без зміни аватарки")
        void updateUserProfile_WithoutAvatar_KeepsCurrentAvatar() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "user@gmail.com", "pass", UserRole.AUTHOR, "Old Name");
            String oldKey = user.getProfile().getAvatarKey();
            UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("New Name", "New Bio", "en-US");

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.of(user));
            when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

            UserResponse response = userService.updateUserProfile(asUser(userId), updateRequest, null);

            assertThat(response.displayName()).isEqualTo("New Name");
            assertThat(response.bio()).isEqualTo("New Bio");
            assertThat(response.avatarUrl()).isEqualTo("/api/v1/users/" + userId + "/avatar");
            assertThat(response.preferredLocale()).isEqualTo("en-US");
            assertThat(user.getProfile().getAvatarKey()).isEqualTo(oldKey);

            verify(userRepository, times(1)).saveAndFlush(user);
            verifyNoInteractions(avatarStorageService);
        }

        @Test
        @DisplayName("Оновлення профілю з новою аватаркою: новий файл завантажується, старий видаляється після коміту")
        void updateUserProfile_WithAvatar_ReplacesAvatar() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "user@gmail.com", "pass", UserRole.AUTHOR, "Old Name");
            String oldKey = user.getProfile().getAvatarKey();
            String newKey = "unibook/avatars/" + userId + "/new.webp";
            MockMultipartFile avatar = new MockMultipartFile("avatar", "new.webp", "image/webp", new byte[]{1, 2});
            UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("New Name", null, "en-US");

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.of(user));
            when(avatarStorageService.upload(userId, avatar)).thenReturn(newKey);
            when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

            userService.updateUserProfile(asUser(userId), updateRequest, avatar);

            assertThat(user.getProfile().getAvatarKey()).isEqualTo(newKey);
            verify(avatarStorageService).validate(avatar);
            verify(avatarStorageService).deleteAfterCommit(oldKey);
            verify(avatarStorageService, never()).deleteQuietly(any());
        }

        @Test
        @DisplayName("Якщо збереження профілю падає - нова аватарка видаляється, стара залишається")
        void updateUserProfile_SaveFails_DeletesNewAvatar() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "user@gmail.com", "pass", UserRole.AUTHOR, "Old Name");
            String newKey = "unibook/avatars/" + userId + "/new.png";
            MockMultipartFile avatar = new MockMultipartFile("avatar", "new.png", "image/png", new byte[]{1});
            UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("New Name", null, "en-US");

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.of(user));
            when(avatarStorageService.upload(userId, avatar)).thenReturn(newKey);
            when(userRepository.saveAndFlush(any(User.class))).thenThrow(new IllegalStateException("db down"));

            assertThatThrownBy(() -> userService.updateUserProfile(asUser(userId), updateRequest, avatar))
                    .isInstanceOf(IllegalStateException.class);

            verify(avatarStorageService).deleteQuietly(newKey);
            verify(avatarStorageService, never()).deleteAfterCommit(any());
        }

        @Test
        @DisplayName("Порожня частина avatar при оновленні профілю не змінює аватарку")
        void updateUserProfile_EmptyAvatarPart_KeepsCurrentAvatar() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "user@gmail.com", "pass", UserRole.AUTHOR, "Old Name");
            String oldKey = user.getProfile().getAvatarKey();
            MockMultipartFile emptyAvatar = new MockMultipartFile("avatar", "", "application/octet-stream", new byte[0]);

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.of(user));
            when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

            userService.updateUserProfile(asUser(userId), new UserProfileUpdateRequest("New Name", null, "uk"), emptyAvatar);

            assertThat(user.getProfile().getAvatarKey()).isEqualTo(oldKey);
            verifyNoInteractions(avatarStorageService);
        }

        @Test
        @DisplayName("Помилка оновлення профілю, якщо користувача не знайдено")
        void updateUserProfile_UserNotFound_ThrowsException() {
            UUID userId = UUID.randomUUID();
            UserProfileUpdateRequest updateRequest = new UserProfileUpdateRequest("New Name", null, "en-US");

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.updateUserProfile(asUser(userId), updateRequest, null))
                    .isInstanceOf(UserNotFoundException.class);

            verify(userRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Отримання аватарки користувача зі сховища")
        void getAvatar_Success() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "user@gmail.com", "pass", UserRole.AUTHOR, "Name");
            AvatarContent content = new AvatarContent(new ByteArrayInputStream(new byte[]{1}), "image/png");

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.of(user));
            when(avatarStorageService.load(user.getProfile().getAvatarKey())).thenReturn(content);

            assertThat(userService.getAvatar(userId)).isSameAs(content);
        }

        @Test
        @DisplayName("404, якщо у користувача немає аватарки")
        void getAvatar_NoAvatar_ThrowsAvatarNotFound() {
            UUID userId = UUID.randomUUID();
            User user = buildUser(userId, "user@gmail.com", "pass", UserRole.AUTHOR, "Name");
            user.getProfile().setAvatarKey(null);

            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.of(user));

            assertThatThrownBy(() -> userService.getAvatar(userId))
                    .isInstanceOf(AvatarNotFoundException.class);
            verifyNoInteractions(avatarStorageService);
        }

        @Test
        @DisplayName("404, якщо користувача не знайдено при отриманні аватарки")
        void getAvatar_UserNotFound_ThrowsException() {
            UUID userId = UUID.randomUUID();
            when(userRepository.findByIdWithProfile(userId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getAvatar(userId))
                    .isInstanceOf(UserNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("Створення, фільтрація та видалення користувачів")
    class StaffFilterAndDeleteTests {

        @Test
        @DisplayName("Успішне створення співробітника адміністратором")
        void createStaff_Success() {
            StaffRequest request = new StaffRequest(
                    "editor@unibook.com", "securePass", UserRole.EDITOR, "Editor John", "Head of Editing", "uk-UA"
            );
            UUID generatedId = UUID.randomUUID();
            User savedUser = buildUser(generatedId, request.email(), request.password(), UserRole.EDITOR, request.displayName());

            when(userRepository.existsByEmail(request.email())).thenReturn(false);
            when(userRepository.save(any(User.class))).thenReturn(savedUser);

            UserResponse response = userService.createStaff(request);

            assertThat(response).isNotNull();
            assertThat(response.userId()).isEqualTo(generatedId);
            assertThat(response.role()).isEqualTo(UserRole.EDITOR);
            assertThat(response.displayName()).isEqualTo("Editor John");

            verify(userRepository, times(1)).save(any(User.class));
        }

        @Test
        @DisplayName("Помилка створення співробітника, якщо пошта вже зайнята")
        void createStaff_EmailAlreadyExists_ThrowsException() {
            StaffRequest request = new StaffRequest(
                    "editor@unibook.com", "securePass", UserRole.EDITOR, "Editor John", "Head of Editing", "uk-UA"
            );

            when(userRepository.existsByEmail(request.email())).thenReturn(true);

            assertThatThrownBy(() -> userService.createStaff(request))
                    .isInstanceOf(EmailAlreadyExistsException.class)
                    .hasMessageContaining("вже існує");

            verify(userRepository, never()).save(any());
        }

        @Test
        @DisplayName("Отримання користувачів за заданою роллю з підвантаженням профілю")
        void getUsers_FilteredByRole() {
            UUID id = UUID.randomUUID();
            User user = buildUser(id, "editor@unibook.com", "pass", UserRole.EDITOR, "Editor John");

            when(userRepository.findByRoleWithProfile(UserRole.EDITOR)).thenReturn(List.of(user));

            List<UserResponse> result = userService.getUsers(UserRole.EDITOR);

            assertThat(result).hasSize(1);
            assertThat(result.getFirst().role()).isEqualTo(UserRole.EDITOR);
            assertThat(result.getFirst().displayName()).isEqualTo("Editor John");

            verify(userRepository, never()).findAllWithProfile();
        }

        @Test
        @DisplayName("Повертає порожній список, якщо за роллю не знайдено жодного користувача")
        void getUsers_EmptyResult_ReturnsEmptyList() {
            when(userRepository.findByRoleWithProfile(UserRole.ADMIN)).thenReturn(List.of());

            List<UserResponse> result = userService.getUsers(UserRole.ADMIN);

            assertThat(result).isNotNull().isEmpty();
        }

        @Test
        @DisplayName("Отримання всіх користувачів з профілями, якщо роль не передано")
        void getUsers_AllUsers_WhenRoleIsNull() {
            UUID id = UUID.randomUUID();
            User user = buildUser(id, "user@gmail.com", "pass", UserRole.AUTHOR, "Author One");

            when(userRepository.findAllWithProfile()).thenReturn(List.of(user));

            List<UserResponse> result = userService.getUsers(null);

            assertThat(result).hasSize(1);
            assertThat(result.getFirst().displayName()).isEqualTo("Author One");

            verify(userRepository, times(1)).findAllWithProfile();
        }

        @Test
        @DisplayName("Успішне видалення користувача за ID (також видаляються всі його токени)")
        void deleteUser_Success() {
            UUID userId = UUID.randomUUID();
            when(userRepository.existsById(userId)).thenReturn(true);

            userService.deleteUser(userId);

            verify(refreshTokenRepository, times(1)).deleteAllByUserId(userId);
            verify(userRepository, times(1)).deleteById(userId);
        }

        @Test
        @DisplayName("Помилка видалення, якщо користувача з таким ID не існує")
        void deleteUser_NotFound_ThrowsException() {
            UUID userId = UUID.randomUUID();
            when(userRepository.existsById(userId)).thenReturn(false);

            assertThatThrownBy(() -> userService.deleteUser(userId))
                    .isInstanceOf(UserNotFoundException.class);

            verify(refreshTokenRepository, never()).deleteAllByUserId(any());
            verify(userRepository, never()).deleteById(any());
        }
    }
}