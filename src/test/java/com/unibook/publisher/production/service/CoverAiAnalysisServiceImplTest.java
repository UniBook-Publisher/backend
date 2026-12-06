package com.unibook.publisher.production.service;

import com.unibook.publisher.common.enums.UserRole;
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
import com.unibook.publisher.production.enums.ManuscriptStatus;
import com.unibook.publisher.production.repository.CoverAiAnalysisRepository;
import com.unibook.publisher.production.repository.ManuscriptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.unibook.publisher.testutil.TestUsers.asUser;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CoverAiAnalysisServiceImplTest {

    @Mock
    private ChatModel chatModel;

    @Mock
    private CoverAiAnalysisRepository coverAiAnalysisRepository;

    @Mock
    private ManuscriptRepository manuscriptRepository;

    @Mock
    private AppLogger logger;

    private CoverAiAnalysisServiceImpl service;

    @BeforeEach
    void setUp() {
        ChatClient chatClient = ChatClient.builder(chatModel).build();
        service = new CoverAiAnalysisServiceImpl(
                chatClient,
                coverAiAnalysisRepository,
                manuscriptRepository,
                logger
        );
    }

    @Test
    @DisplayName("Успішний мультимодальний аналіз обкладинки без прив'язки до рукопису")
    void analyzeCover_Success_WithoutManuscript() {
        UUID userId = UUID.randomUUID();
        AuthenticatedUser designer = asUser(userId, UserRole.DESIGNER);
        MockMultipartFile file = new MockMultipartFile(
                "file", "cover.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1, 2, 3}
        );

        String json = """
                {
                  "verdict": "APPROVED_FOR_REVIEW",
                  "qualityScore": 9,
                  "typographyFeedback": "Чіткий шрифт і хороший контраст.",
                  "summary": "Обкладинка готова до рецензування.",
                  "recommendations": ["Перевірити поля обрізу"]
                }
                """;
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
        when(coverAiAnalysisRepository.save(any(CoverAiAnalysis.class)))
                .thenAnswer(inv -> {
                    CoverAiAnalysis entity = inv.getArgument(0);
                    entity.setId(UUID.randomUUID());
                    return entity;
                });

        CoverAiAnalysisResponse response = service.analyzeCover(file, null, designer);

        assertNotNull(response.id());
        assertEquals(userId, response.requestedByUserId());
        assertNull(response.manuscriptId());
        assertEquals("cover.png", response.fileName());
        assertEquals("image/png", response.contentType());
        assertEquals("APPROVED_FOR_REVIEW", response.verdict());
        assertEquals(9, response.qualityScore());
        assertFalse(response.fallback());
        assertEquals(List.of("Перевірити поля обрізу"), response.recommendations());
        verify(coverAiAnalysisRepository).save(any(CoverAiAnalysis.class));
    }

    @Test
    @DisplayName("Успішний аналіз обкладинки з метаданими рукопису (назва, жанр, анотація)")
    void analyzeCover_Success_WithManuscriptContext() {
        UUID userId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        AuthenticatedUser editor = asUser(userId, UserRole.EDITOR);
        MockMultipartFile file = new MockMultipartFile(
                "file", "fantasy-cover.jpg", MediaType.IMAGE_JPEG_VALUE, new byte[]{1, 2, 3}
        );

        Genre fantasy = new Genre(UUID.randomUUID(), "Фентезі");
        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "Хроніки Вітру",
                UUID.randomUUID(),
                ManuscriptStatus.IN_DESIGN,
                Set.of(fantasy),
                "Історія про магічний світ",
                "https://example.com/draft.pdf",
                Instant.now()
        );
        when(manuscriptRepository.findById(manuscriptId)).thenReturn(Optional.of(manuscript));

        String json = """
                {
                  "verdict": "NEEDS_REVISION",
                  "qualityScore": 6,
                  "typographyFeedback": "Заголовок зливається з фоном.",
                  "summary": "Потрібно підсилити контраст назви.",
                  "recommendations": []
                }
                """;
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
        when(coverAiAnalysisRepository.save(any(CoverAiAnalysis.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        CoverAiAnalysisResponse response = service.analyzeCover(file, manuscriptId, editor);

        assertEquals(manuscriptId, response.manuscriptId());
        assertEquals("NEEDS_REVISION", response.verdict());
        assertFalse(response.fallback());

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        String promptText = promptCaptor.getValue().getContents();
        assertTrue(promptText.contains("Хроніки Вітру"));
        assertTrue(promptText.contains("Фентезі"));
        assertTrue(promptText.contains("Історія про магічний світ"));
    }

    @Test
    @DisplayName("При помилці AI-моделі повертається fallback і запис зберігається в БД")
    void analyzeCover_WhenModelThrowsException_ShouldReturnFallbackAndPersist() {
        UUID userId = UUID.randomUUID();
        AuthenticatedUser designer = asUser(userId, UserRole.DESIGNER);
        MockMultipartFile file = new MockMultipartFile(
                "file", "cover.webp", "image/webp", new byte[]{1, 2, 3}
        );

        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("API timeout"));
        when(coverAiAnalysisRepository.save(any(CoverAiAnalysis.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        CoverAiAnalysisResponse response = service.analyzeCover(file, null, designer);

        assertEquals("MANUAL_REVIEW_REQUIRED", response.verdict());
        assertEquals(0, response.qualityScore());
        assertTrue(response.fallback());
        verify(coverAiAnalysisRepository).save(any(CoverAiAnalysis.class));
        verify(logger).warn(anyString(), eq("cover.webp"), any(Exception.class));
    }

    @Test
    @DisplayName("Порожній файл викликає FileIsEmptyException")
    void analyzeCover_WhenFileEmpty_ShouldThrow() {
        AuthenticatedUser designer = asUser(UUID.randomUUID(), UserRole.DESIGNER);
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.png", MediaType.IMAGE_PNG_VALUE, new byte[0]
        );

        assertThrows(FileIsEmptyException.class, () -> service.analyzeCover(emptyFile, null, designer));
        verifyNoInteractions(chatModel, coverAiAnalysisRepository);
    }

    @Test
    @DisplayName("Непідтримуваний формат файлу викликає InvalidFileTypeException")
    void analyzeCover_WhenInvalidContentType_ShouldThrow() {
        AuthenticatedUser designer = asUser(UUID.randomUUID(), UserRole.DESIGNER);
        MockMultipartFile txtFile = new MockMultipartFile(
                "file", "notes.txt", MediaType.TEXT_PLAIN_VALUE, "hello".getBytes()
        );

        assertThrows(InvalidFileTypeException.class, () -> service.analyzeCover(txtFile, null, designer));
        verifyNoInteractions(chatModel, coverAiAnalysisRepository);
    }

    @Test
    @DisplayName("Неіснуючий manuscriptId викликає ManuscriptNotFoundException")
    void analyzeCover_WhenManuscriptNotFound_ShouldThrow() {
        AuthenticatedUser designer = asUser(UUID.randomUUID(), UserRole.DESIGNER);
        UUID missingId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile(
                "file", "cover.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1, 2, 3}
        );
        when(manuscriptRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThrows(ManuscriptNotFoundException.class, () -> service.analyzeCover(file, missingId, designer));
        verifyNoInteractions(chatModel, coverAiAnalysisRepository);
    }

    @Test
    @DisplayName("Отримання історії аналізів без фільтра повертає всі записи")
    void getAnalysisHistory_WithoutVerdict_ShouldReturnAll() {
        CoverAiAnalysis entity = new CoverAiAnalysis(
                UUID.randomUUID(), null, "cover.png", "image/png",
                "APPROVED_FOR_REVIEW", 8, "OK", "Summary", "Rec 1",
                false, 120L, Instant.now()
        );
        entity.setId(UUID.randomUUID());
        when(coverAiAnalysisRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(entity));

        List<CoverAiAnalysisResponse> result = service.getAnalysisHistory(null);

        assertEquals(1, result.size());
        assertEquals("APPROVED_FOR_REVIEW", result.getFirst().verdict());
        verify(coverAiAnalysisRepository).findAllByOrderByCreatedAtDesc();
    }

    @Test
    @DisplayName("Отримання історії аналізів із фільтром verdict викликає findByVerdictOrderByCreatedAtDesc")
    void getAnalysisHistory_WithVerdict_ShouldFilter() {
        when(coverAiAnalysisRepository.findByVerdictOrderByCreatedAtDesc("MANUAL_REVIEW_REQUIRED"))
                .thenReturn(List.of());

        List<CoverAiAnalysisResponse> result = service.getAnalysisHistory(" MANUAL_REVIEW_REQUIRED ");

        assertTrue(result.isEmpty());
        verify(coverAiAnalysisRepository).findByVerdictOrderByCreatedAtDesc("MANUAL_REVIEW_REQUIRED");
    }

    private void mockModelAnswer(String json) {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
        when(coverAiAnalysisRepository.save(any(CoverAiAnalysis.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("Порожні поля відповіді AI замінюються значеннями за замовчуванням")
    void analyzeCover_BlankModelFields_UsesDefaults() {
        MockMultipartFile file = new MockMultipartFile("file", "cover.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1});
        mockModelAnswer("""
                {
                  "verdict": "  ",
                  "qualityScore": 5,
                  "typographyFeedback": null,
                  "summary": "",
                  "recommendations": null
                }
                """);

        CoverAiAnalysisResponse response = service.analyzeCover(file, null, asUser(UUID.randomUUID(), UserRole.DESIGNER));

        assertEquals("NEEDS_REVISION", response.verdict());
        assertEquals("Коментар щодо типографіки відсутній.", response.typographyFeedback());
        assertEquals("Висновок відсутній.", response.summary());
        assertFalse(response.fallback());
    }

    @Test
    @DisplayName("Порожня (null) відповідь AI-моделі обробляється як fallback")
    void analyzeCover_NullModelResult_ReturnsFallback() {
        MockMultipartFile file = new MockMultipartFile("file", "cover.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1});
        mockModelAnswer("null");

        CoverAiAnalysisResponse response = service.analyzeCover(file, null, asUser(UUID.randomUUID(), UserRole.DESIGNER));

        assertEquals("MANUAL_REVIEW_REQUIRED", response.verdict());
        assertTrue(response.fallback());
    }

    @Test
    @DisplayName("Рукопис без жанрів формує промпт з позначкою 'не вказано'")
    void analyzeCover_ManuscriptWithoutGenres_PromptMentionsMissingGenres() {
        UUID manuscriptId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(manuscriptId, "Без жанру", UUID.randomUUID(), ManuscriptStatus.IN_DESIGN,
                Set.of(), "Анотація", "draft.pdf", Instant.now());
        when(manuscriptRepository.findById(manuscriptId)).thenReturn(Optional.of(manuscript));
        mockModelAnswer("""
                {"verdict": "APPROVED_FOR_REVIEW", "qualityScore": 8, "typographyFeedback": "OK", "summary": "OK", "recommendations": []}
                """);
        MockMultipartFile file = new MockMultipartFile("file", "cover.jpeg", MediaType.IMAGE_JPEG_VALUE, new byte[]{1});

        service.analyzeCover(file, manuscriptId, asUser(UUID.randomUUID(), UserRole.EDITOR));

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());
        assertTrue(promptCaptor.getValue().getContents().contains("жанри: не вказано"));
    }

    @Test
    @DisplayName("Відсутній Content-Type, назва файлу чи некоректне розширення викликають InvalidFileTypeException")
    void analyzeCover_InvalidFileMetadata_ShouldThrow() {
        AuthenticatedUser designer = asUser(UUID.randomUUID(), UserRole.DESIGNER);
        List<MockMultipartFile> files = List.of(
                new MockMultipartFile("file", "cover.png", null, new byte[]{1}),
                new MockMultipartFile("file", " ", MediaType.IMAGE_PNG_VALUE, new byte[]{1}),
                new MockMultipartFile("file", "cover.gif", MediaType.IMAGE_PNG_VALUE, new byte[]{1}),
                new MockMultipartFile("file", "cover", MediaType.IMAGE_PNG_VALUE, new byte[]{1}),
                new MockMultipartFile("file", "cover.", MediaType.IMAGE_PNG_VALUE, new byte[]{1})
        );

        for (MockMultipartFile file : files)
            assertThrows(InvalidFileTypeException.class, () -> service.analyzeCover(file, null, designer),
                    "file '" + file.getOriginalFilename() + "' / " + file.getContentType());

        assertThrows(FileIsEmptyException.class, () -> service.analyzeCover(null, null, designer));
        verifyNoInteractions(chatModel, coverAiAnalysisRepository);
    }

    @Test
    @DisplayName("Помилка читання байтів файлу викликає FileReadException")
    void analyzeCover_ReadError_ShouldThrowFileReadException() throws IOException {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getContentType()).thenReturn(MediaType.IMAGE_PNG_VALUE);
        when(file.getOriginalFilename()).thenReturn("cover.png");
        when(file.getBytes()).thenThrow(new IOException("broken stream"));

        AuthenticatedUser designer = asUser(UUID.randomUUID(), UserRole.DESIGNER);
        assertThrows(FileReadException.class, () -> service.analyzeCover(file, null, designer));
        verifyNoInteractions(chatModel, coverAiAnalysisRepository);
    }
}
