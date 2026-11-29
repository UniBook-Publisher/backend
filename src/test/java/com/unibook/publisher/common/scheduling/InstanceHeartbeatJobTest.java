package com.unibook.publisher.common.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class InstanceHeartbeatJobTest {

    @Test
    void logHeartbeat_LogsInstanceState() {
        AppLogger logger = mock(AppLogger.class);

        new InstanceHeartbeatJob(logger, new InstanceInfo("instance-1", "8080")).logHeartbeat();

        verify(logger).info(anyString(), eq("instance-1"), any(), any(), any());
    }
}
