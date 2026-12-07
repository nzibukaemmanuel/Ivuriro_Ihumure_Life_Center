package com.clinic.cms.notification.application;

import com.clinic.cms.common.error.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A person's own notifications. Everything is scoped to the signed-in user, so nobody can read or clear
 * someone else's. Notifications carry short generic text and a link, never patient names or clinical detail.
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    /** What the bell shows: one notification. */
    public record NotificationView(UUID id, String kind, String title, String link, Instant createdAt, boolean read) { }

    /** The newest notifications and how many are unread. */
    public record Inbox(List<NotificationView> items, long unread) { }

    private final JdbcClient jdbc;

    @Transactional(readOnly = true)
    public Inbox inbox(UUID userId) {
        List<NotificationView> items = jdbc.sql("""
                select id, kind, title, link, created_at, read_at from notifications
                 where user_id = :u order by created_at desc, id limit 50
                """).param("u", userId)
                .query((rs, n) -> new NotificationView(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("title"),
                        rs.getString("link"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("read_at") != null))
                .list();
        return new Inbox(items, unread(userId));
    }

    @Transactional(readOnly = true)
    public long unread(UUID userId) {
        return jdbc.sql("select count(*) from notifications where user_id = :u and read_at is null").param("u", userId)
                .query(Long.class).single();
    }

    @Transactional
    public void markRead(UUID userId, UUID id) {
        int changed = jdbc.sql("update notifications set read_at = coalesce(read_at, now()) where id = :id and user_id = :u")
                .param("id", id).param("u", userId).update();
        if (changed == 0) {
            throw new NotFoundException("Notification not found");
        }
    }

    @Transactional
    public int markAllRead(UUID userId) {
        return jdbc.sql("update notifications set read_at = now() where user_id = :u and read_at is null")
                .param("u", userId).update();
    }

    /** Adds one notification for one person. Used by the listener that turns clinic events into notifications. */
    @Transactional
    public void add(UUID userId, String kind, String title, String link) {
        jdbc.sql("insert into notifications (id, user_id, kind, title, link) values (:id, :u, :k, :t, :l)")
                .param("id", UUID.randomUUID()).param("u", userId).param("k", kind).param("t", title).param("l", link).update();
    }

    /** Adds the notification unless the same person already has one with this title from the last {@code within}. */
    @Transactional
    public boolean addUnlessRecent(UUID userId, String kind, String title, String link, java.time.Duration within) {
        boolean recent = jdbc.sql("select exists (select 1 from notifications where user_id = :u and kind = :k and title = :t"
                        + " and created_at > now() - make_interval(secs => :s))")
                .param("u", userId).param("k", kind).param("t", title).param("s", within.toSeconds()).query(Boolean.class).single();
        if (recent) {
            return false;
        }
        add(userId, kind, title, link);
        return true;
    }
}
