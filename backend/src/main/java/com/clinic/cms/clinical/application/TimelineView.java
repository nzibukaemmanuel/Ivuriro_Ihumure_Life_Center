package com.clinic.cms.clinical.application;

import com.clinic.cms.clinical.application.ConsultationView.DiagnosisView;
import com.clinic.cms.clinical.application.VisitView.PersonRef;
import com.clinic.cms.clinical.application.VisitView.StaffRef;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A patient's history, newest visit first. A visit's diagnoses are shown only once the doctor has completed the note;
 * another doctor's unfinished draft is never exposed, only that one is in progress.
 */
public record TimelineView(PersonRef patient, int visitCount, Instant lastVisitAt, List<Entry> visits, boolean truncated) {

    /** {@code noteStatus} is NONE, DRAFT or COMPLETED. */
    public record Entry(UUID visitId, Instant arrivedAt, StaffRef doctor, String status, String priority, String chiefComplaint,
                        Vitals vitals, String noteStatus, List<DiagnosisView> diagnoses, int addendaCount) { }

    /** The headline readings from the visit's latest assessment. */
    public record Vitals(BigDecimal temperatureC, Integer pulseBpm, Integer systolicMmhg, Integer diastolicMmhg,
                         Integer oxygenPercent, BigDecimal weightKg) { }
}
