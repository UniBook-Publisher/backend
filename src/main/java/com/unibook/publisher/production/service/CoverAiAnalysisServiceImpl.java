package com.unibook.publisher.production.service;

import com.unibook.publisher.common.audit.AuditAction;
import com.unibook.publisher.common.exception.badrequest.FileIsEmptyException;
import com.unibook.publisher.common.exception.badrequest.InvalidFileTypeException;
import com.unibook.publisher.common.exception.notfound.ManuscriptNotFoundException;
import com.unibook.publisher.common.exception.storage.FileReadException;
import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.production.entity.CoverAiAnalysis;
import com.unibook.publisher.production.entity.Genre;
import com.unibook.publisher.production.entity.Manuscript;
import com.unibook.publisher.production.entity.response.CoverAiAnalysisResponse;
import com.unibook.publisher.production.entity.response.CoverAnalysisResult;
import com.unibook.publisher.production.repository.CoverAiAnalysisRepository;
import com.unibook.publisher.production.repository.ManuscriptRepository;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class CoverAiAnalysisServiceImpl implements CoverAiAnalysisService {

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp"
    );

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".webp"
    );

    private static final String FALLBACK_VERDICT = "MANUAL_REVIEW_REQUIRED";

    private final ChatClient coverAnalysisChatClient;
    private final CoverAiAnalysisRepository coverAiAnalysisRepository;
    private final ManuscriptRepository manuscriptRepository;
    private final AppLogger logger;

    public CoverAiAnalysisServiceImpl(
            ChatClient coverAnalysisChatClient,
            CoverAiAnalysisRepository coverAiAnalysisRepository,
            ManuscriptRepository manuscriptRepository,
            AppLogger logger
    ) {
        this.coverAnalysisChatClient = coverAnalysisChatClient;
        this.coverAiAnalysisRepository = coverAiAnalysisRepository;
        this.manuscriptRepository = manuscriptRepository;
        this.logger = logger;
    }

    @Override
    @Transactional
    @AuditAction("ANALYZE_COVER_AI")
    @PreAuthorize("hasAnyRole('DESIGNER', 'EDITOR', 'CHIEF_EDITOR', 'ADMIN')")
    public CoverAiAnalysisResponse analyzeCover(
            MultipartFile file,
            UUID manuscriptId,
            AuthenticatedUser currentUser
    ) {
        if (file == null || file.isEmpty())
            throw new FileIsEmptyException();


        String contentType = file.getContentType();
        String originalFilename = file.getOriginalFilename();
        validateImageFile(contentType, originalFilename);

        Manuscript manuscript = manuscriptId == null
                ? null
                : manuscriptRepository.findById(manuscriptId)
                        .orElseThrow(() -> new ManuscriptNotFoundException(manuscriptId));

        byte[] imageBytes = readBytes(file, originalFilename);
        String normalizedContentType = contentType.toLowerCase(Locale.ROOT);
        ByteArrayResource imageResource = new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return originalFilename;
            }
        };

        String userPrompt = buildUserPrompt(manuscript);
        long startNanos = System.nanoTime();
        boolean fallback = false;
        CoverAnalysisResult result;

        try {
            result = coverAnalysisChatClient.prompt()
                    .user(userSpec -> userSpec
                            .text(userPrompt)
                            .media(MimeTypeUtils.parseMimeType(normalizedContentType), imageResource))
                    .call()
                    .entity(CoverAnalysisResult.class);

            if (result == null)
                throw new IllegalStateException("AI-модель повернула порожній результат");
        } catch (Exception ex) {
            logger.warn("AI-аналіз обкладинки '{}' не вдався, застосовано fallback", originalFilename, ex);
            result = buildFallbackResult();
            fallback = true;
        }

        long processingTimeMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        String verdict = isBlank(result.verdict()) ? "NEEDS_REVISION" : result.verdict().trim();
        String typographyFeedback = isBlank(result.typographyFeedback())
                ? "Коментар щодо типографіки відсутній."
                : result.typographyFeedback().trim();
        String summary = isBlank(result.summary())
                ? "Висновок відсутній."
                : result.summary().trim();
        String recommendationsText = result.recommendations() == null || result.recommendations().isEmpty()
                ? ""
                : String.join("\n", result.recommendations());

        CoverAiAnalysis saved = coverAiAnalysisRepository.save(new CoverAiAnalysis(
                currentUser.id(),
                manuscriptId,
                originalFilename,
                normalizedContentType,
                verdict,
                result.qualityScore(),
                typographyFeedback,
                summary,
                recommendationsText,
                fallback,
                processingTimeMs,
                Instant.now()
        ));

        return CoverAiAnalysisResponse.from(saved);
    }

    @Override
    @PreAuthorize("hasAnyRole('ADMIN')")
    public List<CoverAiAnalysisResponse> getAnalysisHistory(String verdict) {
        List<CoverAiAnalysis> analyses = isBlank(verdict)
                ? coverAiAnalysisRepository.findAllByOrderByCreatedAtDesc()
                : coverAiAnalysisRepository.findByVerdictOrderByCreatedAtDesc(verdict.trim());

        return analyses.stream()
                .map(CoverAiAnalysisResponse::from)
                .toList();
    }

    private String buildUserPrompt(Manuscript manuscript) {
        if (manuscript == null)
            return "Проаналізуй наданий макет книжкової обкладинки та надай структурований висновок.";

        String genres = manuscript.getGenres().stream()
                .map(Genre::getGenreName)
                .sorted()
                .collect(Collectors.joining(", "));
        String genresPart = genres.isBlank() ? "не вказано" : genres;

        return "Проаналізуй наданий макет книжкової обкладинки для книги \"" + manuscript.getTitle()
                + "\" (жанри: " + genresPart + "). Анотація: " + manuscript.getAnnotation()
                + ". Оціни відповідність обкладинки темі й жанру книги та надай структурований висновок.";
    }

    private CoverAnalysisResult buildFallbackResult() {
        return new CoverAnalysisResult(
                FALLBACK_VERDICT,
                0,
                "Автоматична оцінка типографіки тимчасово недоступна.",
                "Сервіс AI-аналізу тимчасово недоступний або повернув некоректний формат. Рекомендується ручна перевірка макета.",
                List.of("Виконайте ручну перевірку контрастності заголовка, полів обрізу та технічної якості зображення.")
        );
    }

    private byte[] readBytes(MultipartFile file, String originalFilename) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            logger.warn("Проблема читання файлу {}", originalFilename, ex);
            throw new FileReadException(originalFilename, ex);
        }
    }

    private void validateImageFile(String contentType, String originalFilename) {
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase(Locale.ROOT)))
            throw new InvalidFileTypeException(
                    "Некоректний тип файлу: " + contentType + ". Дозволені лише зображення (JPEG, PNG, WEBP)"
            );

        if (isBlank(originalFilename))
            throw new InvalidFileTypeException("Назва файлу не може бути порожньою");

        String extension = extractExtension(originalFilename).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new InvalidFileTypeException(
                    "Непідтримуване розширення файлу: " + extension + ". Дозволені: " + ALLOWED_EXTENSIONS
            );
        }
    }

    private String extractExtension(String filename) {
        int lastIndexOfDot = filename.lastIndexOf('.');
        if (lastIndexOfDot == -1 || lastIndexOfDot == filename.length() - 1) {
            throw new InvalidFileTypeException("Файл не містить валідного розширення");
        }
        return filename.substring(lastIndexOfDot);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
