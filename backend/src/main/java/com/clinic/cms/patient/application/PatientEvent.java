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

    record AllergyAdded(UUID actorId, UUID patientId, UUID allergyId) implements PatientEvent { }

    /** @param status the allergy status after the change (an enum value, not free text) */
    record AllergyUpdated(UUID actorId, UUID patientId, UUID allergyId, String status) implements PatientEvent { }

    record AlertAdded(UUID actorId, UUID patientId, UUID alertId) implements PatientEvent { }

    record AlertUpdated(UUID actorId, UUID patientId, UUID alertId, boolean active) implements PatientEvent { }

    /** @param type the consent type; granted false means declined or withdrawn */
    record ConsentRecorded(UUID actorId, UUID patientId, String type, boolean granted) implements PatientEvent { }

    record Archived(UUID actorId, UUID patientId) implements PatientEvent { }

    record Restored(UUID actorId, UUID patientId) implements PatientEvent { }

    /** @param changedFields names of the fields that changed, for example ["phone", "district"] */
    record Updated(UUID actorId, UUID patientId, List<String> changedFields) implements PatientEvent { }
}
