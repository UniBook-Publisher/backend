package com.unibook.publisher.identity.service;

import com.unibook.publisher.common.exception.badrequest.FileIsEmptyException;
import com.unibook.publisher.common.exception.badrequest.FileTooLargeException;
import com.unibook.publisher.common.exception.badrequest.InvalidFileTypeException;
import com.unibook.publisher.common.exception.storage.FileReadException;
import com.unibook.publisher.common.exception.storage.FileStorageException;
import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.identity.entity.response.AvatarContent;
import com.unibook.publisher.storage.FileStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AvatarStorageServiceTest {

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private AppLogger logger;

    @InjectMocks
    private AvatarStorageService avatarStorageService;

    @Test
    @DisplayName("Валідні зображення .jpg, .png, .webp до 2 МБ проходять перевірку")
    void validate_ValidImages_Pass() {
        assertThatCode(() -> avatarStorageService.validate(new MockMultipartFile("avatar", "a.jpg", "image/jpeg", new byte[]{1})))
                .doesNotThrowAnyException();
        assertThatCode(() -> avatarStorageService.validate(new MockMultipartFile("avatar", "a.PNG", "image/png", new byte[]{1})))
                .doesNotThrowAnyException();
        assertThatCode(() -> avatarStorageService.validate(
                new MockMultipartFile("avatar", "a.webp", "image/webp", new byte[(int) AvatarStorageService.MAX_AVATAR_SIZE])))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Порожній файл відхиляється")
    void validate_EmptyFile_Throws() {
        MockMultipartFile avatar = new MockMultipartFile("avatar", "a.png", "image/png", new byte[0]);
        assertThatThrownBy(() -> avatarStorageService.validate(avatar)).isInstanceOf(FileIsEmptyException.class);
    }

    @Test
    @DisplayName("Файл більший за 2 МБ відхиляється")
    void validate_TooLarge_Throws() {
        MockMultipartFile avatar = new MockMultipartFile("avatar", "a.png", "image/png", new byte[(int) AvatarStorageService.MAX_AVATAR_SIZE + 1]);
        assertThatThrownBy(() -> avatarStorageService.validate(avatar)).isInstanceOf(FileTooLargeException.class);
    }

    @Test
    @DisplayName("Непідтримуваний Content-Type або розширення відхиляються")
    void validate_WrongTypeOrExtension_Throws() {
        MockMultipartFile gif = new MockMultipartFile("avatar", "a.gif", "image/gif", new byte[]{1});
        MockMultipartFile fakePng = new MockMultipartFile("avatar", "a.exe", "image/png", new byte[]{1});
        MockMultipartFile noExtension = new MockMultipartFile("avatar", "avatar", "image/png", new byte[]{1});

        assertThatThrownBy(() -> avatarStorageService.validate(gif)).isInstanceOf(InvalidFileTypeException.class);
        assertThatThrownBy(() -> avatarStorageService.validate(fakePng)).isInstanceOf(InvalidFileTypeException.class);
        assertThatThrownBy(() -> avatarStorageService.validate(noExtension)).isInstanceOf(InvalidFileTypeException.class);
    }

    @Test
    @DisplayName("Аватарка завантажується за ключем avatars/{userId}/{uuid}.ext")
    void upload_UsesAvatarKeyFormat() {
        UUID userId = UUID.randomUUID();
        MockMultipartFile avatar = new MockMultipartFile("avatar", "Me.PNG", "image/png", new byte[]{1, 2, 3});
        when(fileStorageService.put(anyString(), any(InputStream.class), eq(3L), eq("image/png")))
                .thenAnswer(invocation -> "unibook/" + invocation.getArgument(0));

        String key = avatarStorageService.upload(userId, avatar);

        assertThat(key).matches("unibook/avatars/" + userId + "/[0-9a-f-]{36}\\.png");
    }

    @Test
    @DisplayName("Тип вмісту аватарки визначається за розширенням ключа")
    void load_ResolvesContentTypeByExtension() {
        InputStream stream = new ByteArrayInputStream(new byte[]{1});
        when(fileStorageService.get("unibook/avatars/u/a.webp")).thenReturn(stream);

        AvatarContent content = avatarStorageService.load("unibook/avatars/u/a.webp");

        assertThat(content.contentType()).isEqualTo("image/webp");
        assertThat(content.stream()).isSameAs(stream);
    }

    @Test
    @DisplayName("Помилка видалення зі сховища не пробрасується")
    void deleteQuietly_StorageError_IsSwallowed() {
        doThrow(new FileStorageException("k")).when(fileStorageService).delete("k");

        assertThatCode(() -> avatarStorageService.deleteQuietly("k")).doesNotThrowAnyException();
        avatarStorageService.deleteQuietly(null);

        verify(fileStorageService, times(1)).delete(any());
    }

    @Test
    @DisplayName("Без активної транзакції старий файл видаляється одразу")
    void deleteAfterCommit_WithoutTransaction_DeletesImmediately() {
        avatarStorageService.deleteAfterCommit("old-key");
        avatarStorageService.deleteAfterCommit(null);

        verify(fileStorageService, times(1)).delete("old-key");
    }

    @Test
    @DisplayName("Відсутній Content-Type, назва файлу або розширення відхиляються")
    void validate_MissingContentTypeOrFilename_Throws() {
        MockMultipartFile noContentType = new MockMultipartFile("avatar", "a.png", null, new byte[]{1});
        MultipartFile noFilename = mock(MultipartFile.class);
        when(noFilename.getSize()).thenReturn(1L);
        when(noFilename.getContentType()).thenReturn("image/png");
        MockMultipartFile trailingDot = new MockMultipartFile("avatar", "a.", "image/png", new byte[]{1});

        assertThatThrownBy(() -> avatarStorageService.validate(noContentType)).isInstanceOf(InvalidFileTypeException.class);
        assertThatThrownBy(() -> avatarStorageService.validate(noFilename))
                .isInstanceOf(InvalidFileTypeException.class)
                .hasMessageContaining("Назва файлу");
        assertThatThrownBy(() -> avatarStorageService.validate(trailingDot)).isInstanceOf(InvalidFileTypeException.class);
    }

    @Test
    @DisplayName("Помилка читання файлу при завантаженні перетворюється на FileReadException")
    void upload_ReadError_ThrowsFileReadException() throws IOException {
        MultipartFile avatar = mock(MultipartFile.class);
        when(avatar.getOriginalFilename()).thenReturn("a.png");
        when(avatar.getInputStream()).thenThrow(new IOException("broken stream"));

        assertThatThrownBy(() -> avatarStorageService.upload(UUID.randomUUID(), avatar))
                .isInstanceOf(FileReadException.class);
        verifyNoInteractions(fileStorageService);
    }

    @Test
    @DisplayName("Ключ без розширення віддається як application/octet-stream")
    void load_KeyWithoutExtension_UsesOctetStream() {
        when(fileStorageService.get("avatars/u/raw")).thenReturn(new ByteArrayInputStream(new byte[]{1}));

        assertThat(avatarStorageService.load("avatars/u/raw").contentType()).isEqualTo("application/octet-stream");
    }

    @Test
    @DisplayName("В активній транзакції старий файл видаляється лише після коміту")
    void deleteAfterCommit_InTransaction_DeletesAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            avatarStorageService.deleteAfterCommit("old-key");
            verify(fileStorageService, never()).delete(any());

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(fileStorageService).delete("old-key");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
