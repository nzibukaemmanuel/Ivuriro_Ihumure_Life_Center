package com.clinic.cms.system.application;

import com.clinic.cms.notification.application.NotificationService;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every 15 minutes, checks the status and puts each alert in the administrators' bell. The same alert is not
 * repeated within 24 hours, so a problem that lasts a day is one notification, not ninety-six.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SystemAlertJob {

    private final SystemStatusService status;
    private final NotificationService notifications;
    private final StaffDirectory staff;

    @Scheduled(cron = "0 */15 * * * *", zone = "Africa/Kampala")
    public void run() {
        try {
            notifyAdministrators();
        } catch (RuntimeException e) {
            log.warn("System alert check failed", e);
        }
    }

    /** Returns how many notifications were created. */
    public int notifyAdministrators() {
        int created = 0;
        for (SystemStatusView.Alert alert : status.status().alerts()) {
            String title = ("CRITICAL".equals(alert.level()) ? "Urgent: " : "Attention: ") + alert.message();
            title = title.length() > 200 ? title.substring(0, 197) + "..." : title;
            for (StaffMember admin : staff.activeWithRole("ADMINISTRATOR")) {
                if (notifications.addUnlessRecent(admin.id(), "SYSTEM_ALERT", title, "/system", Duration.ofHours(24))) {
                    created++;
                }
            }
        }
        return created;
    }
}
