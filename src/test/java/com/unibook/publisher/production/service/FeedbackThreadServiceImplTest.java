package com.unibook.publisher.production.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.event.RevisionAddedEvent;
import com.unibook.publisher.common.event.ThreadMessageAddedEvent;
import com.unibook.publisher.common.event.ThreadOpenedEvent;
import com.unibook.publisher.common.exception.business.EmptyRevisionTextException;
import com.unibook.publisher.common.exception.business.FileUploadException;
import com.unibook.publisher.common.exception.business.InvalidQuoteException;
import com.unibook.publisher.common.exception.business.InvalidQuotePositionException;
import com.unibook.publisher.common.exception.business.ThreadNotASuggestionException;
import com.unibook.publisher.common.exception.notfound.ChapterNotFoundException;
import com.unibook.publisher.common.exception.notfound.RevisionNotFoundException;
import com.unibook.publisher.common.exception.notfound.ThreadNotFoundException;
import com.unibook.publisher.common.exception.security.ForbiddenActionException;
import com.unibook.publisher.common.exception.state.InvalidStateTransitionException;
import com.unibook.publisher.common.exception.storage.FileReadException;
import com.unibook.publisher.common.exception.storage.FileStorageException;
import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.identity.api.UserLookupService;
import com.unibook.publisher.identity.api.UserSummary;
import com.unibook.publisher.production.entity.*;
import com.unibook.publisher.production.entity.request.OpenThreadRequest;
import com.unibook.publisher.production.entity.request.ThreadMessageRequest;
import com.unibook.publisher.production.entity.response.ThreadMessageResponse;
import com.unibook.publisher.production.entity.response.ThreadResponse;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import com.unibook.publisher.production.enums.SuggestionStatus;
import com.unibook.publisher.production.enums.ThreadStatus;
import com.unibook.publisher.production.repository.*;
import com.unibook.publisher.storage.FileStorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import static com.unibook.publisher.testutil.TestUsers.asUser;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class FeedbackThreadServiceImplTest {

    @Mock
    private FeedbackThreadRepository threadRepository;

    @Mock
    private ThreadMessageRepository messageRepository;

    @Mock
    private ChapterRepository chapterRepository;

    @Mock
    private TeamAssignmentRepository teamAssignmentRepository;

    @Mock
    private RevisionRepository revisionRepository;

    @Mock
    private RevisionTextReader revisionTextReader;

    @Mock
    private UserLookupService userLookupService;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private ApplicationEventPublisher publisher;

    @Mock
    private AppLogger logger;

    @InjectMocks
    private FeedbackThreadServiceImpl threadService;

    private FeedbackThread thread(UUID id, UUID createdBy, ThreadStatus status,
                                  String suggestedText, SuggestionStatus suggestionStatus) {
        FeedbackThread thread = new FeedbackThread(
                createdBy,
                suggestedText,
                null,
                null,
                null,
                null
        );
        thread.setId(id);
        thread.setStatus(status);
        if (suggestionStatus != null)
            thread.setSuggestionStatus(suggestionStatus);

        return thread;
    }

    private Chapter chapter(UUID chapterId, Manuscript manuscript) {
        Chapter chapter = new Chapter(manuscript, "Розділ 1", 1);
        chapter.setChapterId(chapterId);
        return chapter;
    }

    private Revision revision(UUID revisionId, String fileUrl) {
        Revision revision = new Revision(1, fileUrl, UUID.randomUUID(), Instant.now());
        revision.setRevisionId(revisionId);
        return revision;
    }

    @Test
    @DisplayName("Успішне відкриття треду автором розділу")
    void openThread_Success() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "author@gmail.com", "Автор", UserRole.AUTHOR, "https://avatar.url/1.png");
        when(userLookupService.findById(authorId)).thenReturn(Optional.of(authorSummary));

        ThreadResponse response = threadService.openThread(chapterId, asUser(authorId), new OpenThreadRequest("Погляньте на цей абзац", null, null, null, null, null));

        assertEquals(ThreadStatus.OPEN, response.status());
        assertFalse(response.isSuggestion());
        verify(publisher, times(1)).publishEvent(any(ThreadOpenedEvent.class));
    }

    @Test
    @DisplayName("Заборонено приймати пропозицію не автору рукопису")
    void acceptSuggestion_ForbiddenWhenNotAuthor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, UUID.randomUUID(), ThreadStatus.OPEN, "новий текст", SuggestionStatus.PENDING);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", UUID.randomUUID(), ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);
        UUID randomUserId = UUID.randomUUID();

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ForbiddenActionException.class, () -> threadService.acceptSuggestion(threadId, randomUserUser));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Заборонено повторно закривати вже закритий тред")
    void resolveThread_InvalidStateWhenAlreadyResolved() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.RESOLVED, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidStateTransitionException.class, () -> threadService.resolveThread(threadId, authorUser));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Помилка відкриття треду, якщо розділ не знайдено")
    void openThread_ChapterNotFound() {
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        OpenThreadRequest request = new OpenThreadRequest("Погляньте на цей абзац", null, null, null, null, null);

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.empty());

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(ChapterNotFoundException.class,
                () -> threadService.openThread(chapterId, authorUser, request));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Відкриття треду з пропозицією зберігає текст та статус PENDING")
    void openThread_SuggestionBranch() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "author@gmail.com", "Автор", UserRole.AUTHOR, "https://avatar.url/1.png");
        when(userLookupService.findById(authorId)).thenReturn(Optional.of(authorSummary));

        ThreadResponse response = threadService.openThread(chapterId, asUser(authorId),
                new OpenThreadRequest("Погляньте на цей абзац", "новий текст", null, null, null, null));

        assertTrue(response.isSuggestion());
        assertEquals(SuggestionStatus.PENDING, response.suggestionStatus());
        assertEquals("новий текст", response.suggestedText());
    }

    @Test
    @DisplayName("Успішне отримання списку тредів розділу")
    void getThreads_Success() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        Chapter chapter = chapter(chapterId, new Manuscript(manuscriptId, "Дюна", UUID.randomUUID(), ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now()));
        FeedbackThread thread = thread(UUID.randomUUID(), UUID.randomUUID(), ThreadStatus.OPEN, null, null);
        chapter.addThread(thread);

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(threadRepository.findByChapterIdWithMessages(chapterId)).thenReturn(List.of(thread));
        when(userLookupService.findAllByIds(any())).thenReturn(Collections.emptyMap());

        List<ThreadResponse> responses = threadService.getThreads(chapterId, null);

        assertEquals(1, responses.size());
        assertEquals(thread.getId(), responses.getFirst().id());
    }

    @Test
    @DisplayName("Помилка отримання тредів, якщо розділ не знайдено")
    void getThreads_ChapterNotFound() {
        UUID chapterId = UUID.randomUUID();

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.empty());

        assertThrows(ChapterNotFoundException.class, () -> threadService.getThreads(chapterId, null));
    }

    @Test
    @DisplayName("Отримання тредів без фільтра статусу викликає findByChapterId")
    void getThreads_NoStatusFilter_UsesFindByChapterId() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        Chapter chapter = chapter(chapterId, new Manuscript(manuscriptId, "Дюна", UUID.randomUUID(), ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now()));

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(threadRepository.findByChapterIdWithMessages(chapterId)).thenReturn(List.of());
        when(userLookupService.findAllByIds(any())).thenReturn(Collections.emptyMap());

        threadService.getThreads(chapterId, null);

        verify(threadRepository, times(1)).findByChapterIdWithMessages(chapterId);
        verify(threadRepository, never()).findByChapterIdAndStatusWithMessages(any(), any());
    }

    @Test
    @DisplayName("Отримання тредів з фільтром статусу викликає findByChapterIdAndStatus")
    void getThreads_WithStatusFilter_UsesFindByChapterIdAndStatus() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        Chapter chapter = chapter(chapterId, new Manuscript(manuscriptId, "Дюна", UUID.randomUUID(), ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now()));

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(threadRepository.findByChapterIdAndStatusWithMessages(chapterId, ThreadStatus.RESOLVED)).thenReturn(List.of());
        when(userLookupService.findAllByIds(any())).thenReturn(Collections.emptyMap());

        threadService.getThreads(chapterId, ThreadStatus.RESOLVED);

        verify(threadRepository, times(1)).findByChapterIdAndStatusWithMessages(chapterId, ThreadStatus.RESOLVED);
        verify(threadRepository, never()).findByChapterIdWithMessages(any());
    }

    @Test
    @DisplayName("Успішне додавання повідомлення автором рукопису")
    void addMessage_SuccessByAuthor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());
        when(messageRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "author@gmail.com", "Автор", UserRole.AUTHOR, "https://avatar.url/1.png");
        when(userLookupService.findById(authorId)).thenReturn(Optional.of(authorSummary));

        ThreadMessageResponse response = threadService.addMessage(threadId, asUser(authorId), new ThreadMessageRequest("Дякую за фідбек"));

        assertEquals("Дякую за фідбек", response.content());
        verify(messageRepository, times(1)).save(any());
        verify(publisher, times(1)).publishEvent(any(ThreadMessageAddedEvent.class));
    }

    @Test
    @DisplayName("Успішне додавання повідомлення призначеним редактором")
    void addMessage_SuccessByEditor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);
        TeamAssignment editorAssignment = new TeamAssignment(UUID.randomUUID(), manuscript, editorId, UserRole.EDITOR, Instant.now());

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.of(editorAssignment));
        when(messageRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary editorSummary = new UserSummary(editorId, "editor@gmail.com", "Редактор", UserRole.EDITOR, "https://avatar.url/1.png");
        when(userLookupService.findById(editorId)).thenReturn(Optional.of(editorSummary));

        ThreadMessageResponse response = threadService.addMessage(threadId, asUser(editorId), new ThreadMessageRequest("Виправлено"));

        assertEquals("Виправлено", response.content());
        verify(messageRepository, times(1)).save(any());
        verify(publisher, times(1)).publishEvent(any(ThreadMessageAddedEvent.class));
    }

    @Test
    @DisplayName("Заборонено додавати повідомлення користувачу, який не є автором чи редактором")
    void addMessage_ForbiddenWhenNotAuthorOrEditor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        ThreadMessageRequest request = new ThreadMessageRequest("Хтось сторонній");

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ForbiddenActionException.class,
                () -> threadService.addMessage(threadId, randomUserUser, request));
        verify(messageRepository, never()).save(any());
    }

    @Test
    @DisplayName("Помилка додавання повідомлення, якщо тред не знайдено")
    void addMessage_ThreadNotFound() {
        UUID threadId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        ThreadMessageRequest request = new ThreadMessageRequest("Текст");

        when(threadRepository.findById(threadId)).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ThreadNotFoundException.class,
                () -> threadService.addMessage(threadId, randomUserUser, request));
    }

    private static final String CHAPTER_TEXT = "Ніч була темною. Над полем віяв тихий вітер, і десь гавкав собака.";
    private static final String QUOTE = "тихий вітер";

    private FeedbackThread quotedSuggestion(UUID threadId, UUID editorId, int from) {
        FeedbackThread thread = new FeedbackThread(editorId, "легкий вітер", UUID.randomUUID(), QUOTE, from, from + QUOTE.length());
        thread.setId(threadId);
        return thread;
    }

    private Revision chapterRevision(int versionNumber, String fileUrl) {
        Revision revision = new Revision(versionNumber, fileUrl, UUID.randomUUID(), Instant.now());
        revision.setRevisionId(UUID.randomUUID());
        return revision;
    }

    @Test
    @DisplayName("Прийняття пропозиції створює нову ревізію з заміненим фрагментом та закриває тред")
    void acceptSuggestion_Success_CreatesNewRevisionAndResolvesThread() throws IOException {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        FeedbackThread thread = quotedSuggestion(threadId, editorId, CHAPTER_TEXT.indexOf(QUOTE));
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);
        Revision latest = chapterRevision(2, "unibook/rev-v2.txt");

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId)).thenReturn(Optional.of(latest));
        when(revisionTextReader.readText("unibook/rev-v2.txt")).thenReturn(CHAPTER_TEXT);
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/rev-v3.txt");
        when(revisionRepository.save(any(Revision.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userLookupService.findAllByIds(any())).thenReturn(Collections.emptyMap());

        ThreadResponse response = threadService.acceptSuggestion(threadId, asUser(authorId));

        assertEquals(SuggestionStatus.ACCEPTED, response.suggestionStatus());
        assertEquals(ThreadStatus.RESOLVED, response.status());

        ArgumentCaptor<String> pathCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<InputStream> contentCaptor = ArgumentCaptor.forClass(InputStream.class);
        verify(fileStorageService).put(pathCaptor.capture(), contentCaptor.capture(), anyLong(), eq("text/plain"));
        assertTrue(pathCaptor.getValue().startsWith(authorId + "/" + manuscriptId + "/chapters/" + chapterId + "/revisions/"));
        assertTrue(pathCaptor.getValue().endsWith(".txt"));
        assertEquals(CHAPTER_TEXT.replace(QUOTE, "легкий вітер"),
                new String(contentCaptor.getValue().readAllBytes(), StandardCharsets.UTF_8));

        ArgumentCaptor<Revision> revisionCaptor = ArgumentCaptor.forClass(Revision.class);
        verify(revisionRepository).save(revisionCaptor.capture());
        assertEquals(3, revisionCaptor.getValue().getVersionNumber());
        assertEquals("unibook/rev-v3.txt", revisionCaptor.getValue().getFileUrl());
        assertEquals(authorId, revisionCaptor.getValue().getUploadedByUserId());
        assertEquals(chapterId, revisionCaptor.getValue().getChapterId());

        ArgumentCaptor<RevisionAddedEvent> eventCaptor = ArgumentCaptor.forClass(RevisionAddedEvent.class);
        verify(publisher).publishEvent(eventCaptor.capture());
        assertEquals(editorId, eventCaptor.getValue().recipientId());
        verify(fileStorageService, never()).delete(any());
    }

    @Test
    @DisplayName("Якщо позиції цитати зсунулись у новій версії - фрагмент шукається за текстом")
    void acceptSuggestion_ShiftedPositions_FindsQuoteByText() throws IOException {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = quotedSuggestion(threadId, UUID.randomUUID(), 0);
        Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);
        Revision latest = chapterRevision(1, "unibook/rev-v1.md");

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId)).thenReturn(Optional.of(latest));
        when(revisionTextReader.readText("unibook/rev-v1.md")).thenReturn(CHAPTER_TEXT);
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/rev-v2.md");
        when(revisionRepository.save(any(Revision.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userLookupService.findAllByIds(any())).thenReturn(Collections.emptyMap());

        threadService.acceptSuggestion(threadId, asUser(authorId));

        ArgumentCaptor<InputStream> contentCaptor = ArgumentCaptor.forClass(InputStream.class);
        verify(fileStorageService).put(endsWith(".md"), contentCaptor.capture(), anyLong(), eq("text/markdown"));
        assertEquals(CHAPTER_TEXT.replace(QUOTE, "легкий вітер"),
                new String(contentCaptor.getValue().readAllBytes(), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("Помилка прийняття, якщо цитованого фрагмента немає в останній версії розділу")
    void acceptSuggestion_QuoteMissingInLatestRevision_ThrowsInvalidQuote() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = quotedSuggestion(threadId, UUID.randomUUID(), 5);
        Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);
        Revision latest = chapterRevision(4, "unibook/rev-v4.txt");

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId)).thenReturn(Optional.of(latest));
        when(revisionTextReader.readText("unibook/rev-v4.txt")).thenReturn("Зовсім інший текст розділу.");

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidQuoteException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verifyNoInteractions(fileStorageService);
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Помилка прийняття, якщо пропозиція не містить цитати")
    void acceptSuggestion_WithoutQuote_ThrowsInvalidQuotePosition() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, UUID.randomUUID(), ThreadStatus.OPEN, "новий текст", SuggestionStatus.PENDING);
        Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId))
                .thenReturn(Optional.of(chapterRevision(1, "unibook/rev-v1.txt")));
        when(revisionTextReader.readText("unibook/rev-v1.txt")).thenReturn(CHAPTER_TEXT);

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidQuotePositionException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verifyNoInteractions(fileStorageService);
    }

    @Test
    @DisplayName("Помилка прийняття, якщо цитата пропозиції порожня")
    void acceptSuggestion_EmptyQuote_ThrowsInvalidQuotePosition() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = new FeedbackThread(UUID.randomUUID(), "легкий вітер", UUID.randomUUID(), "", 0, 0);
        thread.setId(threadId);
        Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        chapter(chapterId, manuscript).addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId))
                .thenReturn(Optional.of(chapterRevision(1, "unibook/rev-v1.txt")));
        when(revisionTextReader.readText("unibook/rev-v1.txt")).thenReturn(CHAPTER_TEXT);

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidQuotePositionException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verifyNoInteractions(fileStorageService);
    }

    @Test
    @DisplayName("Помилка прийняття, якщо рукопис не в статусі IN_PROGRESS")
    void acceptSuggestion_ManuscriptNotInProgress_ThrowsInvalidState() {
        UUID threadId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = quotedSuggestion(threadId, UUID.randomUUID(), CHAPTER_TEXT.indexOf(QUOTE));
        Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.TEXT_APPROVED, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(UUID.randomUUID(), manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidStateTransitionException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verifyNoInteractions(revisionRepository, revisionTextReader, fileStorageService);
        assertEquals(SuggestionStatus.PENDING, thread.getSuggestionStatus());
    }

    @Test
    @DisplayName("Помилка прийняття, якщо в розділі немає жодної ревізії")
    void acceptSuggestion_NoRevisions_ThrowsEmptyRevisionText() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = quotedSuggestion(threadId, UUID.randomUUID(), 0);
        Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId)).thenReturn(Optional.empty());

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(EmptyRevisionTextException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verifyNoInteractions(fileStorageService);
    }

    @Test
    @DisplayName("Якщо збереження ревізії падає - завантажений файл видаляється зі сховища")
    void acceptSuggestion_SaveFails_DeletesUploadedFile() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = quotedSuggestion(threadId, UUID.randomUUID(), CHAPTER_TEXT.indexOf(QUOTE));
        Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId))
                .thenReturn(Optional.of(chapterRevision(1, "unibook/rev-v1.txt")));
        when(revisionTextReader.readText("unibook/rev-v1.txt")).thenReturn(CHAPTER_TEXT);
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/rev-v2.txt");
        when(revisionRepository.save(any(Revision.class))).thenThrow(new IllegalStateException("db down"));

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(FileUploadException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verify(fileStorageService).delete("unibook/rev-v2.txt");
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("Некоректні або відсутні позиції цитати - фрагмент шукається за текстом")
    void acceptSuggestion_InvalidPositions_FallsBackToTextSearch() throws IOException {
        Integer[][] positions = {{null, 10}, {0, null}, {-1, 5}, {7, 7}, {0, CHAPTER_TEXT.length() + 1}};

        for (Integer[] range : positions) {
            reset(threadRepository, revisionRepository, revisionTextReader, fileStorageService, userLookupService, publisher);
            UUID threadId = UUID.randomUUID();
            UUID chapterId = UUID.randomUUID();
            UUID authorId = UUID.randomUUID();
            FeedbackThread thread = new FeedbackThread(UUID.randomUUID(), "легкий вітер", UUID.randomUUID(), QUOTE, range[0], range[1]);
            thread.setId(threadId);
            Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
            chapter(chapterId, manuscript).addThread(thread);

            when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
            when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId))
                    .thenReturn(Optional.of(chapterRevision(1, "unibook/rev-v1.txt")));
            when(revisionTextReader.readText("unibook/rev-v1.txt")).thenReturn(CHAPTER_TEXT);
            when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/rev-v2.txt");
            when(revisionRepository.save(any(Revision.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(userLookupService.findAllByIds(any())).thenReturn(Collections.emptyMap());

            threadService.acceptSuggestion(threadId, asUser(authorId));

            ArgumentCaptor<InputStream> contentCaptor = ArgumentCaptor.forClass(InputStream.class);
            verify(fileStorageService).put(anyString(), contentCaptor.capture(), anyLong(), anyString());
            assertEquals(CHAPTER_TEXT.replace(QUOTE, "легкий вітер"),
                    new String(contentCaptor.getValue().readAllBytes(), StandardCharsets.UTF_8),
                    "positions " + Arrays.toString(range));
        }
    }

    @Test
    @DisplayName("Помилка видалення файлу під час відкату логується, а користувач отримує FileUploadException")
    void acceptSuggestion_SaveFailsAndCleanupFails_ThrowsFileUploadException() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = quotedSuggestion(threadId, UUID.randomUUID(), CHAPTER_TEXT.indexOf(QUOTE));
        Manuscript manuscript = new Manuscript(UUID.randomUUID(), "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        chapter(chapterId, manuscript).addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(revisionRepository.findTopByChapter_ChapterIdOrderByVersionNumberDesc(chapterId))
                .thenReturn(Optional.of(chapterRevision(1, "unibook/rev-v1.txt")));
        when(revisionTextReader.readText("unibook/rev-v1.txt")).thenReturn(CHAPTER_TEXT);
        when(fileStorageService.put(anyString(), any(), anyLong(), anyString())).thenReturn("unibook/rev-v2.txt");
        when(revisionRepository.save(any(Revision.class))).thenThrow(new IllegalStateException("db down"));
        doThrow(new FileStorageException("unibook/rev-v2.txt")).when(fileStorageService).delete("unibook/rev-v2.txt");

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(FileUploadException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verify(logger).warn(anyString(), eq("unibook/rev-v2.txt"), any(FileStorageException.class));
    }

    @Test
    @DisplayName("Помилка прийняття пропозиції, якщо тред не знайдено")
    void acceptSuggestion_ThreadNotFound() {
        UUID threadId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();

        when(threadRepository.findById(threadId)).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ThreadNotFoundException.class, () -> threadService.acceptSuggestion(threadId, randomUserUser));
    }

    @Test
    @DisplayName("Помилка прийняття, якщо тред не є пропозицією")
    void acceptSuggestion_NotASuggestion() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, UUID.randomUUID(), ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(ThreadNotASuggestionException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Помилка прийняття пропозиції, яка вже оброблена")
    void acceptSuggestion_InvalidStateWhenAlreadyProcessed() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, UUID.randomUUID(), ThreadStatus.OPEN, "новий текст", SuggestionStatus.ACCEPTED);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidStateTransitionException.class, () -> threadService.acceptSuggestion(threadId, authorUser));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Успішне відхилення пропозиції автором рукопису")
    void rejectSuggestion_Success() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, UUID.randomUUID(), ThreadStatus.OPEN, "новий текст", SuggestionStatus.PENDING);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userLookupService.findAllByIds(any())).thenReturn(Collections.emptyMap());

        ThreadResponse response = threadService.rejectSuggestion(threadId, asUser(authorId));

        assertEquals(SuggestionStatus.REJECTED, response.suggestionStatus());
        assertEquals(ThreadStatus.RESOLVED, response.status());
        verify(threadRepository, times(1)).save(any());
        verifyNoInteractions(revisionRepository, revisionTextReader, fileStorageService);
    }

    @Test
    @DisplayName("Заборонено відхиляти пропозицію не автору рукопису")
    void rejectSuggestion_ForbiddenWhenNotAuthor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, UUID.randomUUID(), ThreadStatus.OPEN, "новий текст", SuggestionStatus.PENDING);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", UUID.randomUUID(), ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ForbiddenActionException.class, () -> threadService.rejectSuggestion(threadId, randomUserUser));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Помилка відхилення пропозиції, якщо тред не знайдено")
    void rejectSuggestion_ThreadNotFound() {
        UUID threadId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();

        when(threadRepository.findById(threadId)).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ThreadNotFoundException.class, () -> threadService.rejectSuggestion(threadId, randomUserUser));
    }

    @Test
    @DisplayName("Помилка відхилення, якщо тред не є пропозицією")
    void rejectSuggestion_NotASuggestion() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, UUID.randomUUID(), ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(ThreadNotASuggestionException.class, () -> threadService.rejectSuggestion(threadId, authorUser));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Помилка відхилення пропозиції, яка вже оброблена")
    void rejectSuggestion_InvalidStateWhenAlreadyProcessed() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, UUID.randomUUID(), ThreadStatus.OPEN, "новий текст", SuggestionStatus.REJECTED);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidStateTransitionException.class, () -> threadService.rejectSuggestion(threadId, authorUser));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Успішне закриття треду автором рукопису")
    void resolveThread_Success() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userLookupService.findAllByIds(any())).thenReturn(Collections.emptyMap());

        ThreadResponse response = threadService.resolveThread(threadId, asUser(authorId));

        assertEquals(ThreadStatus.RESOLVED, response.status());
        verify(threadRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("Помилка закриття треду, якщо тред не знайдено")
    void resolveThread_ThreadNotFound() {
        UUID threadId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();

        when(threadRepository.findById(threadId)).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ThreadNotFoundException.class, () -> threadService.resolveThread(threadId, randomUserUser));
    }

    @Test
    @DisplayName("Заборонено закривати тред користувачу, який не є автором чи призначеним редактором")
    void resolveThread_ForbiddenWhenNotAuthorOrEditor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        chapter.addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ForbiddenActionException.class, () -> threadService.resolveThread(threadId, randomUserUser));
        verify(threadRepository, never()).save(any());
    }

    @Test
    @DisplayName("Помилка валідації цитати: ревізію не знайдено")
    void validateQuote_ThrowsRevisionNotFoundException() {
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(manuscriptId, "Книга", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Опис", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(revisionRepository.findById(revisionId)).thenReturn(Optional.empty());

        OpenThreadRequest request = new OpenThreadRequest(
                "Початкове повідомлення",
                null,
                revisionId,
                "Цитата",
                0,
                5
        );
        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(RevisionNotFoundException.class, () -> threadService.openThread(chapterId, authorUser, request));
    }

    @Test
    @DisplayName("Перевірка цитати пропускається, якщо targetRevisionId або quotedText дорівнює null")
    void validateQuote_Success_Return() {
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(manuscriptId, "Книга", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Опис", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "author@gmail.com", "Автор", UserRole.AUTHOR, "https://avatar.url/1.png");
        when(userLookupService.findById(authorId)).thenReturn(Optional.of(authorSummary));

        OpenThreadRequest request1 = new OpenThreadRequest(
                "Початкове повідомлення",
                null,
                null, // targetRevisionId = null
                "Цитата",
                0,
                5
        );
        assertDoesNotThrow(() -> threadService.openThread(chapterId, asUser(authorId), request1));

        OpenThreadRequest request2 = new OpenThreadRequest(
                "Початкове повідомлення",
                null,
                revisionId,
                null, // quotedText = null
                0,
                5
        );
        assertDoesNotThrow(() -> threadService.openThread(chapterId, asUser(authorId), request2));
        verify(revisionRepository, never()).findById(any());
    }

    @Test
    @DisplayName("Помилка валідації цитати: файл ревізії порожній")
    void validateQuote_ThrowsEmptyRevisionTextException() {
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(manuscriptId, "Книга", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Опис", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        Revision revision = revision(revisionId, "path/to/empty.txt");

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(revisionRepository.findById(revisionId)).thenReturn(Optional.of(revision));
        when(revisionTextReader.readText("path/to/empty.txt")).thenReturn("");

        OpenThreadRequest request = new OpenThreadRequest(
                "Початкове повідомлення",
                null,
                revisionId,
                "Цитата",
                0,
                5
        );

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(EmptyRevisionTextException.class, () -> threadService.openThread(chapterId, authorUser, request));
    }

    @Test
    @DisplayName("Помилка валідації цитати: некоректні позиції символів from/to")
    void validateQuote_ThrowsInvalidQuotePositionException() {
        UUID chapterId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(manuscriptId, "Книга", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Опис", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        Revision revision = revision(revisionId, "path/to/file.txt");

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(revisionRepository.findById(revisionId)).thenReturn(Optional.of(revision));
        when(revisionTextReader.readText("path/to/file.txt")).thenReturn("Текст для перевірки");

        OpenThreadRequest request1 = new OpenThreadRequest(
                "Початкове повідомлення",
                null,
                revisionId,
                "Текст",
                0,
                100
        );

        OpenThreadRequest request2 = new OpenThreadRequest(
                "Початкове повідомлення",
                null, revisionId,
                "Текст",
                10,
                5
        );

        OpenThreadRequest request3 = new OpenThreadRequest(
                "Початкове повідомлення",
                null, revisionId,
                "Текст",
                null,
                5
        );

        OpenThreadRequest request4 = new OpenThreadRequest(
                "Початкове повідомлення",
                null, revisionId,
                "Текст",
                0,
                null
        );

        OpenThreadRequest request5 = new OpenThreadRequest(
                "Початкове повідомлення",
                null, revisionId,
                "Текст",
                -1,
                5
        );

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidQuotePositionException.class, () -> threadService.openThread(chapterId, authorUser, request1));
        assertThrows(InvalidQuotePositionException.class, () -> threadService.openThread(chapterId, authorUser, request2));
        assertThrows(InvalidQuotePositionException.class, () -> threadService.openThread(chapterId, authorUser, request3));
        assertThrows(InvalidQuotePositionException.class, () -> threadService.openThread(chapterId, authorUser, request4));
        assertThrows(InvalidQuotePositionException.class, () -> threadService.openThread(chapterId, authorUser, request5));
    }

    @Test
    @DisplayName("Помилка валідації цитати: текст у позиції не збігається з переданою цитатою")
    void validateQuote_ThrowsInvalidQuoteException() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(manuscriptId, "Книга", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Опис", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        Revision revision = revision(revisionId, "path/to/file.txt");

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(revisionRepository.findById(revisionId)).thenReturn(Optional.of(revision));
        when(revisionTextReader.readText("path/to/file.txt")).thenReturn("Текст для перевірки");

        OpenThreadRequest request = new OpenThreadRequest(
                "Початкове повідомлення",
                null,
                revisionId,
                "Сонце",
                0,
                5
        );
        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(InvalidQuoteException.class, () -> threadService.openThread(chapterId, authorUser, request));
    }

    @Test
    @DisplayName("Успішна валідація цитати: текст у позиції повністю збігається")
    void validateQuote_NotThrowsInvalidQuoteException() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(manuscriptId, "Книга", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Опис", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        Revision revision = revision(revisionId, "path/to/file.txt");

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(revisionRepository.findById(revisionId)).thenReturn(Optional.of(revision));
        when(revisionTextReader.readText("path/to/file.txt")).thenReturn("Текст для перевірки");
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary authorSummary = new UserSummary(authorId, "author@gmail.com", "Автор", UserRole.AUTHOR, "https://avatar.url/1.png");
        when(userLookupService.findById(authorId)).thenReturn(Optional.of(authorSummary));

        OpenThreadRequest request = new OpenThreadRequest(
                "Початкове повідомлення",
                null,
                revisionId,
                "Текст",
                0,
                5
        );
        assertDoesNotThrow(() -> threadService.openThread(chapterId, asUser(authorId), request));
    }

    @Test
    @DisplayName("Успішне видалення треду автором рукопису")
    void deleteThread_SuccessByAuthor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        chapter(chapterId, manuscript).addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());

        threadService.deleteThread(threadId, asUser(authorId));

        verify(threadRepository, times(1)).delete(thread);
    }

    @Test
    @DisplayName("Успішне видалення треду призначеним редактором")
    void deleteThread_SuccessByEditor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        chapter(chapterId, manuscript).addThread(thread);
        TeamAssignment editorAssignment = new TeamAssignment(UUID.randomUUID(), manuscript, editorId, UserRole.EDITOR, Instant.now());

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.of(editorAssignment));

        threadService.deleteThread(threadId, asUser(editorId));

        verify(threadRepository, times(1)).delete(thread);
    }

    @Test
    @DisplayName("Заборонено видаляти тред користувачу, який не є автором чи призначеним редактором")
    void deleteThread_ForbiddenWhenNotAuthorOrEditor() {
        UUID threadId = UUID.randomUUID();
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        FeedbackThread thread = thread(threadId, authorId, ThreadStatus.OPEN, null, null);
        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        chapter(chapterId, manuscript).addThread(thread);

        when(threadRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(any(), any())).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ForbiddenActionException.class, () -> threadService.deleteThread(threadId, randomUserUser));
        verify(threadRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Помилка видалення треду, якщо тред не знайдено")
    void deleteThread_ThreadNotFound() {
        UUID threadId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();

        when(threadRepository.findById(threadId)).thenReturn(Optional.empty());

        AuthenticatedUser randomUserUser = asUser(randomUserId);
        assertThrows(ThreadNotFoundException.class, () -> threadService.deleteThread(threadId, randomUserUser));
        verify(threadRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Помилка валідації цитати: помилка читання файлу зі сховища (FileReadException)")
    void validateQuote_ThrowsFileReadException_WhenInputStreamFails() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(manuscriptId, "Книга", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Опис", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        Revision revision = revision(revisionId, "path/to/corrupted.txt");

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(revisionRepository.findById(revisionId)).thenReturn(Optional.of(revision));

        when(revisionTextReader.readText("path/to/corrupted.txt"))
                .thenThrow(new FileReadException("path/to/corrupted.txt", new IOException("S3 connection interrupted")));

        OpenThreadRequest request = new OpenThreadRequest(
                "Початкове повідомлення",
                null,
                revisionId,
                "Цитата",
                0,
                5
        );

        AuthenticatedUser authorUser = asUser(authorId);
        assertThrows(FileReadException.class, () -> threadService.openThread(chapterId, authorUser, request));
    }

    @Test
    @DisplayName("Успішне відкриття треду призначеним редактором (перевірка адресата сповіщення)")
    void openThread_SuccessByEditor() {
        UUID chapterId = UUID.randomUUID();
        UUID manuscriptId = UUID.randomUUID();
        UUID authorId = UUID.randomUUID();
        UUID editorId = UUID.randomUUID();

        Manuscript manuscript = new Manuscript(manuscriptId, "Дюна", authorId, ManuscriptStatus.IN_PROGRESS, Set.of(), "Анотація", "url", Instant.now());
        Chapter chapter = chapter(chapterId, manuscript);
        TeamAssignment editorAssignment = new TeamAssignment(UUID.randomUUID(), manuscript, editorId, UserRole.EDITOR, Instant.now());

        when(chapterRepository.findById(chapterId)).thenReturn(Optional.of(chapter));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, UserRole.EDITOR)).thenReturn(Optional.of(editorAssignment));
        when(threadRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UserSummary editorSummary = new UserSummary(editorId, "editor@gmail.com", "Редактор", UserRole.EDITOR, "https://avatar.url/1.png");
        when(userLookupService.findById(editorId)).thenReturn(Optional.of(editorSummary));

        ThreadResponse response = threadService.openThread(chapterId, asUser(editorId), new OpenThreadRequest("Зауваження від редактора", null, null, null, null, null));

        assertEquals(ThreadStatus.OPEN, response.status());
        verify(publisher, times(1)).publishEvent(any(ThreadOpenedEvent.class));
    }
}