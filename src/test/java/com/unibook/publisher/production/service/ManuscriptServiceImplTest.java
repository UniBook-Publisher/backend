package com.unibook.publisher.production.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.event.*;
import com.unibook.publisher.common.exception.badrequest.FileIsEmptyException;
import com.unibook.publisher.common.exception.badrequest.FileTooLargeException;
import com.unibook.publisher.common.exception.badrequest.InvalidFileTypeException;
import com.unibook.publisher.common.exception.business.FileUploadException;
import com.unibook.publisher.common.exception.notfound.GenreNotFoundException;
import com.unibook.publisher.common.exception.notfound.ManuscriptNotFoundException;
import com.unibook.publisher.common.exception.security.ForbiddenActionException;
import com.unibook.publisher.common.exception.state.InvalidStateTransitionException;
import com.unibook.publisher.common.exception.storage.FileReadException;
import com.unibook.publisher.common.exception.storage.FileStorageException;
import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.identity.api.UserLookupService;
import com.unibook.publisher.identity.api.UserSummary;
import com.unibook.publisher.production.entity.Genre;
import com.unibook.publisher.production.entity.Manuscript;
import com.unibook.publisher.production.entity.TeamAssignment;
import com.unibook.publisher.production.entity.request.*;
import com.unibook.publisher.production.entity.response.ManuscriptResponse;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import com.unibook.publisher.production.repository.GenreRepository;
import com.unibook.publisher.production.repository.ManuscriptRepository;
import com.unibook.publisher.storage.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.*;

import static com.unibook.publisher.testutil.TestUsers.asUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ManuscriptServiceImplTest {

    @Mock
    private ManuscriptRepository manuscriptRepository;

    @Mock
    private ApplicationEventPublisher publisher;

    @Mock
    private TeamAssignmentService teamAssignmentService;

    @Mock
    private UserLookupService userLookupService;

    @Mock
    private GenreRepository genreRepository;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private AppLogger logger;

    @InjectMocks
    private ManuscriptServiceImpl manuscriptService;

    @Test
    void getMyManuscripts_StatusAuthor_Success() {
        UUID authorId = UUID.randomUUID();
        AuthenticatedUser authorUser = asUserWithRole(authorId, UserRole.AUTHOR);

        Manuscript manuscript1 = new Manuscript(
                UUID.randomUUID(),
                "Назва 1",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );

        Manuscript manuscript2 = new Manuscript(
                UUID.randomUUID(),
                "Назва 2",
                authorId,
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );

        when(manuscriptRepository.findByAuthorIdWithGenres(authorId)).thenReturn(List.of(manuscript1, manuscript2));

        UserSummary authorSummary = new UserSummary(
                authorId,
                "Author",
                "author@gmail.com",
                UserRole.AUTHOR,
                "https://avatar.url/default.png"
        );
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        List<ManuscriptResponse> response = manuscriptService.getMyManuscripts(authorUser, ManuscriptStatus.SUBMITTED);

        assertThat(response).hasSize(1);
        assertThat(response.getFirst().status()).isEqualTo(ManuscriptStatus.SUBMITTED);
        assertEquals("Author", response.getFirst().authorDisplayName());

        verify(manuscriptRepository, times(1)).findByAuthorIdWithGenres(authorId);
        verify(manuscriptRepository, never()).findByAssignedUserIdWithGenres(any());
        verify(manuscriptRepository, never()).findAllWithGenres();
        verify(userLookupService, times(1)).findAllByIds(Set.of(authorId));
    }

    @Test
    void getMyManuscripts_StatusEditor_Success() {
        UUID editorId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        AuthenticatedUser editorUser = asUserWithRole(editorId, UserRole.EDITOR);

        Manuscript manuscript = new Manuscript(
                UUID.randomUUID(),
                "Назва",
                authorId,
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );

        when(manuscriptRepository.findByAssignedUserIdWithGenres(editorId)).thenReturn(List.of(manuscript));

        UserSummary authorSummary = new UserSummary(
                authorId,
                "Author",
                "author@gmail.com",
                UserRole.AUTHOR,
                "https://avatar.url/default.png"
        );
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        List<ManuscriptResponse> response = manuscriptService.getMyManuscripts(editorUser, null);

        assertThat(response).hasSize(1);
        assertEquals("Author", response.get(0).authorDisplayName());

        verify(manuscriptRepository, times(1)).findByAssignedUserIdWithGenres(editorId);
        verify(manuscriptRepository, never()).findByAuthorIdWithGenres(any());
    }

    @Test
    void getMyManuscripts_StatusDesigner_Success() {
        UUID designerId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        AuthenticatedUser designerUser = asUserWithRole(designerId, UserRole.DESIGNER);

        Manuscript manuscript = new Manuscript(
                UUID.randomUUID(),
                "Назва",
                authorId,
                ManuscriptStatus.IN_DESIGN,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );

        when(manuscriptRepository.findByAssignedUserIdWithGenres(designerId)).thenReturn(List.of(manuscript));

        UserSummary authorSummary = new UserSummary(
                authorId,
                "Author",
                "author@gmail.com",
                UserRole.AUTHOR,
                "https://avatar.url/default.png"
        );
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        List<ManuscriptResponse> response = manuscriptService.getMyManuscripts(designerUser, null);

        assertThat(response).hasSize(1);
        assertEquals("Author", response.getFirst().authorDisplayName());

        verify(manuscriptRepository, times(1)).findByAssignedUserIdWithGenres(designerId);
        verify(manuscriptRepository, never()).findByAuthorIdWithGenres(any());
    }

    @Test
    void getMyManuscripts_ChiefEditor_Success() {
        UUID chiefEditorId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        AuthenticatedUser chiefEditorUser = asUserWithRole(chiefEditorId, UserRole.CHIEF_EDITOR);

        Manuscript manuscript = new Manuscript(
                UUID.randomUUID(),
                "Назва",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );

        when(manuscriptRepository.findAllWithGenres()).thenReturn(List.of(manuscript));
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Collections.emptyMap());

        List<ManuscriptResponse> result = manuscriptService.getMyManuscripts(chiefEditorUser, null);

        assertThat(result).hasSize(1);
        verify(manuscriptRepository, times(1)).findAllWithGenres();
    }

    @Test
    void getMyManuscripts_WithTeamAssignmentsAndNullUserIds_MapsTeamProperly() {
        UUID chiefEditorId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        UUID m1Id = UUID.randomUUID();
        UUID m2Id = UUID.randomUUID();
        Instant now = Instant.now();

        Manuscript m1 = new Manuscript(m1Id, "Книга 1", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url1", now);
        Manuscript m2 = new Manuscript(m2Id, "Книга 2", null, ManuscriptStatus.SUBMITTED, Set.of(), "Анотація", "url2", now);

        TeamAssignment editorAssignment = new TeamAssignment(UUID.randomUUID(), m1, editorId, UserRole.EDITOR, now);
        TeamAssignment nullUserAssignment = new TeamAssignment(UUID.randomUUID(), m1, null, UserRole.DESIGNER, now);

        when(manuscriptRepository.findAllWithGenres()).thenReturn(List.of(m1, m2));
        when(teamAssignmentService.getAssignmentsForManuscripts(List.of(m1Id, m2Id)))
                .thenReturn(List.of(editorAssignment, nullUserAssignment));

        UserSummary authorSummary = new UserSummary(authorId, "Автор Книги", "a@gmail.com", UserRole.AUTHOR, "avatar.png");
        UserSummary editorSummary = new UserSummary(editorId, "Редактор Книги", "e@gmail.com", UserRole.EDITOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId, editorId)))
                .thenReturn(new HashMap<>(Map.of(authorId, authorSummary, editorId, editorSummary)));

        List<ManuscriptResponse> result = manuscriptService.getMyManuscripts(asUserWithRole(chiefEditorId, UserRole.CHIEF_EDITOR), null);

        assertEquals(2, result.size());
        assertEquals("Автор Книги", result.getFirst().authorDisplayName());
        assertNotNull(result.getFirst().assignedEditor());
        assertEquals("Редактор Книги", result.getFirst().assignedEditor().displayName());
        assertNotNull(result.get(0).assignedDesigner());
        assertNull(result.get(0).assignedDesigner().userId());
        assertNull(result.get(1).authorDisplayName());
    }

    @Test
    void getMyManuscripts_AllNullAuthorsAndNoAssignments_SkipsUserLookup() {
        UUID chiefEditorId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                UUID.randomUUID(),
                "Без автора",
                null,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );

        when(manuscriptRepository.findAllWithGenres()).thenReturn(List.of(manuscript));

        List<ManuscriptResponse> result = manuscriptService.getMyManuscripts(asUserWithRole(chiefEditorId, UserRole.CHIEF_EDITOR), null);

        assertEquals(1, result.size());
        assertNull(result.getFirst().authorDisplayName());
        verifyNoInteractions(userLookupService);
    }

    @Test
    void submitManuscript_Success() {
        UUID authorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();

        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest(
                "Гаррі Поттер",
                "Анотація до книги Гаррі Поттер",
                List.of(UUID.randomUUID())
        );
        MockMultipartFile draft = new MockMultipartFile("draft", "harry.pdf", "application/pdf", new byte[]{1, 2, 3});

        Manuscript pending = new Manuscript(
                manuscriptId,
                request.title(),
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                request.annotation(),
                null,
                Instant.now()
        );
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenReturn(pending);
        when(fileStorageService.put(startsWith(authorId + "/" + manuscriptId + "/drafts/"), any(), eq(3L), eq("application/pdf")))
                .thenAnswer(invocation -> "unibook/" + invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "Джоан Роулінг", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptResponse response = manuscriptService.submitManuscript(asUser(authorId), request, draft);
        assertNotNull(response);
        assertEquals(manuscriptId, response.manuscriptId());
        assertEquals("Гаррі Поттер", response.title());
        assertEquals(ManuscriptStatus.SUBMITTED, response.status());
        assertEquals("Джоан Роулінг", response.authorDisplayName());
        assertThat(pending.getDraftFileUrl())
                .startsWith("unibook/" + authorId + "/" + manuscriptId + "/drafts/")
                .endsWith(".pdf");

        verify(genreRepository, times(1)).findAllById(request.genreIds());
        verify(manuscriptRepository, times(2)).saveAndFlush(any(Manuscript.class));
        verify(publisher, times(1)).publishEvent(any(ManuscriptSubmittedEvent.class));
    }

    @Test
    void submitManuscript_MissingDraft_ThrowsFileIsEmpty() {
        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest("Назва", "Анотація", List.of(UUID.randomUUID()));
        MockMultipartFile empty = new MockMultipartFile("draft", "draft.pdf", "application/pdf", new byte[0]);

        assertThrows(FileIsEmptyException.class, () -> manuscriptService.submitManuscript(asUser(UUID.randomUUID()), request, null));
        assertThrows(FileIsEmptyException.class, () -> manuscriptService.submitManuscript(asUser(UUID.randomUUID()), request, empty));
        verifyNoInteractions(manuscriptRepository, fileStorageService);
    }

    @Test
    void submitManuscript_UnsupportedExtension_ThrowsInvalidFileType() {
        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest("Назва", "Анотація", List.of(UUID.randomUUID()));
        MockMultipartFile draft = new MockMultipartFile("draft", "draft.exe", "application/octet-stream", new byte[]{1});

        assertThrows(InvalidFileTypeException.class, () -> manuscriptService.submitManuscript(asUser(UUID.randomUUID()), request, draft));
        verifyNoInteractions(manuscriptRepository, fileStorageService);
    }

    @Test
    void submitManuscript_DraftTooLarge_ThrowsFileTooLarge() {
        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest("Назва", "Анотація", List.of(UUID.randomUUID()));
        MockMultipartFile draft = new MockMultipartFile("draft", "draft.txt", "text/plain", new byte[10 * 1024 * 1024 + 1]);

        assertThrows(FileTooLargeException.class, () -> manuscriptService.submitManuscript(asUser(UUID.randomUUID()), request, draft));
        verifyNoInteractions(manuscriptRepository, fileStorageService);
    }

    @Test
    void submitManuscript_UploadFails_PropagatesExceptionForRollback() {
        UUID authorId = UUID.randomUUID();
        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest("Назва", "Анотація", List.of(UUID.randomUUID()));
        Manuscript pending = new Manuscript(UUID.randomUUID(), "Назва", authorId, ManuscriptStatus.SUBMITTED, Set.of(), "Анотація", "", Instant.now());

        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenReturn(pending);
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenThrow(new FileStorageException("draft.txt"));

        assertThrows(FileStorageException.class, () -> manuscriptService.submitManuscript(asUser(authorId), request, draftFile()));
        verify(manuscriptRepository, times(1)).saveAndFlush(any(Manuscript.class));
        verify(fileStorageService, never()).delete(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void submitManuscript_DbFails_DeletesUploadedDraft() {
        UUID authorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest("Назва", "Анотація", List.of(UUID.randomUUID()));
        MockMultipartFile draft = new MockMultipartFile("draft", "draft.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", new byte[]{1});
        Manuscript pending = new Manuscript(manuscriptId, "Назва", authorId, ManuscriptStatus.SUBMITTED, Set.of(), "Анотація", null, Instant.now());

        when(manuscriptRepository.saveAndFlush(any(Manuscript.class)))
                .thenReturn(pending)
                .thenThrow(new IllegalStateException("db down"));
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/draft-key.docx");

        assertThrows(FileUploadException.class, () -> manuscriptService.submitManuscript(asUser(authorId), request, draft));
        verify(fileStorageService).delete("unibook/draft-key.docx");
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void approveManuscript_Submitted_Success() {
        UUID manuscriptId = UUID.randomUUID();
        UUID chiefEditorId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "Аліса",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Опис до книги Аліса",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(manuscriptRepository.save(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "Автор Аліси", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptApprovalRequest request = new ManuscriptApprovalRequest(editorId);
        ManuscriptResponse response = manuscriptService.approveManuscript(manuscriptId, asUser(chiefEditorId), request);
        assertNotNull(response);
        assertEquals(ManuscriptStatus.IN_PROGRESS, response.status());
        assertEquals("Автор Аліси", response.authorDisplayName());

        verify(manuscriptRepository, times(1)).save(any(Manuscript.class));
        verify(publisher, times(1)).publishEvent(any(ManuscriptApprovedEvent.class));
        verify(teamAssignmentService, times(1)).assign(manuscriptId, editorId, UserRole.EDITOR);
        verify(publisher, times(1)).publishEvent(any(WorkerAssignedEvent.class));
    }

    @Test
    void approveManuscript_Postponed_Success() {
        UUID manuscriptId = UUID.randomUUID();
        UUID chiefEditorId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "Аліса",
                authorId,
                ManuscriptStatus.POSTPONED,
                Set.of(),
                "Опис до книги Аліса",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(manuscriptRepository.save(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "Автор Аліси", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptApprovalRequest request = new ManuscriptApprovalRequest(editorId);
        ManuscriptResponse response = manuscriptService.approveManuscript(manuscriptId, asUser(chiefEditorId), request);
        assertNotNull(response);
        assertEquals(ManuscriptStatus.IN_PROGRESS, response.status());
        assertEquals("Автор Аліси", response.authorDisplayName());

        verify(manuscriptRepository, times(1)).save(any(Manuscript.class));
        verify(publisher, times(1)).publishEvent(any(ManuscriptApprovedEvent.class));
        verify(teamAssignmentService, times(1)).assign(manuscriptId, editorId, UserRole.EDITOR);
        verify(publisher, times(1)).publishEvent(any(WorkerAssignedEvent.class));
    }

    @Test
    void approveManuscript_InvalidStateException() {
        UUID manuscriptId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "Аліса",
                UUID.randomUUID(),
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Опис до книги Аліса",
                "url", Instant.now()
        );
        ManuscriptApprovalRequest request = new ManuscriptApprovalRequest(randomUserId);

        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.of(manuscript));

        AuthenticatedUser randomUser = asUser(randomUserId);
        assertThrows(InvalidStateTransitionException.class, () -> manuscriptService.approveManuscript(manuscriptId, randomUser, request));

        verify(teamAssignmentService, never()).assign(any(), any(), any());
        verify(manuscriptRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void approveManuscript_ResourceNotFoundException() {
        UUID manuscriptId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        ManuscriptApprovalRequest request = new ManuscriptApprovalRequest(randomUserId);

        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.empty());

        AuthenticatedUser randomUser = asUser(randomUserId);
        assertThrows(ManuscriptNotFoundException.class, () -> manuscriptService.approveManuscript(manuscriptId, randomUser, request));

        verify(manuscriptRepository, times(1)).findByIdWithGenres(manuscriptId);
        verify(manuscriptRepository, never()).save(any());
    }

    @Test
    void rejectManuscript_Submitted_Success() {
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID chiefEditorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "451 градус по Фаренгейту",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Опис до книги 451 градус по Фаренгейту",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(manuscriptRepository.save(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "Автор", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptRejectionRequest request = new ManuscriptRejectionRequest("Причина");
        ManuscriptResponse response = manuscriptService.rejectManuscript(manuscriptId, asUser(chiefEditorId), request);
        assertNotNull(response);
        assertEquals(ManuscriptStatus.REJECTED, response.status());

        verify(manuscriptRepository, times(1)).save(any(Manuscript.class));
        verify(publisher, times(1)).publishEvent(any(ManuscriptRejectedEvent.class));
    }

    @Test
    void rejectManuscript_Postponed_Success() {
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID chiefEditorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "451 градус по Фаренгейту",
                authorId,
                ManuscriptStatus.POSTPONED,
                Set.of(),
                "Опис до книги 451 градус по Фаренгейту",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(manuscriptRepository.save(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "Автор", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptRejectionRequest request = new ManuscriptRejectionRequest("Причина");
        ManuscriptResponse response = manuscriptService.rejectManuscript(manuscriptId, asUser(chiefEditorId), request);
        assertNotNull(response);
        assertEquals(ManuscriptStatus.REJECTED, response.status());

        verify(manuscriptRepository, times(1)).save(any(Manuscript.class));
        verify(publisher, times(1)).publishEvent(any(ManuscriptRejectedEvent.class));
    }

    @Test
    void rejectManuscript_InvalidStateException() {
        UUID manuscriptId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "451 градус по Фаренгейту",
                UUID.randomUUID(),
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Опис до книги 451 градус по Фаренгейту",
                "url",
                Instant.now()
        );
        UUID randomUserId = UUID.randomUUID();
        ManuscriptRejectionRequest request = new ManuscriptRejectionRequest("Причина");
        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.of(manuscript));

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(InvalidStateTransitionException.class, () -> manuscriptService.rejectManuscript(manuscriptId, randomUserUser, request));

        verify(manuscriptRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void rejectManuscript_ResourceNotFoundException() {
        UUID manuscriptId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        ManuscriptRejectionRequest request = new ManuscriptRejectionRequest("Причина");

        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ManuscriptNotFoundException.class, () -> manuscriptService.rejectManuscript(manuscriptId, randomUserUser, request));

        verify(manuscriptRepository, times(1)).findByIdWithGenres(manuscriptId);
        verify(manuscriptRepository, never()).save(any());
    }

    @Test
    void postponeManuscript_Success() {
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID chiefEditorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "451 градус по Фаренгейту",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Опис до книги 451 градус по Фаренгейту",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(manuscriptRepository.save(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "Автор", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptPostponementRequest request = new ManuscriptPostponementRequest("Коментар");
        ManuscriptResponse response = manuscriptService.postponeManuscript(manuscriptId, asUser(chiefEditorId), request);
        assertNotNull(response);
        assertEquals(ManuscriptStatus.POSTPONED, response.status());

        verify(manuscriptRepository, times(1)).save(any(Manuscript.class));
        verify(publisher, times(1)).publishEvent(any(ManuscriptPostponedEvent.class));
    }

    @Test
    void postponeManuscript_InvalidStateException() {
        UUID manuscriptId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "451 градус по Фаренгейту",
                UUID.randomUUID(),
                ManuscriptStatus.REJECTED,
                Set.of(),
                "Опис до книги 451 градус по Фаренгейту",
                "url",
                Instant.now()
        );
        UUID randomUserId = UUID.randomUUID();
        ManuscriptPostponementRequest request = new ManuscriptPostponementRequest("Коментар");

        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.of(manuscript));

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(InvalidStateTransitionException.class, () -> manuscriptService.postponeManuscript(manuscriptId, randomUserUser, request));

        verify(manuscriptRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void postponeManuscript_ResourceNotFoundException() {
        UUID manuscriptId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        ManuscriptPostponementRequest request = new ManuscriptPostponementRequest("Коментар");

        when(manuscriptRepository.findByIdWithGenres(manuscriptId)).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ManuscriptNotFoundException.class, () -> manuscriptService.postponeManuscript(manuscriptId, randomUserUser, request));

        verify(manuscriptRepository, times(1)).findByIdWithGenres(manuscriptId);
        verify(manuscriptRepository, never()).save(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void getManuscriptById_StaffRoles_Success() {
        UUID id = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                id,
                "451 градус по Фаренгейту",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Опис до книги 451 градус по Фаренгейту",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));

        UserSummary authorSummary = new UserSummary(authorId, "Автор", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        for (UserRole staffRole : List.of(UserRole.CHIEF_EDITOR, UserRole.ACCOUNTANT, UserRole.ADMIN)) {
            ManuscriptResponse response = manuscriptService.getManuscriptById(id, asUserWithRole(UUID.randomUUID(), staffRole));
            assertNotNull(response);
            assertEquals("451 градус по Фаренгейту", response.title());
            assertEquals("Автор", response.authorDisplayName());
        }

        verify(manuscriptRepository, times(3)).findByIdWithGenres(id);
    }

    @Test
    void getManuscriptById_Author_OwnManuscript_WithTeam_Success() {
        UUID id = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        Instant now = Instant.now();

        Manuscript manuscript = new Manuscript(
                id,
                "Книга автора",
                authorId,
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Анотація",
                "url",
                now
        );
        TeamAssignment editorAssignment = new TeamAssignment(UUID.randomUUID(), manuscript, editorId, UserRole.EDITOR, now);
        TeamAssignment nullUserAssignment = new TeamAssignment(UUID.randomUUID(), manuscript, null, UserRole.DESIGNER, now);

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(teamAssignmentService.getAssignmentsForManuscript(id)).thenReturn(List.of(editorAssignment, nullUserAssignment));

        UserSummary authorSummary = new UserSummary(authorId, "Автор", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        UserSummary editorSummary = new UserSummary(editorId, "Редактор", "editor@gmail.com", UserRole.EDITOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId, editorId)))
                .thenReturn(new HashMap<>(Map.of(authorId, authorSummary, editorId, editorSummary)));

        ManuscriptResponse response = manuscriptService.getManuscriptById(id, asUserWithRole(authorId, UserRole.AUTHOR));

        assertEquals("Книга автора", response.title());
        assertNotNull(response.assignedEditor());
        assertEquals("Редактор", response.assignedEditor().displayName());
        assertNotNull(response.assignedDesigner());
        assertNull(response.assignedDesigner().userId());
    }

    @Test
    void getManuscriptById_Author_ForeignManuscript_ThrowsForbidden() {
        UUID id = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID otherAuthorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                id,
                "Чужа книга",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));

        AuthenticatedUser otherAuthor = asUserWithRole(otherAuthorId, UserRole.AUTHOR);
        assertThrows(ForbiddenActionException.class, () -> manuscriptService.getManuscriptById(id, otherAuthor));
    }

    @Test
    void getManuscriptById_AssignedEditorAndDesigner_Success() {
        UUID id = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        UUID designerId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                id,
                "Книга в роботі",
                null,
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(teamAssignmentService.isUserAssigned(id, editorId)).thenReturn(true);
        when(teamAssignmentService.isUserAssigned(id, designerId)).thenReturn(true);

        ManuscriptResponse editorResponse = manuscriptService.getManuscriptById(id, asUserWithRole(editorId, UserRole.EDITOR));
        ManuscriptResponse designerResponse = manuscriptService.getManuscriptById(id, asUserWithRole(designerId, UserRole.DESIGNER));

        assertEquals("Книга в роботі", editorResponse.title());
        assertEquals("Книга в роботі", designerResponse.title());
        verifyNoInteractions(userLookupService);
    }

    @Test
    void getManuscriptById_UnassignedEditorAndDesigner_ThrowsForbidden() {
        UUID id = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        UUID designerId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                id,
                "Закрита книга",
                UUID.randomUUID(),
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Анотація",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(teamAssignmentService.isUserAssigned(id, editorId)).thenReturn(false);
        when(teamAssignmentService.isUserAssigned(id, designerId)).thenReturn(false);

        AuthenticatedUser unassignedEditor = asUserWithRole(editorId, UserRole.EDITOR);
        AuthenticatedUser unassignedDesigner = asUserWithRole(designerId, UserRole.DESIGNER);

        assertThrows(ForbiddenActionException.class, () -> manuscriptService.getManuscriptById(id, unassignedEditor));
        assertThrows(ForbiddenActionException.class, () -> manuscriptService.getManuscriptById(id, unassignedDesigner));
    }

    @Test
    void getManuscriptsById_ResourceNotFoundException() {
        UUID id = UUID.randomUUID();
        AuthenticatedUser chiefEditor = asUserWithRole(UUID.randomUUID(), UserRole.CHIEF_EDITOR);

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.empty());
        assertThrows(ManuscriptNotFoundException.class, () -> manuscriptService.getManuscriptById(id, chiefEditor));
        verify(manuscriptRepository, times(1)).findByIdWithGenres(id);
    }

    @Test
    void getManuscripts_NullStatus_Success() {
        UUID authorId1 = UUID.randomUUID();
        UUID authorId2 = UUID.randomUUID();
        Manuscript manuscript1 = new Manuscript(
                UUID.randomUUID(),
                "Аліса",
                authorId1,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Опис до книги Аліса",
                "url1",
                Instant.now()
        );
        Manuscript manuscript2 = new Manuscript(
                UUID.randomUUID(),
                "Гаррі Поттер",
                authorId2,
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Опис до книги Гаррі Поттер",
                "url2",
                Instant.now()
        );
        when(manuscriptRepository.findAllWithGenres()).thenReturn(List.of(manuscript1, manuscript2));
        when(userLookupService.findAllByIds(Set.of(authorId1, authorId2))).thenReturn(Collections.emptyMap());

        List<ManuscriptResponse> manuscripts = manuscriptService.getManuscripts(null);
        assertNotNull(manuscripts);
        assertEquals(2, manuscripts.size());
        assertEquals("Аліса", manuscripts.get(0).title());
        assertEquals("Гаррі Поттер", manuscripts.get(1).title());

        verify(manuscriptRepository, times(1)).findAllWithGenres();
    }

    @Test
    void getManuscripts_WithStatus_Success() {
        UUID authorId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                UUID.randomUUID(),
                "Аліса",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Опис до книги Аліса",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByStatusWithGenres(ManuscriptStatus.SUBMITTED)).thenReturn(List.of(manuscript));
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Collections.emptyMap());

        List<ManuscriptResponse> manuscripts = manuscriptService.getManuscripts(ManuscriptStatus.SUBMITTED);
        assertNotNull(manuscripts);
        assertEquals(1, manuscripts.size());
        assertEquals("Аліса", manuscripts.getFirst().title());

        verify(manuscriptRepository, times(1)).findByStatusWithGenres(ManuscriptStatus.SUBMITTED);
    }

    @Test
    void getManuscriptsForUser_Author_Success() {
        UUID authorId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                UUID.randomUUID(),
                "Аліса",
                authorId,
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Опис до книги Аліса",
                "url",
                Instant.now()
        );
        when(manuscriptRepository.findByAuthorIdWithGenres(authorId)).thenReturn(List.of(manuscript));
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Collections.emptyMap());

        List<ManuscriptResponse> manuscripts = manuscriptService.getManuscriptsForUser(authorId, UserRole.AUTHOR);

        assertEquals(1, manuscripts.size());
        assertEquals("Аліса", manuscripts.getFirst().title());
        verify(manuscriptRepository, times(1)).findByAuthorIdWithGenres(authorId);
        verify(teamAssignmentService, never()).getManuscriptIdsForUser(any(), any());
        verify(manuscriptRepository, never()).findAllByIdWithGenres(any());
    }

    @Test
    void getManuscriptsForUser_Author_Empty() {
        UUID authorId = UUID.randomUUID();
        when(manuscriptRepository.findByAuthorIdWithGenres(authorId)).thenReturn(List.of());

        List<ManuscriptResponse> manuscripts = manuscriptService.getManuscriptsForUser(authorId, UserRole.AUTHOR);

        assertTrue(manuscripts.isEmpty());
        verify(manuscriptRepository, times(1)).findByAuthorIdWithGenres(authorId);
    }

    @Test
    void getManuscriptsForUser_Editor_Success() {
        UUID editorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "Гаррі Поттер",
                authorId,
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Опис до книги Гаррі Поттер",
                "url",
                Instant.now()
        );
        List<UUID> ids = List.of(manuscriptId);
        when(teamAssignmentService.getManuscriptIdsForUser(editorId, UserRole.EDITOR)).thenReturn(ids);
        when(manuscriptRepository.findAllByIdWithGenres(ids)).thenReturn(List.of(manuscript));
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Collections.emptyMap());

        List<ManuscriptResponse> manuscripts = manuscriptService.getManuscriptsForUser(editorId, UserRole.EDITOR);

        assertEquals(1, manuscripts.size());
        assertEquals(manuscriptId, manuscripts.getFirst().manuscriptId());
        verify(teamAssignmentService, times(1)).getManuscriptIdsForUser(editorId, UserRole.EDITOR);
        verify(manuscriptRepository, times(1)).findAllByIdWithGenres(ids);
        verify(manuscriptRepository, never()).findByAuthorIdWithGenres(any());
    }

    @Test
    void getManuscriptsForUser_Designer_Success() {
        UUID designerId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(
                manuscriptId,
                "451 градус по Фаренгейту",
                authorId,
                ManuscriptStatus.IN_PROGRESS,
                Set.of(),
                "Опис до книги 451 градус по Фаренгейту",
                "url",
                Instant.now()
        );
        List<UUID> ids = List.of(manuscriptId);
        when(teamAssignmentService.getManuscriptIdsForUser(designerId, UserRole.DESIGNER)).thenReturn(ids);
        when(manuscriptRepository.findAllByIdWithGenres(ids)).thenReturn(List.of(manuscript));
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Collections.emptyMap());

        List<ManuscriptResponse> manuscripts = manuscriptService.getManuscriptsForUser(designerId, UserRole.DESIGNER);

        assertEquals(1, manuscripts.size());
        assertEquals("451 градус по Фаренгейту", manuscripts.getFirst().title());
        verify(teamAssignmentService, times(1)).getManuscriptIdsForUser(designerId, UserRole.DESIGNER);
        verify(manuscriptRepository, times(1)).findAllByIdWithGenres(ids);
    }

    @Test
    void getManuscriptsForUser_NoAssignments_ReturnsEmpty() {
        UUID editorId = UUID.randomUUID();
        when(teamAssignmentService.getManuscriptIdsForUser(editorId, UserRole.EDITOR)).thenReturn(List.of());

        List<ManuscriptResponse> manuscripts = manuscriptService.getManuscriptsForUser(editorId, UserRole.EDITOR);

        assertTrue(manuscripts.isEmpty());
        verify(teamAssignmentService, times(1)).getManuscriptIdsForUser(editorId, UserRole.EDITOR);
        verify(manuscriptRepository, never()).findAllByIdWithGenres(any());
        verify(manuscriptRepository, never()).findByAuthorIdWithGenres(any());
    }

    @Test
    void updateManuscript_Success() {
        UUID id = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID genreId1 = UUID.randomUUID();
        UUID genreId2 = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                id,
                "Стара назва",
                authorId,
                ManuscriptStatus.SUBMITTED,
                new HashSet<>(),
                "Стара анотація",
                "old-url",
                Instant.now()
        );

        Genre genre1 = new Genre(genreId1, "Фантастика");
        Genre genre2 = new Genre(genreId2, "Детектив");

        ManuscriptUpdateRequest request = new ManuscriptUpdateRequest(
                "Нова назва",
                "Нова анотація",
                Set.of(genreId1, genreId2)
        );

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(genreRepository.findAllById(request.genreIds())).thenReturn(List.of(genre1, genre2));
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "Автор", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptResponse response = manuscriptService.updateManuscript(id, request, null);

        assertNotNull(response);
        assertEquals("Нова назва", response.title());
        assertEquals(2, response.genres().size());
        assertEquals("old-url", manuscript.getDraftFileUrl());

        verify(manuscriptRepository, times(1)).findByIdWithGenres(id);
        verify(genreRepository, times(1)).findAllById(request.genreIds());
        verify(manuscriptRepository, times(1)).saveAndFlush(any(Manuscript.class));
        verifyNoInteractions(fileStorageService);
    }

    @Test
    void updateManuscript_WithNewDraft_ReplacesDraftFile() {
        UUID id = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID genreId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(id, "Стара назва", authorId, ManuscriptStatus.SUBMITTED,
                new HashSet<>(), "Стара анотація", "unibook/old-draft.pdf", Instant.now());
        ManuscriptUpdateRequest request = new ManuscriptUpdateRequest("Нова назва", "Нова анотація", Set.of(genreId));
        MockMultipartFile draft = new MockMultipartFile("draft", "v2.md", "text/markdown", new byte[]{1, 2});

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(genreRepository.findAllById(request.genreIds())).thenReturn(List.of(new Genre(genreId, "Фантастика")));
        when(fileStorageService.put(startsWith(authorId + "/" + id + "/drafts/"), any(), eq(2L), eq("text/markdown")))
                .thenReturn("unibook/new-draft.md");
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        manuscriptService.updateManuscript(id, request, draft);

        assertEquals("unibook/new-draft.md", manuscript.getDraftFileUrl());
        verify(fileStorageService).delete("unibook/old-draft.pdf");
        verify(fileStorageService, never()).delete("unibook/new-draft.md");
    }

    @Test
    void updateManuscript_DbFails_DeletesNewDraftAndKeepsOld() {
        UUID id = UUID.randomUUID();
        UUID genreId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(id, "Стара назва", UUID.randomUUID(), ManuscriptStatus.SUBMITTED,
                new HashSet<>(), "Стара анотація", "unibook/old-draft.pdf", Instant.now());
        ManuscriptUpdateRequest request = new ManuscriptUpdateRequest("Нова назва", "Нова анотація", Set.of(genreId));
        MockMultipartFile draft = new MockMultipartFile("draft", "v2.txt", "text/plain", new byte[]{1});

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(genreRepository.findAllById(request.genreIds())).thenReturn(List.of(new Genre(genreId, "Фантастика")));
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/new-draft.txt");
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenThrow(new IllegalStateException("db down"));

        assertThrows(FileUploadException.class, () -> manuscriptService.updateManuscript(id, request, draft));
        verify(fileStorageService).delete("unibook/new-draft.txt");
        verify(fileStorageService, never()).delete("unibook/old-draft.pdf");
    }

    @Test
    void updateManuscript_ManuscriptNotFoundException() {
        UUID id = UUID.randomUUID();
        ManuscriptUpdateRequest request = new ManuscriptUpdateRequest(
                "Нова назва",
                "Нова анотація",
                Set.of(UUID.randomUUID())
        );

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.empty());
        assertThrows(ManuscriptNotFoundException.class, () -> manuscriptService.updateManuscript(id, request, null));
        verify(manuscriptRepository, times(1)).findByIdWithGenres(id);
        verify(genreRepository, never()).findAllById(any());
        verify(manuscriptRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateManuscript_GenreNotFoundException() {
        UUID id = UUID.randomUUID();
        UUID existingGenreId = UUID.randomUUID();
        UUID missingGenreId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                id,
                "Стара назва",
                UUID.randomUUID(),
                ManuscriptStatus.SUBMITTED,
                Set.of(),
                "Стара анотація",
                "old-url",
                Instant.now()
        );

        Genre genre = new Genre(existingGenreId, "Фантастика");
        ManuscriptUpdateRequest request = new ManuscriptUpdateRequest(
                "Нова назва",
                "Нова анотація",
                Set.of(existingGenreId, missingGenreId)
        );

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(genreRepository.findAllById(request.genreIds())).thenReturn(List.of(genre));
        assertThrows(GenreNotFoundException.class, () -> manuscriptService.updateManuscript(id, request, null));
        verify(manuscriptRepository, times(1)).findByIdWithGenres(id);
        verify(genreRepository, times(1)).findAllById(request.genreIds());
        verify(manuscriptRepository, never()).saveAndFlush(any());
    }

    @Test
    void deleteManuscript_Success() {
        UUID id = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(
                id,
                "Книга",
                UUID.randomUUID(),
                ManuscriptStatus.SUBMITTED,
                new HashSet<>(),
                "Анотація",
                "url",
                Instant.now()
        );

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        manuscriptService.deleteManuscript(id);
        verify(manuscriptRepository, times(1)).findByIdWithGenres(id);
        verify(manuscriptRepository, times(1)).save(manuscript);
        verify(manuscriptRepository, times(1)).delete(manuscript);
    }

    @Test
    void deleteManuscript_ManuscriptNotFoundException() {
        UUID id = UUID.randomUUID();
        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.empty());
        assertThrows(ManuscriptNotFoundException.class, () -> manuscriptService.deleteManuscript(id));
        verify(manuscriptRepository, times(1)).findByIdWithGenres(id);
        verify(manuscriptRepository, never()).save(any());
        verify(manuscriptRepository, never()).delete(any());
    }

    @Test
    void submitManuscript_NullGenres_Success() {
        UUID authorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();

        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest(
                "Без жанрів",
                "Анотація",
                null
        );

        Manuscript saved = new Manuscript(
                manuscriptId,
                request.title(),
                authorId,
                ManuscriptStatus.SUBMITTED,
                new HashSet<>(),
                request.annotation(),
                null,
                Instant.now()
        );
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenReturn(saved);
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/draft.txt");

        UserSummary authorSummary = new UserSummary(authorId, "Автор", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptResponse response = manuscriptService.submitManuscript(asUser(authorId), request, draftFile());

        assertNotNull(response);
        assertEquals(manuscriptId, response.manuscriptId());
        assertEquals("Без жанрів", response.title());

        verify(genreRepository, never()).findAllById(any());
        verify(manuscriptRepository, times(2)).saveAndFlush(any(Manuscript.class));
        verify(publisher, times(1)).publishEvent(any(ManuscriptSubmittedEvent.class));
    }

    @Test
    void submitManuscript_EmptyGenres_Success() {
        UUID authorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();

        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest(
                "Порожній список",
                "Анотація",
                List.of()
        );

        Manuscript saved = new Manuscript(
                manuscriptId,
                request.title(),
                authorId,
                ManuscriptStatus.SUBMITTED,
                new HashSet<>(),
                request.annotation(),
                null,
                Instant.now()
        );
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenReturn(saved);
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/draft.txt");

        UserSummary authorSummary = new UserSummary(authorId, "Автор", "author@gmail.com", UserRole.AUTHOR, "avatar.png");
        when(userLookupService.findAllByIds(Set.of(authorId))).thenReturn(Map.of(authorId, authorSummary));

        ManuscriptResponse response = manuscriptService.submitManuscript(asUser(authorId), request, draftFile());

        assertNotNull(response);
        assertEquals("Порожній список", response.title());

        verify(genreRepository, never()).findAllById(any());
        verify(manuscriptRepository, times(2)).saveAndFlush(any(Manuscript.class));
        verify(publisher, times(1)).publishEvent(any(ManuscriptSubmittedEvent.class));
    }

    @Test
    void submitManuscript_InvalidContentTypeOrFilename_ThrowsInvalidFileType() {
        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest("Назва", "Анотація", List.of(UUID.randomUUID()));
        AuthenticatedUser author = asUser(UUID.randomUUID());
        MockMultipartFile noContentType = new MockMultipartFile("draft", "draft.pdf", null, new byte[]{1});
        MockMultipartFile imageAsDraft = new MockMultipartFile("draft", "draft.pdf", "image/png", new byte[]{1});
        MockMultipartFile noExtension = new MockMultipartFile("draft", "draft", "text/plain", new byte[]{1});
        MockMultipartFile trailingDot = new MockMultipartFile("draft", "draft.", "text/plain", new byte[]{1});
        MultipartFile noFilename = mock(MultipartFile.class);
        when(noFilename.getSize()).thenReturn(1L);
        when(noFilename.getContentType()).thenReturn("text/plain");

        for (MultipartFile draft : List.of(noContentType, imageAsDraft, noExtension, trailingDot, noFilename))
            assertThrows(InvalidFileTypeException.class, () -> manuscriptService.submitManuscript(author, request, draft));

        verifyNoInteractions(manuscriptRepository, fileStorageService);
    }

    @Test
    void submitManuscript_DraftReadError_ThrowsFileReadException() throws IOException {
        UUID authorId = UUID.randomUUID();
        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest("Назва", "Анотація", List.of(UUID.randomUUID()));
        MultipartFile draft = mock(MultipartFile.class);
        when(draft.getSize()).thenReturn(1L);
        when(draft.getContentType()).thenReturn("text/plain");
        when(draft.getOriginalFilename()).thenReturn("draft.txt");
        when(draft.getInputStream()).thenThrow(new IOException("broken stream"));
        Manuscript pending = new Manuscript(UUID.randomUUID(), "Назва", authorId, ManuscriptStatus.SUBMITTED, Set.of(), "Анотація", "", Instant.now());
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenReturn(pending);

        assertThrows(FileReadException.class, () -> manuscriptService.submitManuscript(asUser(authorId), request, draft));
        verifyNoInteractions(fileStorageService);
    }

    @Test
    void submitManuscript_DbFailsAndCleanupFails_StillThrowsFileUploadException() {
        UUID authorId = UUID.randomUUID();
        ManuscriptSubmissionRequest request = new ManuscriptSubmissionRequest("Назва", "Анотація", List.of(UUID.randomUUID()));
        Manuscript pending = new Manuscript(UUID.randomUUID(), "Назва", authorId, ManuscriptStatus.SUBMITTED, Set.of(), "Анотація", "", Instant.now());

        when(manuscriptRepository.saveAndFlush(any(Manuscript.class)))
                .thenReturn(pending)
                .thenThrow(new IllegalStateException("db down"));
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/draft.txt");
        doThrow(new FileStorageException("unibook/draft.txt")).when(fileStorageService).delete("unibook/draft.txt");

        assertThrows(FileUploadException.class, () -> manuscriptService.submitManuscript(asUser(authorId), request, draftFile()));
        verify(logger).warn(anyString(), eq("unibook/draft.txt"), any(FileStorageException.class));
    }

    @Test
    void updateManuscript_EmptyDraftPart_KeepsCurrentDraft() {
        UUID id = UUID.randomUUID();
        UUID genreId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(id, "Назва", UUID.randomUUID(), ManuscriptStatus.SUBMITTED,
                new HashSet<>(), "Анотація", "unibook/old-draft.pdf", Instant.now());
        MockMultipartFile emptyDraft = new MockMultipartFile("draft", "", "application/octet-stream", new byte[0]);

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(genreRepository.findAllById(Set.of(genreId))).thenReturn(List.of(new Genre(genreId, "Фантастика")));
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        manuscriptService.updateManuscript(id, new ManuscriptUpdateRequest("Нова", "Нова анотація", Set.of(genreId)), emptyDraft);

        assertEquals("unibook/old-draft.pdf", manuscript.getDraftFileUrl());
        verifyNoInteractions(fileStorageService);
    }

    @Test
    void updateManuscript_WithoutDraftDbFails_ThrowsWithoutCleanup() {
        UUID id = UUID.randomUUID();
        UUID genreId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(id, "Назва", UUID.randomUUID(), ManuscriptStatus.SUBMITTED,
                new HashSet<>(), "Анотація", "unibook/old-draft.pdf", Instant.now());

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(genreRepository.findAllById(Set.of(genreId))).thenReturn(List.of(new Genre(genreId, "Фантастика")));
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenThrow(new IllegalStateException("db down"));

        ManuscriptUpdateRequest request = new ManuscriptUpdateRequest("Нова", "Нова анотація", Set.of(genreId));
        assertThrows(FileUploadException.class, () -> manuscriptService.updateManuscript(id, request, null));
        verifyNoInteractions(fileStorageService);
    }

    @Test
    void updateManuscript_NewDraftWithoutPreviousDraft_DeletesNothing() {
        UUID id = UUID.randomUUID();
        UUID genreId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(id, "Назва", UUID.randomUUID(), ManuscriptStatus.SUBMITTED,
                new HashSet<>(), "Анотація", null, Instant.now());

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(genreRepository.findAllById(Set.of(genreId))).thenReturn(List.of(new Genre(genreId, "Фантастика")));
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/new-draft.txt");
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        manuscriptService.updateManuscript(id, new ManuscriptUpdateRequest("Нова", "Нова анотація", Set.of(genreId)), draftFile());

        assertEquals("unibook/new-draft.txt", manuscript.getDraftFileUrl());
        verify(fileStorageService, never()).delete(any());
    }

    @Test
    void updateManuscript_NewDraftInTransaction_DeletesOldDraftOnlyAfterCommit() {
        UUID id = UUID.randomUUID();
        UUID genreId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(id, "Назва", UUID.randomUUID(), ManuscriptStatus.SUBMITTED,
                new HashSet<>(), "Анотація", "unibook/old-draft.pdf", Instant.now());

        when(manuscriptRepository.findByIdWithGenres(id)).thenReturn(Optional.of(manuscript));
        when(genreRepository.findAllById(Set.of(genreId))).thenReturn(List.of(new Genre(genreId, "Фантастика")));
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/new-draft.txt");
        when(manuscriptRepository.saveAndFlush(any(Manuscript.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TransactionSynchronizationManager.initSynchronization();
        try {
            manuscriptService.updateManuscript(id, new ManuscriptUpdateRequest("Нова", "Нова анотація", Set.of(genreId)), draftFile());
            verify(fileStorageService, never()).delete(any());

            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(fileStorageService).delete("unibook/old-draft.pdf");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private MockMultipartFile draftFile() {
        return new MockMultipartFile("draft", "draft.txt", "text/plain", "Текст чернетки".getBytes());
    }

    private AuthenticatedUser asUserWithRole(UUID userId, UserRole role) {
        return new AuthenticatedUser(
                userId,
                role.name().toLowerCase() + "@gmail.com",
                "password",
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))
        );
    }
}