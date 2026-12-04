package com.clinic.cms.clinical.application;

import com.clinic.cms.clinical.application.VisitView.PersonRef;
import com.clinic.cms.clinical.application.VisitView.StaffRef;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The doctor's note for a visit. {@code version} must be sent back with every change, so two saves cannot overwrite each other. */
public record ConsultationView(UUID id, UUID visitId, String status, PersonRef patient, StaffRef doctor, String history,
                               String examination, String plan, List<DiagnosisView> diagnoses,
                               List<AddendumView> addenda, Instant startedAt, Instant completedAt, long version) {

    public record DiagnosisView(String icd10Code, String description, boolean primary) { }

    public record AddendumView(UUID id, String body, Instant addedAt, String addedBy) { }
}
