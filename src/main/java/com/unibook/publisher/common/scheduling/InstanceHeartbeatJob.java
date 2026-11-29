package com.unibook.publisher.common.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;

// @Scheduled: виконується на кожному інстансі
@Component
public class InstanceHeartbeatJob {

    private final AppLogger logger;
    private final InstanceInfo instance;

    public InstanceHeartbeatJob(AppLogger logger, InstanceInfo instance) {
        this.logger = logger;
        this.instance = instance;
    }

    @Scheduled(fixedRateString = "${app.scheduling.heartbeat.rate:PT30S}", initialDelayString = "PT10S")
    public void logHeartbeat() {
        Runtime runtime = Runtime.getRuntime();
        long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
        long uptimeSec = ManagementFactory.getRuntimeMXBean().getUptime() / 1000;
        logger.info("[{}] Heartbeat: аптайм {} с, heap {} MB, потоків {}",
                instance.id(), uptimeSec, usedMb, Thread.activeCount());
    }
}
