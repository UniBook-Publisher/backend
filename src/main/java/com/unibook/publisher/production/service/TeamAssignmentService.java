package com.unibook.publisher.production.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.production.entity.TeamAssignment;
import com.unibook.publisher.production.entity.response.TeamAssignmentResponse;
import com.unibook.publisher.production.entity.response.WorkerWorkloadResponse;

import java.util.Collection;
import java.util.UUID;
import java.util.List;

public interface TeamAssignmentService {
    TeamAssignmentResponse assign(UUID manuscriptId, UUID userId, UserRole role);

    TeamAssignmentResponse replaceAssignment(UUID manuscriptId, UUID userId, UserRole role);

    void unassign(UUID manuscriptId, UserRole role);

    List<WorkerWorkloadResponse> getWorkersWorkload(UserRole role);

    List<UUID> getManuscriptIdsForUser(UUID userId, UserRole role);

    boolean isUserAssigned(UUID manuscriptId, UUID userId);

    List<TeamAssignment> getAssignmentsForManuscript(UUID manuscriptId);

    List<TeamAssignment> getAssignmentsForManuscripts(Collection<UUID> manuscriptIds);
}