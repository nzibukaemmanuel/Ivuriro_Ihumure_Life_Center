package com.clinic.cms.clinical.application;

import java.util.UUID;

/** Clinical activity, published for the audit module. Ids and counts only: never complaints, readings or notes. */
public sealed interface ClinicalEvent {

    record VisitOpened(UUID actorId, UUID visitId, UUID patientId, UUID providerId) implements ClinicalEvent { }

    record VisitViewed(UUID actorId, UUID visitId) implements ClinicalEvent { }

    record VisitsListed(UUID actorId, int resultCount) implements ClinicalEvent { }

    record ConsultationStarted(UUID actorId, UUID consultationId, UUID visitId) implements ClinicalEvent { }

    record ConsultationSaved(UUID actorId, UUID consultationId, UUID visitId) implements ClinicalEvent { }

    /** feeUgx is the doctor's own fee for the visit: null means use the price list, 0 means no charge. */
    record ConsultationCompleted(UUID actorId, UUID consultationId, UUID visitId, int diagnosisCount, Long feeUgx)
            implements ClinicalEvent { }

    record ConsultationViewed(UUID actorId, UUID visitId) implements ClinicalEvent { }

    record AddendumAdded(UUID actorId, UUID addendumId, UUID consultationId, UUID visitId) implements ClinicalEvent { }

    record TimelineViewed(UUID actorId, UUID patientId, int visitCount) implements ClinicalEvent { }

    record AssessmentRecorded(UUID actorId, UUID assessmentId, UUID visitId, String priority) implements ClinicalEvent { }
}
