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
import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.common.transaction.TransactionCallbacks;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ManuscriptServiceImpl implements ManuscriptService {
    private static final long MAX_DRAFT_SIZE = 10L * 1024 * 1024;
    private static final String PENDING_DRAFT_PATH = "";
    private static final Set<String> ALLOWED_DRAFT_EXTENSIONS = Set.of(".pdf", ".docx", ".txt", ".md");
    private static final Set<String> ALLOWED_DRAFT_CONTENT_TYPES = Set.of(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "text/plain",
            "text/markdown",
            "text/x-markdown",
            "application/octet-stream"
    );

    private final ManuscriptRepository manuscriptRepository;
    private final GenreRepository genreRepository;
    private final TeamAssignmentService teamAssignmentService;
    private final UserLookupService userLookupService;
    private final FileStorageService fileStorageService;
    private final ApplicationEventPublisher publisher;
    private final AppLogger logger;

    public ManuscriptServiceImpl(
            ManuscriptRepository manuscriptRepository,
            GenreRepository genreRepository,
            TeamAssignmentService teamAssignmentService,
            UserLookupService userLookupService,
            FileStorageService fileStorageService,
            ApplicationEventPublisher publisher,
            AppLogger logger
    ) {
        this.manuscriptRepository = manuscriptRepository;
        this.genreRepository = genreRepository;
        this.teamAssignmentService = teamAssignmentService;
        this.userLookupService = userLookupService;
        this.fileStorageService = fileStorageService;
        this.publisher = publisher;
        this.logger = logger;
    }

    @Override
    public List<ManuscriptResponse> getMyManuscripts(AuthenticatedUser currentUser, ManuscriptStatus status) {
        UUID userId = currentUser.id();
        UserRole role = currentUser.getUserRole();

        List<Manuscript> manuscripts = switch (Objects.requireNonNull(role)) {
            case AUTHOR -> manuscriptRepository.findByAuthorIdWithGenres(userId);
            case EDITOR, DESIGNER -> manuscriptRepository.findByAssignedUserIdWithGenres(userId);
            default -> manuscriptRepository.findAllWithGenres();
        };

        if (status != null)
            manuscripts = manuscripts.stream()
                    .filter(m -> m.getStatus() == status)
                    .toList();

        return toManuscriptResponses(manuscripts);
    }

    @Override
    public ManuscriptResponse getManuscriptById(UUID id, AuthenticatedUser currentUser) {
        Manuscript manuscript = manuscriptRepository.findByIdWithGenres(id)
                .orElseThrow(() -> new ManuscriptNotFoundException(id));

        UserRole role = Objects.requireNonNull(currentUser.getUserRole());
        UUID userId = currentUser.id();

        boolean hasAccess = switch (role) {
            case CHIEF_EDITOR, ACCOUNTANT, ADMIN -> true;
            case AUTHOR -> Objects.equals(manuscript.getAuthorId(), userId);
            case EDITOR, DESIGNER -> teamAssignmentService.isUserAssigned(id, userId);
        };

        if (!hasAccess)
            throw new ForbiddenActionException("У вас немає доступу до цього рукопису");

        return toManuscriptResponse(manuscript);
    }

    @Override
    @PreAuthorize("hasAnyRole('CHIEF_EDITOR', 'ACCOUNTANT', 'ADMIN')")
    public List<ManuscriptResponse> getManuscripts(ManuscriptStatus status) {
        List<Manuscript> manuscripts = (status == null)
                ? manuscriptRepository.findAllWithGenres()
                : manuscriptRepository.findByStatusWithGenres(status);

        return toManuscriptResponses(manuscripts);
    }

    @Override
    @PreAuthorize("hasAnyRole('AUTHOR', 'EDITOR', 'DESIGNER')")
    public List<ManuscriptResponse> getManuscriptsForUser(UUID userId, UserRole role) {
        List<Manuscript> manuscripts;
        if (role == UserRole.AUTHOR) {
            manuscripts = manuscriptRepository.findByAuthorIdWithGenres(userId);
        } else {
            List<UUID> manuscriptIds = teamAssignmentService.getManuscriptIdsForUser(userId, role);
            if (manuscriptIds.isEmpty())
                return List.of();

            manuscripts = manuscriptRepository.findAllByIdWithGenres(manuscriptIds);
        }

        return toManuscriptResponses(manuscripts);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('CHIEF_EDITOR')")
    public ManuscriptResponse approveManuscript(UUID id, AuthenticatedUser currentUser, ManuscriptApprovalRequest request) {
        UUID chiefEditorId = currentUser.id();

        Manuscript manuscript = manuscriptRepository.findByIdWithGenres(id)
                .orElseThrow(() -> new ManuscriptNotFoundException(id));
        if (!manuscript.getStatus().canTransitionTo(ManuscriptStatus.IN_PROGRESS)) {
            throw new InvalidStateTransitionException(
                    "Manuscript",
                    id,
                    manuscript.getStatus(),
                    ManuscriptStatus.IN_PROGRESS,
                    manuscript.getStatus().allowedTransitions()
            );
        }

        ManuscriptStatus oldStatus = manuscript.getStatus();
        teamAssignmentService.assign(id, request.editorId(), UserRole.EDITOR);
        manuscript.setStatus(ManuscriptStatus.IN_PROGRESS);
        Manuscript updated = manuscriptRepository.save(manuscript);

        logger.info(
                "Updated manuscript {} status {} -> IN_PROGRESS by chief editor {}",
                updated.getManuscriptId(),
                oldStatus,
                chiefEditorId
        );

        publisher.publishEvent(new ManuscriptApprovedEvent(
                updated.getManuscriptId(),
                updated.getTitle(),
                chiefEditorId,
                updated.getAuthorId()
        ));

        publisher.publishEvent(new WorkerAssignedEvent(
                updated.getManuscriptId(),
                updated.getTitle(),
                chiefEditorId,
                request.editorId(),
                UserRole.EDITOR,
                updated.getAuthorId()
        ));
        return toManuscriptResponse(updated);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('CHIEF_EDITOR')")
    public ManuscriptResponse rejectManuscript(UUID id, AuthenticatedUser currentUser, ManuscriptRejectionRequest request) {
        UUID chiefEditorId = currentUser.id();

        Manuscript manuscript = manuscriptRepository.findByIdWithGenres(id)
                .orElseThrow(() -> new ManuscriptNotFoundException(id));
        if (!manuscript.getStatus().canTransitionTo(ManuscriptStatus.REJECTED)) {
            throw new InvalidStateTransitionException(
                    "Manuscript",
                    id,
                    manuscript.getStatus(),
                    ManuscriptStatus.REJECTED,
                    manuscript.getStatus().allowedTransitions()
            );
        }

        ManuscriptStatus oldStatus = manuscript.getStatus();
        manuscript.setStatus(ManuscriptStatus.REJECTED);
        Manuscript updated = manuscriptRepository.save(manuscript);

        logger.info(
                "Updated manuscript {} status {} -> REJECTED by chief editor {}",
                updated.getManuscriptId(),
                oldStatus,
                chiefEditorId
        );

        publisher.publishEvent(new ManuscriptRejectedEvent(
                updated.getManuscriptId(),
                updated.getTitle(),
                chiefEditorId,
                updated.getAuthorId(),
                request.reason()
        ));
        return toManuscriptResponse(updated);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('CHIEF_EDITOR')")
    public ManuscriptResponse postponeManuscript(UUID id, AuthenticatedUser currentUser, ManuscriptPostponementRequest request) {
        UUID chiefEditorId = currentUser.id();

        Manuscript manuscript = manuscriptRepository.findByIdWithGenres(id)
                .orElseThrow(() -> new ManuscriptNotFoundException(id));
        if (!manuscript.getStatus().canTransitionTo(ManuscriptStatus.POSTPONED)) {
            throw new InvalidStateTransitionException(
                    "Manuscript",
                    id,
                    manuscript.getStatus(),
                    ManuscriptStatus.POSTPONED,
                    manuscript.getStatus().allowedTransitions()
            );
        }

        ManuscriptStatus oldStatus = manuscript.getStatus();
        manuscript.setStatus(ManuscriptStatus.POSTPONED);
        Manuscript updated = manuscriptRepository.save(manuscript);

        logger.info(
                "Updated manuscript {} status {} -> POSTPONED by chief editor {}",
                updated.getManuscriptId(),
                oldStatus,
                chiefEditorId
        );

        publisher.publishEvent(new ManuscriptPostponedEvent(
                updated.getManuscriptId(),
                updated.getTitle(),
                chiefEditorId,
                updated.getAuthorId(),
                request.comment()
        ));
        return toManuscriptResponse(updated);
    }

    @Override
    @Transactional
    public ManuscriptResponse submitManuscript(AuthenticatedUser currentUser, ManuscriptSubmissionRequest request, MultipartFile draft) {
        UUID authorId = currentUser.id();

        if (draft == null || draft.isEmpty())
            throw new FileIsEmptyException();

        validateDraftFile(draft);

        Set<Genre> genres = new HashSet<>();
        if (request.genreIds() != null && !request.genreIds().isEmpty())
            genres.addAll(genreRepository.findAllById(request.genreIds()));

        Manuscript manuscript = new Manuscript(
                null,
                request.title(),
                authorId,
                ManuscriptStatus.SUBMITTED,
                genres,
                request.annotation(),
                PENDING_DRAFT_PATH,
                Instant.now()
        );
        Manuscript pending = manuscriptRepository.saveAndFlush(manuscript);
        String uploadedPath = uploadDraft(authorId, pending.getManuscriptId(), draft);

        Manuscript saved;
        try {
            pending.setDraftFileUrl(uploadedPath);
            saved = manuscriptRepository.saveAndFlush(pending);
        } catch (Exception e) {
            deleteDraftQuietly(uploadedPath);
            throw new FileUploadException("Не вдалося зберегти рукопис '" + request.title() + "'", e);
        }

        logger.info(
                "Created manuscript {} '{}' by author {}",
                saved.getManuscriptId(),
                saved.getTitle(),
                saved.getAuthorId()
        );

        publisher.publishEvent(new ManuscriptSubmittedEvent(
                saved.getManuscriptId(),
                saved.getTitle(),
                saved.getAuthorId()
        ));
        return toManuscriptResponse(saved);
    }

    @Override
    @Transactional
    public ManuscriptResponse updateManuscript(UUID id, ManuscriptUpdateRequest request, MultipartFile draft) {
        boolean hasDraft = draft != null && !draft.isEmpty();
        if (hasDraft)
            validateDraftFile(draft);

        Manuscript manuscript = manuscriptRepository.findByIdWithGenres(id)
                .orElseThrow(() -> new ManuscriptNotFoundException(id));

        Set<Genre> genres = new HashSet<>(genreRepository.findAllById(request.genreIds()));
        if (genres.size() != request.genreIds().size()) {
            Set<UUID> found = genres.stream()
                    .map(Genre::getGenreId)
                    .collect(Collectors.toSet());
            Set<UUID> missing = request.genreIds().stream()
                    .filter(genreId -> !found.contains(genreId))
                    .collect(Collectors.toSet());
            throw new GenreNotFoundException("Не знайдено жанрів: " + missing);
        }

        String oldDraftPath = manuscript.getDraftFileUrl();
        String uploadedPath = hasDraft ? uploadDraft(manuscript.getAuthorId(), id, draft) : null;

        Manuscript updated;
        try {
            manuscript.setTitle(request.title());
            manuscript.setAnnotation(request.annotation());
            if (uploadedPath != null)
                manuscript.setDraftFileUrl(uploadedPath);

            manuscript.getGenres().clear();
            manuscript.getGenres().addAll(genres);

            updated = manuscriptRepository.saveAndFlush(manuscript);
        } catch (Exception e) {
            deleteDraftQuietly(uploadedPath);
            throw new FileUploadException("Не вдалося оновити рукопис " + id, e);
        }

        if (uploadedPath != null)
            deleteDraftAfterCommit(oldDraftPath);

        logger.info("Updated manuscript {}: title='{}', genres={}",
                id, updated.getTitle(), updated.getGenres().size());

        return toManuscriptResponse(updated);
    }

    @Override
    @Transactional
    public void deleteManuscript(UUID id) {
        Manuscript manuscript = manuscriptRepository.findByIdWithGenres(id)
                .orElseThrow(() -> new ManuscriptNotFoundException(id));
        manuscript.getGenres().clear();
        manuscriptRepository.save(manuscript);
        manuscriptRepository.delete(manuscript);
        logger.info("Deleted manuscript {} '{}'", id, manuscript.getTitle());
    }

    private void validateDraftFile(MultipartFile draft) {
        if (draft.getSize() > MAX_DRAFT_SIZE)
            throw new FileTooLargeException(MAX_DRAFT_SIZE);

        String contentType = draft.getContentType();
        if (contentType == null || !ALLOWED_DRAFT_CONTENT_TYPES.contains(contentType.toLowerCase()))
            throw new InvalidFileTypeException("Некоректний Content-Type: " + contentType);

        String extension = extractExtension(draft.getOriginalFilename());
        if (!ALLOWED_DRAFT_EXTENSIONS.contains(extension))
            throw new InvalidFileTypeException("Підтримуються лише файли чернетки формату .pdf, .docx, .txt або .md");
    }

    private String uploadDraft(UUID authorId, UUID manuscriptId, MultipartFile draft) {
        String s3Path = String.format("%s/%s/drafts/%s%s",
                authorId,
                manuscriptId,
                UUID.randomUUID(),
                extractExtension(draft.getOriginalFilename())
        );

        try (InputStream stream = draft.getInputStream()) {
            return fileStorageService.put(s3Path, stream, draft.getSize(), draft.getContentType());
        } catch (IOException e) {
            logger.warn("Проблема читання файлу {}", draft.getOriginalFilename(), e);
            throw new FileReadException(draft.getOriginalFilename(), e);
        }
    }

    private void deleteDraftQuietly(String path) {
        if (path == null)
            return;

        try {
            fileStorageService.delete(path);
        } catch (Exception cleanupException) {
            logger.warn("Не вдалося видалити файл {} з MinIO під час відкату", path, cleanupException);
        }
    }

    private void deleteDraftAfterCommit(String path) {
        if (path == null)
            return;

        TransactionCallbacks.runAfterCommit(() -> deleteDraftQuietly(path));
    }

    private String extractExtension(String filename) {
        if (filename == null)
            throw new InvalidFileTypeException("Назва файлу не може бути порожньою");

        int lastIndexOfDot = filename.lastIndexOf(".");
        if (lastIndexOfDot == -1 || lastIndexOfDot == filename.length() - 1)
            throw new InvalidFileTypeException("Файл не містить валідного розширення");

        return filename.substring(lastIndexOfDot).toLowerCase();
    }

    private ManuscriptResponse toManuscriptResponse(Manuscript manuscript) {
        List<TeamAssignment> assignments =
                teamAssignmentService.getAssignmentsForManuscript(manuscript.getManuscriptId());

        Set<UUID> userIds = new HashSet<>();
        if (manuscript.getAuthorId() != null)
            userIds.add(manuscript.getAuthorId());

        for (TeamAssignment assignment : assignments)
            if (assignment.getUserId() != null)
                userIds.add(assignment.getUserId());


        Map<UUID, UserSummary> userMap = userIds.isEmpty()
                ? Collections.emptyMap()
                : userLookupService.findAllByIds(userIds);

        return ManuscriptResponse.from(manuscript, userMap, assignments);
    }

    private List<ManuscriptResponse> toManuscriptResponses(List<Manuscript> manuscripts) {
        if (manuscripts.isEmpty())
            return List.of();

        List<UUID> manuscriptIds = manuscripts.stream()
                .map(Manuscript::getManuscriptId)
                .filter(Objects::nonNull)
                .toList();

        Map<UUID, List<TeamAssignment>> assignmentsByManuscriptId =
                teamAssignmentService.getAssignmentsForManuscripts(manuscriptIds).stream()
                        .collect(Collectors.groupingBy(ta -> ta.getManuscript().getManuscriptId()));

        Set<UUID> userIds = new HashSet<>();
        for (Manuscript manuscript : manuscripts) {
            if (manuscript.getAuthorId() != null)
                userIds.add(manuscript.getAuthorId());

            List<TeamAssignment> manuscriptAssignments =
                    assignmentsByManuscriptId.getOrDefault(manuscript.getManuscriptId(), List.of());
            for (TeamAssignment assignment : manuscriptAssignments)
                if (assignment.getUserId() != null)
                    userIds.add(assignment.getUserId());
        }

        Map<UUID, UserSummary> userMap = userIds.isEmpty()
                ? Collections.emptyMap()
                : userLookupService.findAllByIds(userIds);

        return manuscripts.stream()
                .map(manuscript -> ManuscriptResponse.from(
                        manuscript,
                        userMap,
                        assignmentsByManuscriptId.getOrDefault(manuscript.getManuscriptId(), List.of())
                ))
                .toList();
    }
}