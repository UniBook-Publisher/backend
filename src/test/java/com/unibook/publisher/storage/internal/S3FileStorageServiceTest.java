package com.unibook.publisher.storage.internal;

import com.unibook.publisher.common.exception.notfound.FileNotFoundException;
import com.unibook.publisher.common.exception.storage.FileStorageException;
import com.unibook.publisher.common.logging.AppLogger;
import io.minio.*;
import io.minio.errors.ErrorResponseException;
import io.minio.messages.ErrorResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class S3FileStorageServiceTest {
    private S3FileStorageService storageService;
    private MinioClient client;
    private AppLogger logger;

    @BeforeEach
    void setUp() {
        client = mock(MinioClient.class);
        logger = mock(AppLogger.class);

        storageService = new S3FileStorageService(
                logger,
                client,
                "publisher"
        );
    }

    @Test
    void put_TxtFile_ForcesUtf8PlainText() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "manuscripts/file.txt",
                new ByteArrayInputStream("test".getBytes(StandardCharsets.UTF_8)),
                4,
                "application/octet-stream"
        );

        assertEquals("publisher/manuscripts/file.txt", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals("text/plain;charset=UTF-8", captor.getValue().contentType().toString());
    }

    @Test
    void put_MarkdownFile_ForcesUtf8PlainText() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "manuscripts/chapter.MD",
                new ByteArrayInputStream("# Title".getBytes(StandardCharsets.UTF_8)),
                7,
                null
        );

        assertEquals("publisher/manuscripts/chapter.MD", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals("text/plain;charset=UTF-8", captor.getValue().contentType().toString());
    }

    @Test
    void put_NullContentType_DetectsBinaryTypeFromExtension() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "covers/cover.png",
                new ByteArrayInputStream(new byte[]{1, 2, 3, 4}),
                4,
                null
        );

        assertEquals("publisher/covers/cover.png", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals("image/png", captor.getValue().contentType().toString());
    }

    @Test
    void put_BlankContentType_DetectsTextTypeAndAppendsUtf8() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "docs/page.html",
                new ByteArrayInputStream("<p>hi</p>".getBytes(StandardCharsets.UTF_8)),
                9,
                "   "
        );

        assertEquals("publisher/docs/page.html", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals("text/html;charset=UTF-8", captor.getValue().contentType().toString());
    }

    @Test
    void put_OctetStreamWithUnknownExtension_FallsBackToDefault() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "archives/data.unknownext",
                new ByteArrayInputStream(new byte[]{1, 2}),
                2,
                "application/octet-stream"
        );

        assertEquals("publisher/archives/data.unknownext", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals("application/octet-stream", captor.getValue().contentType().toString());
    }

    @Test
    void put_FactoryReturnsTextWithCharset_PreservesCharset() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        try (MockedStatic<MediaTypeFactory> mockedFactory = mockStatic(MediaTypeFactory.class)) {
            mockedFactory.when(() -> MediaTypeFactory.getMediaType("docs/custom.doc"))
                    .thenReturn(Optional.of(MediaType.parseMediaType("text/plain;charset=ISO-8859-1")));

            String result = storageService.put(
                    "docs/custom.doc",
                    new ByteArrayInputStream("test".getBytes(StandardCharsets.ISO_8859_1)),
                    4,
                    null
            );

            assertEquals("publisher/docs/custom.doc", result);
            ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
            verify(client).putObject(captor.capture());
            assertEquals("text/plain;charset=ISO-8859-1", captor.getValue().contentType().toString());
        }
    }

    @Test
    void put_ExplicitNonTextContentType_PreservesType() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "covers/photo.bin",
                new ByteArrayInputStream(new byte[]{1, 2, 3}),
                3,
                "image/jpeg"
        );

        assertEquals("publisher/covers/photo.bin", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals("image/jpeg", captor.getValue().contentType().toString());
    }

    @Test
    void put_ExplicitTextContentTypeWithoutCharset_AppendsUtf8() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "exports/report.csv",
                new ByteArrayInputStream("a,b".getBytes(StandardCharsets.UTF_8)),
                3,
                "text/csv"
        );

        assertEquals("publisher/exports/report.csv", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals("text/csv;charset=UTF-8", captor.getValue().contentType().toString());
    }

    @Test
    void put_ExplicitTextContentTypeWithCharset_PreservesCharset() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "exports/report.csv",
                new ByteArrayInputStream("a,b".getBytes(StandardCharsets.ISO_8859_1)),
                3,
                "text/csv;charset=ISO-8859-1"
        );

        assertEquals("publisher/exports/report.csv", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals("text/csv;charset=ISO-8859-1", captor.getValue().contentType().toString());
    }

    @Test
    void put_SizeLessThan0_Success() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String result = storageService.put(
                "file.txt",
                new ByteArrayInputStream("test".getBytes(StandardCharsets.UTF_8)),
                -1,
                "text/plain"
        );

        assertEquals("publisher/file.txt", result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(client).putObject(captor.capture());
        assertEquals(10L * 1024 * 1024, captor.getValue().partSize());
    }

    @Test
    void put_FileStorageException() throws Exception {
        when(client.putObject(any(PutObjectArgs.class))).thenThrow(new RuntimeException());

        InputStream input = new ByteArrayInputStream("test".getBytes(StandardCharsets.UTF_8));
        assertThrows(
                FileStorageException.class,
                () -> storageService.put(
                        "file.txt",
                        input,
                        4,
                        "text/plain"
                )
        );
    }

    @Test
    void get_Success() throws Exception {
        GetObjectResponse response = mock(GetObjectResponse.class);
        when(client.getObject(any(GetObjectArgs.class))).thenReturn(response);
        InputStream result = storageService.get("file.txt");
        assertEquals(response, result);
    }

    @Test
    void get_WhenNoSuchKey_ThrowsFileNotFoundException() throws Exception {
        ErrorResponseException exception = mock(ErrorResponseException.class);
        ErrorResponse error = mock(ErrorResponse.class);

        when(exception.errorResponse()).thenReturn(error);
        when(error.code()).thenReturn("NoSuchKey");
        when(client.getObject(any(GetObjectArgs.class))).thenThrow(exception);
        assertThrows(FileNotFoundException.class, () -> storageService.get("file.txt"));
    }

    @Test
    void get_WhenRuntimeException_ThrowsFileStorageException() throws Exception {
        when(client.getObject(any(GetObjectArgs.class))).thenThrow(new RuntimeException());
        assertThrows(FileStorageException.class, () -> storageService.get("publisher/file.txt"));
    }

    @Test
    void exists_Success() throws Exception {
        StatObjectResponse response = mock(StatObjectResponse.class);
        when(client.statObject(any(StatObjectArgs.class))).thenReturn(response);
        assertTrue(storageService.exists("file.txt"));
    }

    @Test
    void exists_WhenNoSuchKey_ReturnsFalse() throws Exception {
        ErrorResponseException exception = mock(ErrorResponseException.class);
        ErrorResponse error = mock(ErrorResponse.class);

        when(exception.errorResponse()).thenReturn(error);
        when(error.code()).thenReturn("NoSuchKey");
        when(client.statObject(any(StatObjectArgs.class))).thenThrow(exception);
        assertFalse(storageService.exists("file.txt"));
    }

    @Test
    void exists_FileStorageException_WhenNotNoSuchKey() throws Exception {
        ErrorResponseException exception = mock(ErrorResponseException.class);
        ErrorResponse error = mock(ErrorResponse.class);

        when(exception.errorResponse()).thenReturn(error);
        when(error.code()).thenReturn("OtherError");
        when(client.statObject(any(StatObjectArgs.class))).thenThrow(exception);
        assertThrows(FileStorageException.class, () -> storageService.exists("file.txt"));
    }

    @Test
    void exists_FileStorageException_WhenRuntimeException() throws Exception {
        when(client.statObject(any(StatObjectArgs.class))).thenThrow(new RuntimeException());
        assertThrows(FileStorageException.class, () -> storageService.exists("file.txt"));
    }

    @Test
    void delete_Success() {
        assertDoesNotThrow(() -> storageService.delete("file.txt"));
    }

    @Test
    void delete_FileStorageException() throws Exception {
        doThrow(new RuntimeException()).when(client).removeObject(any(RemoveObjectArgs.class));
        assertThrows(FileStorageException.class, () -> storageService.delete("file.txt"));
    }

    @Test
    void getPresignedUrl_Success() throws Exception {
        when(client.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class))).thenReturn("url");
        assertEquals("url", storageService.getPresignedUrl("file.txt"));
    }

    @Test
    void getPresignedUrl_FileStorageException() throws Exception {
        when(client.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class))).thenThrow(new RuntimeException());
        assertThrows(FileStorageException.class, () -> storageService.getPresignedUrl("file.txt"));
    }

    @Test
    void getPresignedUrl_WithBucketPrefix_Success() throws Exception {
        when(client.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class))).thenReturn("url");
        String result = storageService.getPresignedUrl("publisher/images/test.png");
        assertEquals("url", result);
    }
}