package com.unibook.publisher.production.controller;

import com.unibook.publisher.production.entity.response.FileUrlResponse;
import com.unibook.publisher.storage.FileStorageService;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/storage")
public class StorageController {

    private final FileStorageService fileStorageService;

    public StorageController(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @GetMapping("/files/url")
    public ResponseEntity<FileUrlResponse> getPresignedUrl(@RequestParam("path") String path) {
        String url = fileStorageService.getPresignedUrl(path);
        return ResponseEntity.ok(new FileUrlResponse(url));
    }

    @GetMapping("/raw") // Використовуємо як аналог getPresignedUrl для локальних файлів
    public ResponseEntity<InputStreamResource> getRawFile(@RequestParam("path") String path) {
        InputStream inputStream = fileStorageService.get(path);
        String filename = extractFilename(path);
        MediaType mediaType = resolveMediaType(filename);

        ContentDisposition contentDisposition = ContentDisposition.inline()
                .filename(filename, StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .body(new InputStreamResource(inputStream));
    }

    private MediaType resolveMediaType(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".md") || lower.endsWith(".txt"))
            return new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);

        MediaType mediaType = MediaTypeFactory.getMediaType(filename)
                .orElse(MediaType.APPLICATION_OCTET_STREAM);

        if ("text".equalsIgnoreCase(mediaType.getType()) && mediaType.getCharset() == null)
            return new MediaType(mediaType, StandardCharsets.UTF_8);

        return mediaType;
    }

    private String extractFilename(String path) {
        return path.contains("/") ? path.substring(path.lastIndexOf("/") + 1) : path;
    }
}