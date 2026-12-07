package com.clinic.cms.system.application;

import java.time.Instant;
import java.util.List;

/** What the administrator's System status page shows. Counts and times only, never patient details. */
public record SystemStatusView(Instant checkedAt, String schemaVersion, Backup lastBackup, Signals last24Hours,
                               long activeStaff, List<Alert> alerts) {

    /** The most recent successful backup, or null in {@link SystemStatusView} when none was ever recorded. */
    public record Backup(Instant at, long ageHours, long sizeBytes, boolean offsite) { }

    public record Signals(long failedSignIns, long failedSignInsLastHour, long accountsLocked, long sessionReuse, long dataExports) { }

    /** {@code level} is CRITICAL (act now) or WARN (look today). */
    public record Alert(String level, String code, String message) { }
}
