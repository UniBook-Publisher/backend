package com.unibook.publisher.production.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.production.entity.request.*;
import com.unibook.publisher.production.entity.response.ManuscriptResponse;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface ManuscriptService {
    List<ManuscriptResponse> getMyManuscripts(AuthenticatedUser currentUser, ManuscriptStatus status);

    ManuscriptResponse getManuscriptById(UUID id, AuthenticatedUser currentUser);

    List<ManuscriptResponse> getManuscripts(ManuscriptStatus status);

    List<ManuscriptResponse> getManuscriptsForUser(UUID userId, UserRole role);

    ManuscriptResponse approveManuscript(UUID id, AuthenticatedUser currentUser, ManuscriptApprovalRequest request);

    ManuscriptResponse rejectManuscript(UUID id, AuthenticatedUser currentUser, ManuscriptRejectionRequest request);

    ManuscriptResponse postponeManuscript(UUID id, AuthenticatedUser currentUser, ManuscriptPostponementRequest request);

    ManuscriptResponse submitManuscript(AuthenticatedUser currentUser, ManuscriptSubmissionRequest request, MultipartFile draft);

    ManuscriptResponse updateManuscript(UUID id, ManuscriptUpdateRequest request, MultipartFile draft);

    void deleteManuscript(UUID id);
}
