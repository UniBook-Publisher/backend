package com.unibook.publisher.production.service;

import com.unibook.publisher.production.api.ProductionStatsDto;
import com.unibook.publisher.production.entity.Manuscript;
import com.unibook.publisher.production.enums.ManuscriptStatus;
import com.unibook.publisher.production.enums.ThreadStatus;
import com.unibook.publisher.production.repository.ChapterRepository;
import com.unibook.publisher.production.repository.FeedbackThreadRepository;
import com.unibook.publisher.production.repository.ManuscriptRepository;
import com.unibook.publisher.production.repository.RevisionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductionStatsServiceImplTest {

    @Mock
    private ManuscriptRepository manuscriptRepository;
    @Mock
    private ChapterRepository chapterRepository;
    @Mock
    private RevisionRepository revisionRepository;
    @Mock
    private FeedbackThreadRepository feedbackThreadRepository;

    @InjectMocks
    private ProductionStatsServiceImpl service;

    @Test
    void getStats_returnsAllManuscriptAndEditorialMetrics() {
        var manuscriptId = UUID.randomUUID();
        var now = Instant.now();
        var manuscript = new Manuscript();
        manuscript.setManuscriptId(manuscriptId);
        manuscript.setTitle("Test Book");
        manuscript.setStatus(ManuscriptStatus.IN_PROGRESS);
        manuscript.setSubmittedAt(now);

        when(manuscriptRepository.count()).thenReturn(20L);
        when(manuscriptRepository.countByStatus(ManuscriptStatus.SUBMITTED)).thenReturn(4L);
        when(manuscriptRepository.countByStatus(ManuscriptStatus.POSTPONED)).thenReturn(2L);
        when(manuscriptRepository.countByStatus(ManuscriptStatus.IN_PROGRESS)).thenReturn(5L);
        when(manuscriptRepository.countByStatus(ManuscriptStatus.TEXT_APPROVED)).thenReturn(3L);
        when(manuscriptRepository.countByStatus(ManuscriptStatus.IN_DESIGN)).thenReturn(2L);
        when(manuscriptRepository.countByStatus(ManuscriptStatus.PUBLISHED)).thenReturn(3L);
        when(manuscriptRepository.countByStatus(ManuscriptStatus.REJECTED)).thenReturn(1L);
        when(chapterRepository.count()).thenReturn(42L);
        when(revisionRepository.count()).thenReturn(85L);
        when(feedbackThreadRepository.countByStatus(ThreadStatus.OPEN)).thenReturn(6L);
        when(feedbackThreadRepository.countByStatus(ThreadStatus.RESOLVED)).thenReturn(19L);
        when(manuscriptRepository.findTop5ByOrderBySubmittedAtDesc()).thenReturn(List.of(manuscript));
        when(manuscriptRepository.findTopGenres(PageRequest.of(0, 5)))
                .thenReturn(List.<Object[]>of(new Object[]{"Fantasy", 7L}));

        ProductionStatsDto result = service.getStats();

        assertThat(result.totalManuscripts()).isEqualTo(20L);
        assertThat(result.submitted()).isEqualTo(4L);
        assertThat(result.postponed()).isEqualTo(2L);
        assertThat(result.inProgress()).isEqualTo(5L);
        assertThat(result.textApproved()).isEqualTo(3L);
        assertThat(result.inDesign()).isEqualTo(2L);
        assertThat(result.published()).isEqualTo(3L);
        assertThat(result.rejected()).isEqualTo(1L);
        assertThat(result.totalChapters()).isEqualTo(42L);
        assertThat(result.totalRevisions()).isEqualTo(85L);
        assertThat(result.openThreads()).isEqualTo(6L);
        assertThat(result.resolvedThreads()).isEqualTo(19L);
        assertThat(result.recentManuscripts()).hasSize(1);
        assertThat(result.recentManuscripts().getFirst().title()).isEqualTo("Test Book");
        assertThat(result.topGenres()).containsExactly(new ProductionStatsDto.GenreCountItem("Fantasy", 7L));
    }
}
