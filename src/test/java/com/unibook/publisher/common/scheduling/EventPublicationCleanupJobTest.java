package com.unibook.publisher.common.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.events.CompletedEventPublications;

import java.time.Duration;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class EventPublicationCleanupJobTest {

    @Test
    void deleteOldCompletedPublications_DeletesOlderThanRetention() {
        CompletedEventPublications publications = mock(CompletedEventPublications.class);

        new EventPublicationCleanupJob(mock(AppLogger.class), new InstanceInfo("instance-1", "8080"),
                publications, Duration.ofDays(7)).deleteOldCompletedPublications();

        verify(publications).deletePublicationsOlderThan(Duration.ofDays(7));
    }
}
