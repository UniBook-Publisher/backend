package com.unibook.publisher.common.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

// ShedLock: лише на одному інстансі. Modulith не видаляє оброблені події з event_publication сам
@Component
public class EventPublicationCleanupJob {

    private final AppLogger logger;
    private final InstanceInfo instance;
    private final CompletedEventPublications completedPublications;
    private final Duration retention;

    public EventPublicationCleanupJob(AppLogger logger, InstanceInfo instance,
                                      CompletedEventPublications completedPublications,
                                      @Value("${app.scheduling.event-cleanup.retention:P7D}") Duration retention) {
        this.logger = logger;
        this.instance = instance;
        this.completedPublications = completedPublications;
        this.retention = retention;
    }

    @Scheduled(cron = "${app.scheduling.event-cleanup.cron:0 0 3 * * *}")
    @SchedulerLock(name = "eventPublicationCleanup", lockAtMostFor = "PT5M", lockAtLeastFor = "PT30S")
    public void deleteOldCompletedPublications() {
        completedPublications.deletePublicationsOlderThan(retention);
        logger.info("[{}] ShedLock eventPublicationCleanup: видалено оброблені події, старші за {} днів",
                instance.id(), retention.toDays());
    }
}
