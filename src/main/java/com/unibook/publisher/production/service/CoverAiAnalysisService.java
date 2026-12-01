package com.unibook.publisher.production.service;

import com.unibook.publisher.common.security.AuthenticatedUser;
import com.unibook.publisher.production.entity.response.CoverAiAnalysisResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface CoverAiAnalysisService {

    CoverAiAnalysisResponse analyzeCover(MultipartFile file, UUID manuscriptId, AuthenticatedUser currentUser);

    List<CoverAiAnalysisResponse> getAnalysisHistory(String verdict);
}
