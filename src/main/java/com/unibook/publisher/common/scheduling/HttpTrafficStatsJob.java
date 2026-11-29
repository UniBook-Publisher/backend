package com.unibook.publisher.common.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// @Scheduled: виконується на кожному інстансі, рахує запити, оброблені саме ним
@Component
public class HttpTrafficStatsJob {

    private final AppLogger logger;
    private final InstanceInfo instance;
    private final MeterRegistry meterRegistry;
    private long lastTotal = 0;

    public HttpTrafficStatsJob(AppLogger logger, InstanceInfo instance, MeterRegistry meterRegistry) {
        this.logger = logger;
        this.instance = instance;
        this.meterRegistry = meterRegistry;
    }

    @Scheduled(fixedRateString = "${app.scheduling.http-stats.rate:PT1M}", initialDelayString = "PT30S")
    public void logHttpStats() {
        long total = meterRegistry.find("http.server.requests").timers().stream()
                .mapToLong(Timer::count)
                .sum();
        logger.info("[{}] HTTP: {} запитів з минулої перевірки, всього {}", instance.id(), total - lastTotal, total);
        lastTotal = total;
    }
}
