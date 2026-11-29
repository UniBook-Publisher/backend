package com.unibook.publisher.common.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConnectionPoolStatsJobTest {

    private final AppLogger logger = mock(AppLogger.class);
    private final InstanceInfo instance = new InstanceInfo("instance-1", "8080");

    @Test
    void logPoolStats_LogsHikariPoolState() {
        HikariDataSource dataSource = mock(HikariDataSource.class);
        HikariPoolMXBean pool = mock(HikariPoolMXBean.class);
        when(dataSource.getHikariPoolMXBean()).thenReturn(pool);
        when(pool.getActiveConnections()).thenReturn(2);
        when(pool.getIdleConnections()).thenReturn(8);
        when(pool.getTotalConnections()).thenReturn(10);

        new ConnectionPoolStatsJob(logger, instance, dataSource).logPoolStats();

        verify(logger).info("[{}] Пул з'єднань БД: активних {}, вільних {}, всього {}", "instance-1", 2, 8, 10);
    }

    @Test
    void logPoolStats_SkipsWhenPoolNotStarted() {
        new ConnectionPoolStatsJob(logger, instance, mock(HikariDataSource.class)).logPoolStats();

        verifyNoInteractions(logger);
    }

    @Test
    void logPoolStats_SkipsNonHikariDataSource() {
        new ConnectionPoolStatsJob(logger, instance, mock(DataSource.class)).logPoolStats();

        verifyNoInteractions(logger);
    }
}
