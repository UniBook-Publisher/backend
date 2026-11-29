package com.unibook.publisher.common.scheduling;

import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchedulingConfigTest {

    @Test
    void lockProvider_CreatesTableAndAllowsOnlyOneHolder() {
        JdbcTemplate jdbcTemplate = new JdbcTemplate(
                new DriverManagerDataSource("jdbc:h2:mem:shedlock_test;DB_CLOSE_DELAY=-1", "sa", ""));
        LockProvider provider = new SchedulingConfig().lockProvider(jdbcTemplate, new InstanceInfo("", "8080"));
        LockConfiguration config = new LockConfiguration(Instant.now(), "testJob", Duration.ofMinutes(1), Duration.ZERO);

        Optional<SimpleLock> first = provider.lock(config);
        Optional<SimpleLock> second = provider.lock(config);

        assertTrue(first.isPresent());
        assertFalse(second.isPresent());
        assertEquals("instance:8080",
                jdbcTemplate.queryForObject("SELECT locked_by FROM shedlock WHERE name = 'testJob'", String.class));
    }
}
