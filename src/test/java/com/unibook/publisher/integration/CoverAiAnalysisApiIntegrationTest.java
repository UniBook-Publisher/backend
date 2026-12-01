package com.unibook.publisher.integration;

import com.unibook.publisher.identity.entity.response.AuthResponse;
import com.unibook.publisher.integration.support.ApiIntegrationTestSupport;
import com.unibook.publisher.production.entity.response.CoverAiAnalysisResponse;
import com.unibook.publisher.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.core.type.TypeReference;

import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
class CoverAiAnalysisApiIntegrationTest extends ApiIntegrationTestSupport {

    private static final byte[] SAMPLE_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
    );

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void analyzeCover_ShouldCallChatModelAndPersistResultInDatabase() throws Exception {
        AuthResponse designer = login(DESIGNER_EMAIL);
        AuthResponse admin = login(ADMIN_EMAIL);

        String modelJson = """
                {
                  "verdict": "APPROVED_FOR_REVIEW",
                  "qualityScore": 9,
                  "typographyFeedback": "Заголовок добре читається та має достатній контраст.",
                  "summary": "Збалансована композиція, придатна для рецензування.",
                  "recommendations": [
                    "Перевірити відступи для друкарського обрізу (bleed)."
                  ]
                }
                """;
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(modelJson)))));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "cover-draft.png",
                MediaType.IMAGE_PNG_VALUE,
                SAMPLE_PNG
        );

        MvcResult postResult = mockMvc.perform(authorized(
                        multipart("/api/v1/covers/ai-analysis").file(file), designer))
                .andExpect(status().isOk())
                .andReturn();

        CoverAiAnalysisResponse created = read(postResult, CoverAiAnalysisResponse.class);

        assertThat(created.id()).isNotNull();
        assertThat(created.requestedByUserId()).isEqualTo(DESIGNER_ID);
        assertThat(created.fileName()).isEqualTo("cover-draft.png");
        assertThat(created.contentType()).isEqualTo(MediaType.IMAGE_PNG_VALUE);
        assertThat(created.verdict()).isEqualTo("APPROVED_FOR_REVIEW");
        assertThat(created.qualityScore()).isEqualTo(9);
        assertThat(created.fallback()).isFalse();
        assertThat(created.recommendations()).containsExactly("Перевірити відступи для друкарського обрізу (bleed).");

        assertThat(dbCount(
                "select count(*) from cover_ai_analyses where id = ? and requested_by_user_id = ? "
                        + "and file_name = ? and verdict = ? and quality_score = 9 and is_fallback = false",
                created.id(), DESIGNER_ID, "cover-draft.png", "APPROVED_FOR_REVIEW"))
                .isEqualTo(1);

        MvcResult historyResult = mockMvc.perform(authorized(
                        get("/api/v1/covers/ai-analysis").param("verdict", "APPROVED_FOR_REVIEW"), admin))
                .andExpect(status().isOk())
                .andReturn();

        List<CoverAiAnalysisResponse> history = objectMapper.readValue(
                historyResult.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );
        assertThat(history)
                .extracting(CoverAiAnalysisResponse::id)
                .contains(created.id());
    }

    @Test
    void analyzeCover_WhenModelFails_ShouldPersistFallbackResult() throws Exception {
        AuthResponse editor = login(EDITOR_EMAIL);

        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new RuntimeException("Simulated AI provider timeout"));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "broken-ai-cover.png",
                MediaType.IMAGE_PNG_VALUE,
                SAMPLE_PNG
        );

        MvcResult result = mockMvc.perform(authorized(
                        multipart("/api/v1/covers/ai-analysis").file(file), editor))
                .andExpect(status().isOk())
                .andReturn();

        CoverAiAnalysisResponse response = read(result, CoverAiAnalysisResponse.class);

        assertThat(response.verdict()).isEqualTo("MANUAL_REVIEW_REQUIRED");
        assertThat(response.qualityScore()).isZero();
        assertThat(response.fallback()).isTrue();
        assertThat(response.requestedByUserId()).isEqualTo(EDITOR_ID);

        assertThat(dbBoolean(
                "select is_fallback from cover_ai_analyses where id = ?", response.id()))
                .isTrue();
        assertThat(dbString(
                "select verdict from cover_ai_analyses where id = ?", response.id()))
                .isEqualTo("MANUAL_REVIEW_REQUIRED");
    }

    @Test
    void analyzeCover_ShouldValidateFileTypeAndUserRole() throws Exception {
        AuthResponse designer = login(DESIGNER_EMAIL);
        AuthResponse author = login(AUTHOR_EMAIL);

        MockMultipartFile invalidFile = new MockMultipartFile(
                "file",
                "notes.txt",
                MediaType.TEXT_PLAIN_VALUE,
                "not an image".getBytes()
        );

        mockMvc.perform(authorized(
                        multipart("/api/v1/covers/ai-analysis").file(invalidFile), designer))
                .andExpect(status().isBadRequest());

        MockMultipartFile validFile = new MockMultipartFile(
                "file",
                "cover.png",
                MediaType.IMAGE_PNG_VALUE,
                SAMPLE_PNG
        );

        mockMvc.perform(authorized(
                        multipart("/api/v1/covers/ai-analysis").file(validFile), author))
                .andExpect(status().isForbidden());
    }
}
