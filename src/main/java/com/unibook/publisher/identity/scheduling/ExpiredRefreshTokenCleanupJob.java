package com.unibook.publisher.identity.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.scheduling.InstanceInfo;
import com.unibook.publisher.identity.repository.RefreshTokenRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

// ShedLock: лише на одному інстансі.
// Видаляємо тільки прострочені токени: відкликані, але дійсні, потрібні для виявлення повторного використання
@Component
public class ExpiredRefreshTokenCleanupJob {

    private final AppLogger logger;
    private final InstanceInfo instance;
    private final RefreshTokenRepository refreshTokenRepository;

    public ExpiredRefreshTokenCleanupJob(AppLogger logger, InstanceInfo instance,
                                         RefreshTokenRepository refreshTokenRepository) {
        this.logger = logger;
        this.instance = instance;
        this.refreshTokenRepository = refreshTokenRepository;
    }

    @Scheduled(cron = "${app.scheduling.refresh-token-cleanup.cron:0 0 * * * *}")
    @SchedulerLock(name = "expiredRefreshTokenCleanup", lockAtMostFor = "PT5M", lockAtLeastFor = "PT30S")
    public void deleteExpiredTokens() {
        int deleted = refreshTokenRepository.deleteExpiredBefore(Instant.now());
        logger.info("[{}] ShedLock expiredRefreshTokenCleanup: видалено {} прострочених refresh-токенів",
                instance.id(), deleted);
    }
}
