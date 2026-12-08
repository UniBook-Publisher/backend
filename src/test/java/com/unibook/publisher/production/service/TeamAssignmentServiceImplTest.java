package com.unibook.publisher.production.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.exception.badrequest.InvalidAssignableRoleException;
import com.unibook.publisher.common.exception.business.InvalidStaffRoleException;
import com.unibook.publisher.common.exception.notfound.ManuscriptNotFoundException;
import com.unibook.publisher.common.exception.notfound.UserNotFoundException;
import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.identity.api.UserLookupService;
import com.unibook.publisher.identity.api.UserSummary;
import com.unibook.publisher.production.entity.Manuscript;
import com.unibook.publisher.production.entity.TeamAssignment;
import com.unibook.publisher.production.entity.response.TeamAssignmentResponse;
import com.unibook.publisher.production.entity.response.WorkerWorkloadResponse;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import com.unibook.publisher.production.repository.ManuscriptRepository;
import com.unibook.publisher.production.repository.TeamAssignmentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class TeamAssignmentServiceImplTest {

    @Mock
    private TeamAssignmentRepository teamAssignmentRepository;

    @Mock
    private ManuscriptRepository manuscriptRepository;

    @Mock
    private UserLookupService userLookupService;

    @Mock
    private AppLogger logger;

    @InjectMocks
    private TeamAssignmentServiceImpl teamAssignmentService;

    @Test
    @DisplayName("Успішне призначення користувача в команду, коли слот вільний")
    void assign_Success() {
        UUID manuscriptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Manuscript manuscript = buildManuscript(manuscriptId, "Гаррі Поттер", ManuscriptStatus.IN_PROGRESS);

        when(manuscriptRepository.findById(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, UserRole.EDITOR))
                .thenReturn(Optional.empty());
        when(teamAssignmentRepository.save(any(TeamAssignment.class))).thenAnswer(i -> i.getArgument(0));

        TeamAssignmentResponse response = teamAssignmentService.assign(manuscriptId, userId, UserRole.EDITOR);

        assertNotNull(response);
        assertEquals(manuscriptId, response.manuscriptId());
        assertEquals(userId, response.userId());
        assertEquals(UserRole.EDITOR, response.role());

        verify(teamAssignmentRepository, never()).delete(any());
        verify(teamAssignmentRepository, times(1)).save(any(TeamAssignment.class));
    }

    @Test
    @DisplayName("Повторне призначення того самого користувача повертає існуючий запис без перезапису")
    void assign_SameUserAlreadyAssigned_ReturnsExisting() {
        UUID manuscriptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Manuscript manuscript = buildManuscript(manuscriptId, "Гаррі Поттер", ManuscriptStatus.IN_PROGRESS);
        TeamAssignment existing = new TeamAssignment(UUID.randomUUID(), manuscript, userId, UserRole.EDITOR, Instant.now());

        when(manuscriptRepository.findById(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, UserRole.EDITOR))
                .thenReturn(Optional.of(existing));

        TeamAssignmentResponse response = teamAssignmentService.assign(manuscriptId, userId, UserRole.EDITOR);

        assertNotNull(response);
        assertEquals(existing.getAssignmentId(), response.assignmentId());
        assertEquals(userId, response.userId());

        verify(teamAssignmentRepository, never()).delete(any());
        verify(teamAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Призначення іншого користувача видаляє попереднє призначення та створює нове")
    void assign_DifferentUserAlreadyAssigned_ReplacesExisting() {
        UUID manuscriptId = UUID.randomUUID();
        UUID oldUserId = UUID.randomUUID();
        UUID newUserId = UUID.randomUUID();
        Manuscript manuscript = buildManuscript(manuscriptId, "Гаррі Поттер", ManuscriptStatus.IN_PROGRESS);
        TeamAssignment existing = new TeamAssignment(UUID.randomUUID(), manuscript, oldUserId, UserRole.EDITOR, Instant.now());

        when(manuscriptRepository.findById(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, UserRole.EDITOR))
                .thenReturn(Optional.of(existing));
        when(teamAssignmentRepository.save(any(TeamAssignment.class))).thenAnswer(i -> i.getArgument(0));

        TeamAssignmentResponse response = teamAssignmentService.assign(manuscriptId, newUserId, UserRole.EDITOR);

        assertNotNull(response);
        assertEquals(newUserId, response.userId());

        verify(teamAssignmentRepository).delete(existing);
        verify(teamAssignmentRepository).flush();
        verify(teamAssignmentRepository).save(any(TeamAssignment.class));
    }

    @Test
    @DisplayName("Призначення невалідної ролі кидає InvalidAssignableRoleException")
    void assign_InvalidRole_ThrowsException() {
        UUID manuscriptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        assertThrows(InvalidAssignableRoleException.class,
                () -> teamAssignmentService.assign(manuscriptId, userId, UserRole.AUTHOR));
        assertThrows(InvalidAssignableRoleException.class,
                () -> teamAssignmentService.assign(manuscriptId, userId, null));

        verifyNoInteractions(manuscriptRepository, teamAssignmentRepository);
    }

    @Test
    @DisplayName("Рукопис не знайдено під час призначення")
    void assign_ResourceNotFoundException() {
        UUID manuscriptId = UUID.randomUUID();
        UUID randomUserId = UUID.randomUUID();
        when(manuscriptRepository.findById(manuscriptId)).thenReturn(Optional.empty());

        assertThrows(ManuscriptNotFoundException.class,
                () -> teamAssignmentService.assign(manuscriptId, randomUserId, UserRole.EDITOR));
        verify(teamAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("replaceAssignment успішно призначає працівника з відповідною роллю")
    void replaceAssignment_Success() {
        UUID manuscriptId = UUID.randomUUID();
        UUID designerId = UUID.randomUUID();
        Manuscript manuscript = buildManuscript(manuscriptId, "Дюна", ManuscriptStatus.IN_DESIGN);
        UserSummary designer = new UserSummary(designerId, "Ірина Коваль", "designer@gmail.com", UserRole.DESIGNER, null);

        when(userLookupService.findById(designerId)).thenReturn(Optional.of(designer));
        when(manuscriptRepository.findById(manuscriptId)).thenReturn(Optional.of(manuscript));
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, UserRole.DESIGNER))
                .thenReturn(Optional.empty());
        when(teamAssignmentRepository.save(any(TeamAssignment.class))).thenAnswer(i -> i.getArgument(0));

        TeamAssignmentResponse response = teamAssignmentService.replaceAssignment(manuscriptId, designerId, UserRole.DESIGNER);

        assertNotNull(response);
        assertEquals(designerId, response.userId());
        assertEquals(UserRole.DESIGNER, response.role());
    }

    @Test
    @DisplayName("replaceAssignment кидає винятки при невалідній ролі слоту, відсутньому або невідповідному користувачу")
    void replaceAssignment_ValidationErrors() {
        UUID manuscriptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        assertThrows(InvalidAssignableRoleException.class,
                () -> teamAssignmentService.replaceAssignment(manuscriptId, userId, UserRole.CHIEF_EDITOR));

        when(userLookupService.findById(userId)).thenReturn(Optional.empty());
        assertThrows(UserNotFoundException.class,
                () -> teamAssignmentService.replaceAssignment(manuscriptId, userId, UserRole.EDITOR));

        UserSummary authorSummary = new UserSummary(userId, "Автор", "author@gmail.com", UserRole.AUTHOR, null);
        when(userLookupService.findById(userId)).thenReturn(Optional.of(authorSummary));
        assertThrows(InvalidStaffRoleException.class,
                () -> teamAssignmentService.replaceAssignment(manuscriptId, userId, UserRole.EDITOR));

        verifyNoInteractions(manuscriptRepository, teamAssignmentRepository);
    }

    @Test
    @DisplayName("unassign видаляє призначення, якщо воно існує")
    void unassign_ExistingAssignment_Deletes() {
        UUID manuscriptId = UUID.randomUUID();
        Manuscript manuscript = buildManuscript(manuscriptId, "Дюна", ManuscriptStatus.IN_PROGRESS);
        TeamAssignment existing = new TeamAssignment(UUID.randomUUID(), manuscript, UUID.randomUUID(), UserRole.EDITOR, Instant.now());

        when(manuscriptRepository.existsById(manuscriptId)).thenReturn(true);
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, UserRole.EDITOR))
                .thenReturn(Optional.of(existing));

        teamAssignmentService.unassign(manuscriptId, UserRole.EDITOR);

        verify(teamAssignmentRepository).delete(existing);
    }

    @Test
    @DisplayName("unassign не виконує видалення, якщо слот вже порожній")
    void unassign_NoAssignment_DoesNothing() {
        UUID manuscriptId = UUID.randomUUID();

        when(manuscriptRepository.existsById(manuscriptId)).thenReturn(true);
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, UserRole.DESIGNER))
                .thenReturn(Optional.empty());

        teamAssignmentService.unassign(manuscriptId, UserRole.DESIGNER);

        verify(teamAssignmentRepository, never()).delete(any());
    }

    @Test
    @DisplayName("unassign кидає винятки при невалідній ролі або відсутньому рукописі")
    void unassign_ValidationErrors() {
        UUID manuscriptId = UUID.randomUUID();

        assertThrows(InvalidAssignableRoleException.class,
                () -> teamAssignmentService.unassign(manuscriptId, UserRole.ADMIN));

        when(manuscriptRepository.existsById(manuscriptId)).thenReturn(false);
        assertThrows(ManuscriptNotFoundException.class,
                () -> teamAssignmentService.unassign(manuscriptId, UserRole.EDITOR));
    }

    @Test
    @DisplayName("getWorkersWorkload для EDITOR повертає відсортований список із активними проєктами IN_PROGRESS")
    void getWorkersWorkload_Editor_Success() {
        UUID busyEditorId = UUID.randomUUID();
        UUID freeNamedEditorId = UUID.randomUUID();
        UUID freeUnnamedEditorId = UUID.randomUUID();

        UserSummary busyEditor = new UserSummary(busyEditorId, "Тарас Шевченко", "t@gmail.com", UserRole.EDITOR, null);
        UserSummary freeNamedEditor = new UserSummary(freeNamedEditorId, "Леся Українка", "l@gmail.com", UserRole.EDITOR, null);
        UserSummary freeUnnamedEditor = new UserSummary(freeUnnamedEditorId, null, "u@gmail.com", UserRole.EDITOR, null);

        UUID activeManuscriptId = UUID.randomUUID();
        Manuscript activeManuscript = buildManuscript(activeManuscriptId, "Кобзар", ManuscriptStatus.IN_PROGRESS);
        TeamAssignment activeAssignment = new TeamAssignment(
                UUID.randomUUID(), activeManuscript, busyEditorId, UserRole.EDITOR, Instant.now()
        );

        when(userLookupService.findAllByRole(UserRole.EDITOR))
                .thenReturn(List.of(busyEditor, freeUnnamedEditor, freeNamedEditor));
        when(teamAssignmentRepository.findActiveAssignmentsByRoleAndStatus(UserRole.EDITOR, ManuscriptStatus.IN_PROGRESS))
                .thenReturn(List.of(activeAssignment));

        List<WorkerWorkloadResponse> result = teamAssignmentService.getWorkersWorkload(UserRole.EDITOR);

        assertEquals(3, result.size());
        assertEquals(freeNamedEditorId, result.get(0).userId());
        assertEquals(0, result.get(0).activeProjectsCount());
        assertEquals(freeUnnamedEditorId, result.get(1).userId());
        assertEquals(0, result.get(1).activeProjectsCount());
        assertEquals(busyEditorId, result.get(2).userId());
        assertEquals(1, result.get(2).activeProjectsCount());
        assertEquals(activeManuscriptId, result.get(2).activeProjects().getFirst().manuscriptId());
        assertEquals("Кобзар", result.get(2).activeProjects().getFirst().title());
        assertEquals(ManuscriptStatus.IN_PROGRESS, result.get(2).activeProjects().getFirst().status());
    }

    @Test
    @DisplayName("getWorkersWorkload для DESIGNER використовує статус IN_DESIGN і повертає порожній список, якщо дизайнерів немає")
    void getWorkersWorkload_Designer_Empty() {
        when(userLookupService.findAllByRole(UserRole.DESIGNER)).thenReturn(List.of());

        List<WorkerWorkloadResponse> result = teamAssignmentService.getWorkersWorkload(UserRole.DESIGNER);

        assertTrue(result.isEmpty());
        verify(teamAssignmentRepository, never()).findActiveAssignmentsByRoleAndStatus(any(), any());
    }

    @Test
    @DisplayName("getWorkersWorkload кидає InvalidAssignableRoleException для непідтримуваної ролі")
    void getWorkersWorkload_InvalidRole_ThrowsException() {
        assertThrows(InvalidAssignableRoleException.class,
                () -> teamAssignmentService.getWorkersWorkload(UserRole.ACCOUNTANT));
    }

    @Test
    @DisplayName("Повернення id рукописів користувача за роллю")
    void getManuscriptIdsForUser_Success() {
        UUID userId = UUID.randomUUID();
        List<UUID> ids = List.of(UUID.randomUUID(), UUID.randomUUID());
        when(teamAssignmentRepository.findManuscriptIdsByUserIdAndRole(userId, UserRole.DESIGNER)).thenReturn(ids);

        List<UUID> result = teamAssignmentService.getManuscriptIdsForUser(userId, UserRole.DESIGNER);

        assertEquals(ids, result);
        verify(teamAssignmentRepository, times(1)).findManuscriptIdsByUserIdAndRole(userId, UserRole.DESIGNER);
    }

    @Test
    @DisplayName("Порожній список, якщо призначень немає")
    void getManuscriptIdsForUser_Empty() {
        UUID userId = UUID.randomUUID();
        when(teamAssignmentRepository.findManuscriptIdsByUserIdAndRole(userId, UserRole.EDITOR)).thenReturn(List.of());

        List<UUID> result = teamAssignmentService.getManuscriptIdsForUser(userId, UserRole.EDITOR);

        assertTrue(result.isEmpty());
        verify(teamAssignmentRepository, times(1)).findManuscriptIdsByUserIdAndRole(userId, UserRole.EDITOR);
    }

    @Test
    @DisplayName("isUserAssigned перевіряє наявність призначення користувача на рукопис")
    void isUserAssigned_ReturnsExpected() {
        UUID manuscriptId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(teamAssignmentRepository.existsByManuscript_ManuscriptIdAndUserId(manuscriptId, userId)).thenReturn(true);
        assertTrue(teamAssignmentService.isUserAssigned(manuscriptId, userId));

        when(teamAssignmentRepository.existsByManuscript_ManuscriptIdAndUserId(manuscriptId, userId)).thenReturn(false);
        assertFalse(teamAssignmentService.isUserAssigned(manuscriptId, userId));
    }

    @Test
    @DisplayName("getAssignmentsForManuscript та getAssignmentsForManuscripts повертають списки призначень")
    void getAssignments_Success() {
        UUID manuscriptId = UUID.randomUUID();
        TeamAssignment assignment = mock(TeamAssignment.class);

        when(teamAssignmentRepository.findByManuscript_ManuscriptId(manuscriptId)).thenReturn(List.of(assignment));
        assertEquals(List.of(assignment), teamAssignmentService.getAssignmentsForManuscript(manuscriptId));

        assertTrue(teamAssignmentService.getAssignmentsForManuscripts(null).isEmpty());
        assertTrue(teamAssignmentService.getAssignmentsForManuscripts(List.of()).isEmpty());

        List<UUID> ids = List.of(manuscriptId);
        when(teamAssignmentRepository.findByManuscript_ManuscriptIdIn(ids)).thenReturn(List.of(assignment));
        assertEquals(List.of(assignment), teamAssignmentService.getAssignmentsForManuscripts(ids));
    }

    private Manuscript buildManuscript(UUID id, String title, ManuscriptStatus status) {
        return new Manuscript(
                id,
                title,
                UUID.randomUUID(),
                status,
                Set.of(),
                "Анотація до книги " + title,
                "url",
                Instant.now()
        );
    }
}