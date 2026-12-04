package com.clinic.cms.patient.application;

import java.util.List;
import java.util.UUID;

/** Changes to patient records, published as Spring events for the audit module. Ids and field names only, never values. */
public sealed interface PatientEvent {

    record Registered(UUID actorId, UUID patientId) implements PatientEvent { }

    /** Staff saw possible duplicates and registered anyway; recorded so the decision is accountable. */
    record DuplicateWarningOverridden(UUID actorId, UUID patientId, int matchCount) implements PatientEvent { }

    /** A staff member opened a patient record. */
    record Viewed(UUID actorId, UUID patientId) implements PatientEvent { }

    /** A staff member listed or searched patients. Records which filters were used and how many rows came back, never the search words. */
    record Searched(UUID actorId, List<String> filters, int resultCount) implements PatientEvent { }

    /** @param changedFields names of the fields that changed, for example ["phone", "district"] */
    record Updated(UUID actorId, UUID patientId, List<String> changedFields) implements PatientEvent { }
}
