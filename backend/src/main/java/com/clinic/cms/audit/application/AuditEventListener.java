package com.clinic.cms.audit.application;

import com.clinic.cms.appointment.application.AppointmentEvent;
import com.clinic.cms.appointment.application.ScheduleEvent;
import com.clinic.cms.auth.application.AuthEvent;
import com.clinic.cms.patient.application.PatientEvent;
import com.clinic.cms.user.application.UserEvent;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Turns security and administration events into audit rows. Runs synchronously inside the
 * publisher's transaction. Token refreshes are intentionally not recorded: they happen every few
 * minutes per user and would bury the events that matter.
 */
@Component
@RequiredArgsConstructor
class AuditEventListener {

    private static final String USER = "USER";
    private static final String PATIENT = "PATIENT";
    private static final String PROVIDER = "PROVIDER";
    private static final String APPOINTMENT = "APPOINTMENT";

    private final AuditService audit;

    @EventListener
    void on(AuthEvent event) {
        switch (event) {
            case AuthEvent.LoginSucceeded e ->
                    audit.record("LOGIN_SUCCEEDED", e.userId(), USER, e.userId(), e.ip(), null);
            case AuthEvent.LoginFailed e ->
                    audit.record("LOGIN_FAILED", null, USER, e.userId(), e.ip(), Map.of("reason", e.reason()));
            case AuthEvent.AccountLocked e ->
                    audit.record("ACCOUNT_LOCKED", null, USER, e.userId(), e.ip(), null);
            case AuthEvent.RefreshReuseDetected e ->
                    audit.record("REFRESH_REUSE_DETECTED", null, USER, e.userId(), null,
                            Map.of("familyId", e.familyId().toString()));
            case AuthEvent.LoggedOut e ->
                    audit.record("LOGOUT", e.userId(), USER, e.userId(), null, null);
            case AuthEvent.PasswordChanged e ->
                    audit.record("PASSWORD_CHANGED", e.userId(), USER, e.userId(), null, null);
            case AuthEvent.SessionRefreshed ignored -> {
                // not audited, see class comment
            }
        }
    }

    @EventListener
    void on(UserEvent event) {
        switch (event) {
            case UserEvent.Created e -> user("USER_CREATED", e.actorId(), e.userId());
            case UserEvent.Updated e -> user("USER_UPDATED", e.actorId(), e.userId());
            case UserEvent.Deactivated e -> user("USER_DEACTIVATED", e.actorId(), e.userId());
            case UserEvent.Activated e -> user("USER_ACTIVATED", e.actorId(), e.userId());
            case UserEvent.PasswordReset e -> user("USER_PASSWORD_RESET", e.actorId(), e.userId());
        }
    }

    @EventListener
    void on(PatientEvent event) {
        switch (event) {
            case PatientEvent.Registered e ->
                    audit.record("PATIENT_REGISTERED", e.actorId(), PATIENT, e.patientId(), null, null);
            case PatientEvent.DuplicateWarningOverridden e ->
                    audit.record("PATIENT_DUPLICATE_WARNING_OVERRIDDEN", e.actorId(), PATIENT, e.patientId(), null,
                            Map.of("matches", Integer.toString(e.matchCount())));
            case PatientEvent.Viewed e ->
                    audit.record("PATIENT_VIEWED", e.actorId(), PATIENT, e.patientId(), null, null);
            case PatientEvent.Searched e ->
                    audit.record("PATIENT_SEARCHED", e.actorId(), PATIENT, null, null,
                            Map.of("filters", String.join(",", e.filters()),
                                    "results", Integer.toString(e.resultCount())));
            case PatientEvent.AllergyAdded e ->
                    audit.record("ALLERGY_ADDED", e.actorId(), "ALLERGY", e.allergyId(), null,
                            Map.of("patientId", e.patientId().toString()));
            case PatientEvent.AllergyUpdated e ->
                    audit.record("ALLERGY_UPDATED", e.actorId(), "ALLERGY", e.allergyId(), null,
                            Map.of("patientId", e.patientId().toString(), "status", e.status()));
            case PatientEvent.AlertAdded e ->
                    audit.record("ALERT_ADDED", e.actorId(), "ALERT", e.alertId(), null,
                            Map.of("patientId", e.patientId().toString()));
            case PatientEvent.AlertUpdated e ->
                    audit.record("ALERT_UPDATED", e.actorId(), "ALERT", e.alertId(), null,
                            Map.of("patientId", e.patientId().toString(), "active", Boolean.toString(e.active())));
            case PatientEvent.ConsentRecorded e ->
                    audit.record("CONSENT_RECORDED", e.actorId(), PATIENT, e.patientId(), null,
                            Map.of("type", e.type(), "granted", Boolean.toString(e.granted())));
            case PatientEvent.Archived e ->
                    audit.record("PATIENT_ARCHIVED", e.actorId(), PATIENT, e.patientId(), null, null);
            case PatientEvent.Restored e ->
                    audit.record("PATIENT_RESTORED", e.actorId(), PATIENT, e.patientId(), null, null);
            case PatientEvent.Updated e ->
                    audit.record("PATIENT_UPDATED", e.actorId(), PATIENT, e.patientId(), null,
                            Map.of("fields", String.join(",", e.changedFields())));
        }
    }

    @EventListener
    void on(ScheduleEvent event) {
        switch (event) {
            case ScheduleEvent.WorkingHoursReplaced e ->
                    audit.record("WORKING_HOURS_REPLACED", e.actorId(), PROVIDER, e.providerId(), null,
                            Map.of("blocks", Integer.toString(e.blockCount())));
            case ScheduleEvent.TimeOffAdded e ->
                    audit.record("TIME_OFF_ADDED", e.actorId(), PROVIDER, e.providerId(), null,
                            Map.of("timeOffId", e.timeOffId().toString(),
                                    "affectedAppointments", Integer.toString(e.affectedAppointments())));
            case ScheduleEvent.TimeOffRemoved e ->
                    audit.record("TIME_OFF_REMOVED", e.actorId(), PROVIDER, e.providerId(), null,
                            Map.of("timeOffId", e.timeOffId().toString()));
        }
    }

    @EventListener
    void on(AppointmentEvent event) {
        switch (event) {
            case AppointmentEvent.Booked e ->
                    audit.record("APPOINTMENT_BOOKED", e.actorId(), APPOINTMENT, e.appointmentId(), null,
                            Map.of("patientId", e.patientId().toString(), "providerId", e.providerId().toString(),
                                    "startsAt", e.startsAt().toString()));
            case AppointmentEvent.Viewed e ->
                    audit.record("APPOINTMENT_VIEWED", e.actorId(), APPOINTMENT, e.appointmentId(), null, null);
            case AppointmentEvent.Rescheduled e ->
                    audit.record("APPOINTMENT_RESCHEDULED", e.actorId(), APPOINTMENT, e.appointmentId(), null,
                            Map.of("providerId", e.providerId().toString(), "from", e.from().toString(),
                                    "to", e.to().toString()));
            case AppointmentEvent.CheckedIn e ->
                    audit.record("APPOINTMENT_CHECKED_IN", e.actorId(), APPOINTMENT, e.appointmentId(), null, null);
            case AppointmentEvent.WalkInAdded e ->
                    audit.record("WALK_IN_ADDED", e.actorId(), APPOINTMENT, e.appointmentId(), null,
                            Map.of("patientId", e.patientId().toString(), "providerId", e.providerId().toString()));
            case AppointmentEvent.Listed e ->
                    audit.record("APPOINTMENTS_LISTED", e.actorId(), APPOINTMENT, null, null,
                            Map.of("filters", String.join(",", e.filters()), "results", Integer.toString(e.resultCount())));
            case AppointmentEvent.Cancelled e ->
                    audit.record("APPOINTMENT_CANCELLED", e.actorId(), APPOINTMENT, e.appointmentId(), null, null);
            case AppointmentEvent.NoShow e ->
                    audit.record("APPOINTMENT_NO_SHOW", e.actorId(), APPOINTMENT, e.appointmentId(), null, null);
        }
    }

    private void user(String action, UUID actorId, UUID userId) {
        audit.record(action, actorId, USER, userId, null, null);
    }
}
