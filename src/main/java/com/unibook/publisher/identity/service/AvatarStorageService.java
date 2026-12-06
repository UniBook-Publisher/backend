package com.unibook.publisher.identity.service;

import com.unibook.publisher.common.exception.badrequest.FileIsEmptyException;
import com.unibook.publisher.common.exception.badrequest.FileTooLargeException;
import com.unibook.publisher.common.exception.badrequest.InvalidFileTypeException;
import com.unibook.publisher.common.exception.storage.FileReadException;
import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.transaction.TransactionCallbacks;
import com.unibook.publisher.identity.entity.response.AvatarContent;
import com.unibook.publisher.storage.FileStorageService;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
public class AvatarStorageService {
    static final long MAX_AVATAR_SIZE = 2L * 1024 * 1024;

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp"
    );

    private static final Map<String, String> CONTENT_TYPES_BY_EXTENSION = Map.of(
            ".jpg", "image/jpeg",
            ".jpeg", "image/jpeg",
            ".png", "image/png",
            ".webp", "image/webp"
    );

    private final FileStorageService fileStorageService;
    private final AppLogger logger;

    public AvatarStorageService(FileStorageService fileStorageService, AppLogger logger) {
        this.fileStorageService = fileStorageService;
        this.logger = logger;
    }

    public void validate(MultipartFile avatar) {
        if (avatar.isEmpty())
            throw new FileIsEmptyException();

        if (avatar.getSize() > MAX_AVATAR_SIZE)
            throw new FileTooLargeException(MAX_AVATAR_SIZE);

        String contentType = avatar.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase()))
            throw new InvalidFileTypeException(
                    "Некоректний тип файлу: " + contentType + ". Дозволені лише зображення (JPEG, PNG, WEBP)"
            );

        String extension = extractExtension(avatar.getOriginalFilename());
        if (!CONTENT_TYPES_BY_EXTENSION.containsKey(extension))
            throw new InvalidFileTypeException(
                    "Непідтримуване розширення файлу: " + extension + ". Дозволені: .jpg, .png, .webp"
            );
    }

    public String upload(UUID userId, MultipartFile avatar) {
        String key = String.format("avatars/%s/%s%s", userId, UUID.randomUUID(), extractExtension(avatar.getOriginalFilename()));

        try (InputStream stream = avatar.getInputStream()) {
            return fileStorageService.put(key, stream, avatar.getSize(), avatar.getContentType());
        } catch (IOException e) {
            logger.warn("Проблема читання файлу {}", avatar.getOriginalFilename(), e);
            throw new FileReadException(avatar.getOriginalFilename(), e);
        }
    }

    public AvatarContent load(String avatarKey) {
        int lastIndexOfDot = avatarKey.lastIndexOf('.');
        String extension = lastIndexOfDot == -1 ? "" : avatarKey.substring(lastIndexOfDot).toLowerCase();
        String contentType = CONTENT_TYPES_BY_EXTENSION.getOrDefault(extension, "application/octet-stream");
        return new AvatarContent(fileStorageService.get(avatarKey), contentType);
    }

    public void deleteQuietly(String avatarKey) {
        if (avatarKey == null)
            return;

        try {
            fileStorageService.delete(avatarKey);
        } catch (Exception e) {
            logger.warn("Не вдалося видалити аватарку {} з MinIO", avatarKey, e);
        }
    }

    // Старий файл видаляємо лише після успішного коміту, щоб не втратити його при відкаті транзакції
    public void deleteAfterCommit(String avatarKey) {
        if (avatarKey == null)
            return;

        TransactionCallbacks.runAfterCommit(() -> deleteQuietly(avatarKey));
    }

    private String extractExtension(String filename) {
        if (filename == null)
            throw new InvalidFileTypeException("Назва файлу не може бути порожньою");

        int lastIndexOfDot = filename.lastIndexOf('.');
        if (lastIndexOfDot == -1 || lastIndexOfDot == filename.length() - 1)
            throw new InvalidFileTypeException("Файл не містить валідного розширення");

        return filename.substring(lastIndexOfDot).toLowerCase();
    }
}
