package com.unibook.publisher.common.scheduling;

import com.unibook.publisher.common.logging.AppLogger;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

// @Scheduled: виконується на кожному інстансі, бо пул з'єднань у кожного свій
@Component
public class ConnectionPoolStatsJob {

    private final AppLogger logger;
    private final InstanceInfo instance;
    private final DataSource dataSource;

    public ConnectionPoolStatsJob(AppLogger logger, InstanceInfo instance, DataSource dataSource) {
        this.logger = logger;
        this.instance = instance;
        this.dataSource = dataSource;
    }

    @Scheduled(fixedRateString = "${app.scheduling.pool-stats.rate:PT1M}", initialDelayString = "PT20S")
    public void logPoolStats() {
        if (!(dataSource instanceof HikariDataSource hikari) || hikari.getHikariPoolMXBean() == null) {
            return;
        }
        HikariPoolMXBean pool = hikari.getHikariPoolMXBean();
        logger.info("[{}] Пул з'єднань БД: активних {}, вільних {}, всього {}",
                instance.id(), pool.getActiveConnections(), pool.getIdleConnections(), pool.getTotalConnections());
    }
}
