package dev.revival.demo;

import java.sql.Timestamp;
import java.time.*;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes old requests, and the personal data in them. Off unless a number of days is set. Also runs at start, because a sleeping demo may miss the night. */
@Component
class Retention {
    private final JdbcClient jdbc;
    private final Clock clock;
    private final int days;

    Retention(JdbcClient jdbc, Clock clock, @Value("${revival.retention-days}") int days) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.days = days;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 0 3 * * *", zone = "UTC")
    void sweep() {
        if (days <= 0) return;
        int n = jdbc.sql("delete from test_drive_request where not sample and created_at < ? and (slot_at is null or slot_at < ?)")
            .params(Timestamp.from(clock.instant().minus(Duration.ofDays(days))), Timestamp.from(clock.instant())).update();
        if (n > 0) LoggerFactory.getLogger(Retention.class).info("Deleted {} requests older than {} days.", n, days);
    }
}
