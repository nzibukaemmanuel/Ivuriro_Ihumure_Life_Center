package com.clinic.cms.patient.application;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.domain.ConsentGivenBy;
import com.clinic.cms.patient.domain.ConsentType;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientConsent;
import com.clinic.cms.patient.infrastructure.PatientConsentRepository;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consent to process the patient's data and to store it outside Uganda. A history, never an edit: each
 * decision is a new row, the newest per type is current, and withdrawal is simply a newer "not granted"
 * row. Withdrawal stays possible on archived patients, because the right to withdraw does not expire.
 */
@Service
@RequiredArgsConstructor
public class PatientConsentService {

    static final int AGE_OF_MAJORITY = 18;

    private final PatientRepository patients;
    private final PatientConsentRepository consents;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Transactional(readOnly = true)
    public ConsentSummary get(UUID patientId) {
        requirePatient(patientId);
        List<PatientConsent> newestFirst = consents.findByPatientIdOrderByRecordedAtDesc(patientId);
        return new ConsentSummary(currentStatuses(newestFirst), newestFirst.stream().map(ConsentView::from).toList());
    }

    @Transactional
    public ConsentSummary record(UUID actorId, UUID patientId, ConsentType type, boolean granted,
                                 ConsentGivenBy givenBy, String note) {
        Patient patient = requirePatient(patientId);
        validate(patient, givenBy, note);

        List<PatientConsent> newestFirst = consents.findByPatientIdOrderByRecordedAtDesc(patientId);
        newestFirst.stream().filter(c -> c.getConsentType() == type).findFirst().ifPresent(latest -> {
            if (latest.isGranted() == granted && latest.getGivenBy() == givenBy) {
                throw new BusinessRuleException("CONSENT_UNCHANGED",
                        "This is already the recorded decision. Nothing to change");
            }
        });

        consents.saveAndFlush(new PatientConsent(patientId, type, granted, givenBy, note, actorId));
        events.publishEvent(new PatientEvent.ConsentRecorded(actorId, patientId, type.name(), granted));
        return get(patientId);
    }

    private void validate(Patient patient, ConsentGivenBy givenBy, String note) {
        List<FieldViolation> problems = new ArrayList<>();
        if (givenBy != ConsentGivenBy.PATIENT && (note == null || note.isBlank())) {
            problems.add(new FieldViolation("note",
                    "Say who gave the consent for the patient (name and relationship)"));
        }
        int age = Period.between(patient.getDateOfBirth(), LocalDate.now(clock)).getYears();
        if (givenBy == ConsentGivenBy.PATIENT && age < AGE_OF_MAJORITY) {
            problems.add(new FieldViolation("givenBy",
                    "A patient under " + AGE_OF_MAJORITY + " needs a parent, guardian or representative to give consent"));
        }
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
    }

    private static List<ConsentStatus> currentStatuses(List<PatientConsent> newestFirst) {
        List<ConsentStatus> out = new ArrayList<>();
        for (ConsentType type : ConsentType.values()) {
            List<PatientConsent> ofType = newestFirst.stream().filter(c -> c.getConsentType() == type).toList();
            if (ofType.isEmpty()) {
                out.add(new ConsentStatus(type.name(), "NOT_RECORDED", null, null));
                continue;
            }
            PatientConsent latest = ofType.get(0);
            String status = latest.isGranted() ? "GRANTED"
                    : ofType.stream().anyMatch(PatientConsent::isGranted) ? "WITHDRAWN" : "DECLINED";
            out.add(new ConsentStatus(type.name(), status, latest.getGivenBy().name(), latest.getRecordedAt()));
        }
        return out;
    }

    private Patient requirePatient(UUID patientId) {
        return patients.findById(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
    }
}
