package com.unibook.publisher.production.service;

import com.unibook.publisher.production.api.ProductionStatsDto;
import com.unibook.publisher.production.api.ProductionStatsService;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import com.unibook.publisher.production.enums.ThreadStatus;
import com.unibook.publisher.production.repository.ChapterRepository;
import com.unibook.publisher.production.repository.FeedbackThreadRepository;
import com.unibook.publisher.production.repository.ManuscriptRepository;
import com.unibook.publisher.production.repository.RevisionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductionStatsServiceImpl implements ProductionStatsService {
    private final ManuscriptRepository manuscriptRepository;
    private final ChapterRepository chapterRepository;
    private final RevisionRepository revisionRepository;
    private final FeedbackThreadRepository feedbackThreadRepository;

    public ProductionStatsServiceImpl(
            ManuscriptRepository manuscriptRepository,
            ChapterRepository chapterRepository,
            RevisionRepository revisionRepository,
            FeedbackThreadRepository feedbackThreadRepository
    ) {
        this.manuscriptRepository = manuscriptRepository;
        this.chapterRepository = chapterRepository;
        this.revisionRepository = revisionRepository;
        this.feedbackThreadRepository = feedbackThreadRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public ProductionStatsDto getStats() {
        var recentManuscripts = manuscriptRepository.findTop5ByOrderBySubmittedAtDesc().stream()
                .map(m -> new ProductionStatsDto.RecentManuscriptItem(
                        m.getManuscriptId(),
                        m.getTitle(),
                        m.getStatus(),
                        m.getSubmittedAt()
                ))
                .toList();

        var topGenres = manuscriptRepository.findTopGenres(PageRequest.of(0, 5)).stream()
                .map(row -> new ProductionStatsDto.GenreCountItem(
                        (String) row[0],
                        ((Number) row[1]).longValue()
                ))
                .toList();

        return new ProductionStatsDto(
                manuscriptRepository.count(),
                manuscriptRepository.countByStatus(ManuscriptStatus.SUBMITTED),
                manuscriptRepository.countByStatus(ManuscriptStatus.POSTPONED),
                manuscriptRepository.countByStatus(ManuscriptStatus.IN_PROGRESS),
                manuscriptRepository.countByStatus(ManuscriptStatus.TEXT_APPROVED),
                manuscriptRepository.countByStatus(ManuscriptStatus.IN_DESIGN),
                manuscriptRepository.countByStatus(ManuscriptStatus.PUBLISHED),
                manuscriptRepository.countByStatus(ManuscriptStatus.REJECTED),
                chapterRepository.count(),
                revisionRepository.count(),
                feedbackThreadRepository.countByStatus(ThreadStatus.OPEN),
                feedbackThreadRepository.countByStatus(ThreadStatus.RESOLVED),
                recentManuscripts,
                topGenres
        );
    }
}
