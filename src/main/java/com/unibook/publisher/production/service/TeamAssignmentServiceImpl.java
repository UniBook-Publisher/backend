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
import com.unibook.publisher.production.entity.response.ActiveProjectSummary;
import com.unibook.publisher.production.entity.response.TeamAssignmentResponse;
import com.unibook.publisher.production.entity.response.WorkerWorkloadResponse;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import com.unibook.publisher.production.repository.ManuscriptRepository;
import com.unibook.publisher.production.repository.TeamAssignmentRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class TeamAssignmentServiceImpl implements TeamAssignmentService {
    private final TeamAssignmentRepository teamAssignmentRepository;
    private final ManuscriptRepository manuscriptRepository;
    private final UserLookupService userLookupService;
    private final AppLogger logger;

    public TeamAssignmentServiceImpl(
            TeamAssignmentRepository teamAssignmentRepository,
            ManuscriptRepository manuscriptRepository,
            UserLookupService userLookupService,
            AppLogger logger
    ) {
        this.teamAssignmentRepository = teamAssignmentRepository;
        this.manuscriptRepository = manuscriptRepository;
        this.userLookupService = userLookupService;
        this.logger = logger;
    }

    @Override
    @Transactional
    public TeamAssignmentResponse assign(UUID manuscriptId, UUID userId, UserRole role) {
        validateAssignableRole(role);

        Manuscript manuscript = manuscriptRepository.findById(manuscriptId)
                .orElseThrow(() -> new ManuscriptNotFoundException(manuscriptId));

        Optional<TeamAssignment> existingOpt =
                teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, role);

        if (existingOpt.isPresent()) {
            TeamAssignment existing = existingOpt.get();
            if (Objects.equals(existing.getUserId(), userId)) {
                return TeamAssignmentResponse.from(existing);
            }
            teamAssignmentRepository.delete(existing);
            teamAssignmentRepository.flush();
        }

        TeamAssignment assignment = new TeamAssignment(
                null,
                manuscript,
                userId,
                role,
                Instant.now()
        );
        TeamAssignment saved = teamAssignmentRepository.save(assignment);

        logger.info(
                "Created team assignment {}: user {} assigned as {} to manuscript {}",
                saved.getAssignmentId(),
                userId,
                role,
                manuscriptId
        );

        return TeamAssignmentResponse.from(saved);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('CHIEF_EDITOR')")
    public TeamAssignmentResponse replaceAssignment(UUID manuscriptId, UUID userId, UserRole role) {
        validateAssignableRole(role);

        UserSummary targetUser = userLookupService.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        if (targetUser.role() != role) {
            throw new InvalidStaffRoleException(userId, role, targetUser.role());
        }

        return assign(manuscriptId, userId, role);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('CHIEF_EDITOR')")
    public void unassign(UUID manuscriptId, UserRole role) {
        validateAssignableRole(role);

        if (!manuscriptRepository.existsById(manuscriptId)) {
            throw new ManuscriptNotFoundException(manuscriptId);
        }

        teamAssignmentRepository.findByManuscript_ManuscriptIdAndRole(manuscriptId, role)
                .ifPresent(existing -> {
                    teamAssignmentRepository.delete(existing);
                    logger.info(
                            "Removed team assignment {}: role {} unassigned from manuscript {}",
                            existing.getAssignmentId(),
                            role,
                            manuscriptId
                    );
                });
    }

    @Override
    @PreAuthorize("hasRole('CHIEF_EDITOR')")
    public List<WorkerWorkloadResponse> getWorkersWorkload(UserRole role) {
        validateAssignableRole(role);

        ManuscriptStatus activeStatus = (role == UserRole.EDITOR)
                ? ManuscriptStatus.IN_PROGRESS
                : ManuscriptStatus.IN_DESIGN;

        List<UserSummary> workers = userLookupService.findAllByRole(role);
        if (workers.isEmpty()) {
            return List.of();
        }

        Map<UUID, List<ActiveProjectSummary>> activeProjectsByUserId =
                teamAssignmentRepository.findActiveAssignmentsByRoleAndStatus(role, activeStatus).stream()
                        .collect(Collectors.groupingBy(
                                TeamAssignment::getUserId,
                                Collectors.mapping(
                                        ta -> new ActiveProjectSummary(
                                                ta.getManuscript().getManuscriptId(),
                                                ta.getManuscript().getTitle(),
                                                ta.getManuscript().getStatus()
                                        ),
                                        Collectors.toList()
                                )
                        ));

        return workers.stream()
                .map(worker -> {
                    List<ActiveProjectSummary> projects =
                            activeProjectsByUserId.getOrDefault(worker.id(), List.of());
                    return new WorkerWorkloadResponse(
                            worker.id(),
                            worker.displayName(),
                            role,
                            projects.size(),
                            projects
                    );
                })
                .sorted(Comparator
                        .comparingInt(WorkerWorkloadResponse::activeProjectsCount)
                        .thenComparing(
                                WorkerWorkloadResponse::displayName,
                                Comparator.nullsLast(String::compareToIgnoreCase)
                        ))
                .toList();
    }

    @Override
    public List<UUID> getManuscriptIdsForUser(UUID userId, UserRole role) {
        return teamAssignmentRepository.findManuscriptIdsByUserIdAndRole(userId, role);
    }

    @Override
    public boolean isUserAssigned(UUID manuscriptId, UUID userId) {
        return teamAssignmentRepository.existsByManuscript_ManuscriptIdAndUserId(manuscriptId, userId);
    }

    @Override
    public List<TeamAssignment> getAssignmentsForManuscript(UUID manuscriptId) {
        return teamAssignmentRepository.findByManuscript_ManuscriptId(manuscriptId);
    }

    @Override
    public List<TeamAssignment> getAssignmentsForManuscripts(Collection<UUID> manuscriptIds) {
        if (manuscriptIds == null || manuscriptIds.isEmpty()) {
            return Collections.emptyList();
        }
        return teamAssignmentRepository.findByManuscript_ManuscriptIdIn(manuscriptIds);
    }

    private void validateAssignableRole(UserRole role) {
        if (role != UserRole.EDITOR && role != UserRole.DESIGNER) {
            throw new InvalidAssignableRoleException(role);
        }
    }
}