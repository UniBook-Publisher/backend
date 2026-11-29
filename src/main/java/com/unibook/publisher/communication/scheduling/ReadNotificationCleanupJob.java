package com.unibook.publisher.communication.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.scheduling.InstanceInfo;
import com.unibook.publisher.communication.repository.NotificationRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

// ShedLock: лише на одному інстансі. Непрочитані сповіщення не видаляються
@Component
public class ReadNotificationCleanupJob {

    private final AppLogger logger;
    private final InstanceInfo instance;
    private final NotificationRepository notificationRepository;
    private final Duration retention;

    public ReadNotificationCleanupJob(AppLogger logger, InstanceInfo instance,
                                      NotificationRepository notificationRepository,
                                      @Value("${app.scheduling.notification-cleanup.retention:P30D}") Duration retention) {
        this.logger = logger;
        this.instance = instance;
        this.notificationRepository = notificationRepository;
        this.retention = retention;
    }

    @Scheduled(cron = "${app.scheduling.notification-cleanup.cron:0 30 2 * * *}")
    @SchedulerLock(name = "readNotificationCleanup", lockAtMostFor = "PT5M", lockAtLeastFor = "PT30S")
    public void deleteOldReadNotifications() {
        int deleted = notificationRepository.deleteReadCreatedBefore(Instant.now().minus(retention));
        logger.info("[{}] ShedLock readNotificationCleanup: видалено {} прочитаних сповіщень, старших за {} днів",
                instance.id(), deleted, retention.toDays());
    }
}
