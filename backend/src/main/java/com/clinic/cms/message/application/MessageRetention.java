package com.clinic.cms.message.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Optional clean-up of old staff messages. Off by default (0): how long messages must be kept is the clinic's
 * decision. Set {@code cms.retention.messages-days} to remove messages older than that many days. Runs every night
 * at 02:40 clinic time.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageRetention {

    private final JdbcClient jdbc;

    @Value("${cms.retention.messages-days:0}")
    private int days;

    @Scheduled(cron = "0 40 2 * * *", zone = "Africa/Kampala")
    public void nightly() {
        int removed = purge(days);
        if (removed > 0) {
            log.info("Removed {} old messages", removed);
        }
    }

    @Transactional
    public int purge(int olderThanDays) {
        if (olderThanDays <= 0) {
            return 0;
        }
        return jdbc.sql("delete from messages where created_at < now() - make_interval(days => :d)")
                .param("d", olderThanDays).update();
    }
}
