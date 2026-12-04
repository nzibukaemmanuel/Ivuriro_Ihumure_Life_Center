package com.clinic.cms.clinical.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A visit as staff see it. {@code latest} is the current nursing assessment (null until one is recorded);
 * {@code history} holds every assessment, newest first, and is only filled when a single visit is opened.
 */
public record VisitView(UUID id, PersonRef patient, StaffRef provider, UUID appointmentId, String status, String priority,
                        String chiefComplaint, Instant arrivedAt, AssessmentView latest, List<AssessmentView> history,
                        long version) {

    public record PersonRef(UUID id, String patientNumber, String fullName) { }

    public record StaffRef(UUID id, String fullName) { }

    public record AssessmentView(UUID id, BigDecimal temperatureC, Integer pulseBpm, Integer systolicMmhg,
                                 Integer diastolicMmhg, Integer respiratoryRate, Integer oxygenPercent,
                                 BigDecimal weightKg, BigDecimal heightCm, BigDecimal bmi, Integer painScore,
                                 String chiefComplaint, String priority, String note, Instant recordedAt,
                                 String recordedBy) { }
}
