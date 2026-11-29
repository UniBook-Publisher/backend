package com.unibook.publisher.communication.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.scheduling.InstanceInfo;
import com.unibook.publisher.communication.repository.NotificationRepository;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ReadNotificationCleanupJobTest {

    @Test
    void deleteOldReadNotifications_UsesRetentionAsCutoff() {
        NotificationRepository repository = mock(NotificationRepository.class);
        Instant expected = Instant.now().minus(Duration.ofDays(30));

        new ReadNotificationCleanupJob(mock(AppLogger.class), new InstanceInfo("instance-1", "8080"),
                repository, Duration.ofDays(30)).deleteOldReadNotifications();

        verify(repository).deleteReadCreatedBefore(argThat(cutoff ->
                Duration.between(expected, cutoff).abs().toSeconds() < 5));
    }
}
