package com.clinic.cms.laboratory.application;

import java.time.Instant;
import java.util.UUID;

/** A lab order as staff see it. {@code version} must be sent back with every change. */
public record LabOrderView(UUID id, UUID visitId, PersonRef patient, TestRef test, String priority, String clinicalNote,
                           String status, Instant orderedAt, String orderedBy, Instant collectedAt, String collectedBy,
                           Result result, Instant verifiedAt, String verifiedBy, String cancelReason, long version) {

    public record PersonRef(UUID id, String patientNumber, String fullName) { }

    public record TestRef(UUID id, String code, String name, String specimen, String unit, String referenceRange, boolean numeric) { }

    /** Null on the order until a result has been entered. {@code flag} is NORMAL, LOW, HIGH or ABNORMAL. */
    public record Result(String value, String flag, String comment, Instant resultedAt, String resultedBy) { }
}
