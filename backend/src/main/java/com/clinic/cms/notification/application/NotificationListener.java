package com.clinic.cms.notification.application;

import com.clinic.cms.laboratory.application.LabEvent;
import com.clinic.cms.pharmacy.application.PharmacyEvent;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Turns the events that mean "someone is waiting on you" into notifications: a new lab order for the lab
 * technicians, a new prescription for the pharmacists, a verified result for the doctor who ordered it.
 * Runs inside the publisher's transaction, so a notification exists exactly when the action did.
 */
@Component
@RequiredArgsConstructor
class NotificationListener {

    private final NotificationService notifications;
    private final StaffDirectory staff;

    @EventListener
    void on(LabEvent event) {
        if (event instanceof LabEvent.Ordered e) {
            tellRole("LAB_TECHNICIAN", e.actorId(), "LAB_ORDER", "New lab order: " + e.testCode()
                    + ("ROUTINE".equals(e.priority()) ? "" : " (" + e.priority().toLowerCase() + ")"), "/laboratory");
        } else if (event instanceof LabEvent.Verified e && e.orderedBy() != null && !e.orderedBy().equals(e.actorId())) {
            String abnormal = "NORMAL".equals(e.flag()) || e.flag() == null ? "" : " (abnormal)";
            notifications.add(e.orderedBy(), "LAB_RESULT", "Result ready: " + e.testCode() + abnormal, "/visits/" + e.visitId());
        }
    }

    @EventListener
    void on(PharmacyEvent event) {
        if (event instanceof PharmacyEvent.Prescribed e) {
            tellRole("PHARMACIST", e.actorId(), "PRESCRIPTION", "New prescription to dispense (" + e.itemCount() + " item"
                    + (e.itemCount() == 1 ? "" : "s") + ")", "/pharmacy");
        }
    }

    private void tellRole(String role, UUID except, String kind, String title, String link) {
        for (StaffMember m : staff.activeWithRole(role)) {
            if (!m.id().equals(except)) {
                notifications.add(m.id(), kind, title, link);
            }
        }
    }
}
