package com.clinic.cms.patient.application;

import java.util.List;
import java.util.UUID;

/** Changes to patient records, published as Spring events for the audit module. Ids and field names only, never values. */
public sealed interface PatientEvent {

    record Registered(UUID actorId, UUID patientId) implements PatientEvent { }

    /** @param changedFields names of the fields that changed, for example ["phone", "district"] */
    record Updated(UUID actorId, UUID patientId, List<String> changedFields) implements PatientEvent { }
}
