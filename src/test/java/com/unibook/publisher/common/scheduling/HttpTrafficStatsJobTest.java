package com.unibook.publisher.common.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class HttpTrafficStatsJobTest {

    private static final String MESSAGE = "[{}] HTTP: {} запитів з минулої перевірки, всього {}";

    @Test
    void logHttpStats_ReportsRequestsSinceLastRun() {
        AppLogger logger = mock(AppLogger.class);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        Timer timer = Timer.builder("http.server.requests").register(registry);
        HttpTrafficStatsJob job = new HttpTrafficStatsJob(logger, new InstanceInfo("instance-1", "8080"), registry);

        timer.record(Duration.ofMillis(10));
        timer.record(Duration.ofMillis(10));
        job.logHttpStats();
        timer.record(Duration.ofMillis(10));
        job.logHttpStats();

        verify(logger).info(MESSAGE, "instance-1", 2L, 2L);
        verify(logger).info(MESSAGE, "instance-1", 1L, 3L);
    }
}
