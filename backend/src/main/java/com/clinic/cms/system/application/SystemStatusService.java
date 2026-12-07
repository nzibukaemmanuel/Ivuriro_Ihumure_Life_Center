package com.clinic.cms.system.application;

import com.clinic.cms.system.application.SystemStatusView.Alert;
import com.clinic.cms.system.application.SystemStatusView.Backup;
import com.clinic.cms.system.application.SystemStatusView.Signals;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Works out whether anything needs the administrator's attention. The rules are plain thresholds, written here
 * where they can be read and tested; the numbers come from the audit log and the backup heartbeat.
 */
@Service
@RequiredArgsConstructor
public class SystemStatusService {

    /** A nightly backup older than this has been missed. */
    static final Duration BACKUP_STALE_AFTER = Duration.ofHours(30);
    /** The system has to be this old before "no backup yet" is worth saying. */
    static final Duration BACKUP_GRACE = Duration.ofHours(36);
    static final long FAILED_SIGN_INS_PER_HOUR = 20;

    private final JdbcClient jdbc;
    private final Clock clock;
    private final ObjectProvider<Flyway> flyway;

    @Transactional(readOnly = true)
    public SystemStatusView status() {
        Instant now = clock.instant();
        OffsetDateTime hourAgo = OffsetDateTime.ofInstant(now.minus(Duration.ofHours(1)), ZoneOffset.UTC);
        OffsetDateTime dayAgo = OffsetDateTime.ofInstant(now.minus(Duration.ofHours(24)), ZoneOffset.UTC);

        Signals signals = jdbc.sql("""
                select count(*) filter (where action = 'LOGIN_FAILED') as failed,
                       count(*) filter (where action = 'LOGIN_FAILED' and occurred_at >= :hour) as failed_hour,
                       count(*) filter (where action = 'ACCOUNT_LOCKED') as locked,
                       count(*) filter (where action = 'REFRESH_REUSE_DETECTED') as reuse,
                       count(*) filter (where action = 'DATA_EXPORTED') as exports
                  from audit_log where occurred_at >= :day
                """).param("hour", hourAgo).param("day", dayAgo)
                .query((rs, i) -> new Signals(rs.getLong("failed"), rs.getLong("failed_hour"), rs.getLong("locked"),
                        rs.getLong("reuse"), rs.getLong("exports"))).single();

        Backup backup = jdbc.sql("select ran_at, size_bytes, offsite from backup_runs order by ran_at desc limit 1")
                .query((rs, i) -> {
                    Instant at = rs.getObject("ran_at", OffsetDateTime.class).toInstant();
                    return new Backup(at, Duration.between(at, now).toHours(), rs.getLong("size_bytes"), rs.getBoolean("offsite"));
                }).optional().orElse(null);

        long staff = jdbc.sql("select count(*) from users where status = 'ACTIVE'").query(Long.class).single();
        Instant firstUser = jdbc.sql("select min(created_at) from users").query(OffsetDateTime.class).optional()
                .map(OffsetDateTime::toInstant).orElse(now);

        return new SystemStatusView(now, schemaVersion(), backup, signals, staff,
                alerts(now, backup, signals, firstUser));
    }

    static List<Alert> alerts(Instant now, Backup backup, Signals signals, Instant systemStartedAt) {
        List<Alert> out = new ArrayList<>();
        if (signals.sessionReuse() > 0) {
            out.add(new Alert("CRITICAL", "SESSION_REUSE", "A sign-in token was used twice in the last 24 hours, which can mean a stolen session. "
                    + "The affected person was signed out everywhere. Check the audit log."));
        }
        if (backup == null) {
            if (Duration.between(systemStartedAt, now).compareTo(BACKUP_GRACE) > 0) {
                out.add(new Alert("CRITICAL", "BACKUP_MISSING", "No backup has ever been recorded. Check the backup service on Railway."));
            }
        } else {
            if (Duration.ofHours(backup.ageHours()).compareTo(BACKUP_STALE_AFTER) > 0) {
                out.add(new Alert("CRITICAL", "BACKUP_STALE", "The last backup was " + backup.ageHours()
                        + " hours ago. A nightly backup has been missed. Check the backup service on Railway."));
            }
            if (!backup.offsite()) {
                out.add(new Alert("WARN", "BACKUP_NOT_OFFSITE", "The last backup was not copied off-site. Check the backup bucket settings."));
            }
        }
        if (signals.failedSignInsLastHour() >= FAILED_SIGN_INS_PER_HOUR) {
            out.add(new Alert("WARN", "SIGN_IN_FAILURES", signals.failedSignInsLastHour() + " failed sign-ins in the last hour. "
                    + "Someone may be guessing passwords."));
        }
        if (signals.accountsLocked() > 0) {
            out.add(new Alert("WARN", "ACCOUNT_LOCKED", signals.accountsLocked() + (signals.accountsLocked() == 1 ? " account was" : " accounts were")
                    + " locked after too many wrong passwords in the last 24 hours."));
        }
        return out;
    }

    private String schemaVersion() {
        try {
            Flyway f = flyway.getIfAvailable();
            var current = f == null ? null : f.info().current();
            return current == null ? "unknown" : current.getVersion().getVersion();
        } catch (RuntimeException e) {
            return "unknown";
        }
    }
}
