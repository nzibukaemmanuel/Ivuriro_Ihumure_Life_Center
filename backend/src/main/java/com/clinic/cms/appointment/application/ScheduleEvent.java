package com.clinic.cms.appointment.application;

import java.util.UUID;

/** Changes to provider schedules, published for the audit module. Ids and counts only; reasons are never included. */
public sealed interface ScheduleEvent {

    record WorkingHoursReplaced(UUID actorId, UUID providerId, int blockCount) implements ScheduleEvent { }

    record TimeOffAdded(UUID actorId, UUID providerId, UUID timeOffId, int affectedAppointments) implements ScheduleEvent { }

    record TimeOffRemoved(UUID actorId, UUID providerId, UUID timeOffId) implements ScheduleEvent { }
}
