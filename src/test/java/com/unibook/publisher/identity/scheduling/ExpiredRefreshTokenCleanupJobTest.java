package com.unibook.publisher.identity.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.scheduling.InstanceInfo;
import com.unibook.publisher.identity.repository.RefreshTokenRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ExpiredRefreshTokenCleanupJobTest {

    @Test
    void deleteExpiredTokens_DeletesTokensExpiredBeforeNow() {
        RefreshTokenRepository repository = mock(RefreshTokenRepository.class);
        Instant before = Instant.now();

        new ExpiredRefreshTokenCleanupJob(mock(AppLogger.class), new InstanceInfo("instance-1", "8080"), repository)
                .deleteExpiredTokens();

        verify(repository).deleteExpiredBefore(argThat(now -> !now.isBefore(before)));
    }
}
