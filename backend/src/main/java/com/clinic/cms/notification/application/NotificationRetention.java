package com.clinic.cms.notification.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the notifications table small. Notifications are only pointers to work (the real record is elsewhere), so
 * old ones carry no value: read ones go after {@code cms.retention.notifications-days}, and unread ones that were
 * never opened go after twice that. Runs every night at 02:30 clinic time. 0 turns it off.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationRetention {

    private final JdbcClient jdbc;

    @Value("${cms.retention.notifications-days:90}")
    private int days;

    @Scheduled(cron = "0 30 2 * * *", zone = "Africa/Kampala")
    public void nightly() {
        int removed = purge(days);
        if (removed > 0) {
            log.info("Removed {} old notifications", removed);
        }
    }

    /** Deletes read notifications older than {@code olderThanDays}, and unread ones older than twice that. */
    @Transactional
    public int purge(int olderThanDays) {
        if (olderThanDays <= 0) {
            return 0;
        }
        return jdbc.sql("""
                delete from notifications
                 where (read_at is not null and created_at < now() - make_interval(days => :d))
                    or created_at < now() - make_interval(days => :d2)
                """).param("d", olderThanDays).param("d2", olderThanDays * 2).update();
    }
}
