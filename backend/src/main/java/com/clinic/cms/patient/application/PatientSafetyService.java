package com.clinic.cms.patient.application;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.domain.AlertCategory;
import com.clinic.cms.patient.domain.AllergySeverity;
import com.clinic.cms.patient.domain.AllergyStatus;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientAlert;
import com.clinic.cms.patient.domain.PatientAllergy;
import com.clinic.cms.patient.infrastructure.PatientAlertRepository;
import com.clinic.cms.patient.infrastructure.PatientAllergyRepository;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Allergies and alerts: the safety information everyone who treats the patient must see. Nothing is ever
 * deleted. A wrong allergy is marked ENTERED_IN_ERROR (final), one that no longer applies is RESOLVED
 * (and can be reactivated). The substance cannot be edited: record the right one instead, so history stays honest.
 */
@Service
@RequiredArgsConstructor
public class PatientSafetyService {

    private final PatientRepository patients;
    private final PatientAllergyRepository allergies;
    private final PatientAlertRepository alerts;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    // ---- allergies ----

    /** Active allergies first, then the most severe, then newest. */
    @Transactional(readOnly = true)
    public List<AllergyView> listAllergies(UUID patientId) {
        requirePatient(patientId);
        return allergies.findByPatientIdOrderByCreatedAtDesc(patientId).stream()
                .sorted(Comparator.comparing((PatientAllergy a) -> a.getStatus() != AllergyStatus.ACTIVE)
                        .thenComparing(a -> -a.getSeverity().ordinal()))
                .map(AllergyView::from).toList();
    }

    @Transactional
    public AllergyView addAllergy(UUID actorId, UUID patientId, String substance, String reaction,
                                  AllergySeverity severity, LocalDate notedOn) {
        requireActivePatient(patientId);
        if (substance == null || substance.isBlank()) {
            throw new FieldValidationException(List.of(new FieldViolation("substance", "Substance is required")));
        }
        if (notedOn != null && notedOn.isAfter(LocalDate.now(clock))) {
            throw new FieldValidationException(List.of(new FieldViolation("notedOn", "Date cannot be in the future")));
        }
        if (allergies.existsByPatientIdAndStatusAndSubstanceIgnoreCase(patientId, AllergyStatus.ACTIVE, substance.trim())) {
            throw new BusinessRuleException("DUPLICATE_ALLERGY", "This allergy is already recorded for the patient");
        }
        PatientAllergy saved = allergies.saveAndFlush(
                new PatientAllergy(patientId, substance, reaction, severity, notedOn, actorId));
        events.publishEvent(new PatientEvent.AllergyAdded(actorId, patientId, saved.getId()));
        return AllergyView.from(saved);
    }

    @Transactional
    public AllergyView updateAllergy(UUID actorId, UUID patientId, UUID allergyId, long expectedVersion,
                                     String reaction, AllergySeverity severity, AllergyStatus status) {
        requireActivePatient(patientId);
        PatientAllergy allergy = allergies.findById(allergyId)
                .filter(a -> a.getPatientId().equals(patientId))
                .orElseThrow(() -> new NotFoundException("Allergy not found"));
        if (allergy.getVersion() != expectedVersion) {
            throw new ObjectOptimisticLockingFailureException(PatientAllergy.class, allergyId);
        }
        if (allergy.getStatus() == AllergyStatus.ENTERED_IN_ERROR) {
            throw new BusinessRuleException("ALLERGY_ENTERED_IN_ERROR",
                    "An allergy marked as entered in error cannot be changed. Add a new one if needed");
        }
        if (status == AllergyStatus.ACTIVE && allergy.getStatus() != AllergyStatus.ACTIVE
                && allergies.existsByPatientIdAndStatusAndSubstanceIgnoreCase(patientId, AllergyStatus.ACTIVE,
                allergy.getSubstance())) {
            throw new BusinessRuleException("DUPLICATE_ALLERGY", "This allergy is already active for the patient");
        }
        allergy.update(reaction, severity, status, actorId);
        PatientAllergy saved = allergies.saveAndFlush(allergy);
        events.publishEvent(new PatientEvent.AllergyUpdated(actorId, patientId, allergyId, status.name()));
        return AllergyView.from(saved);
    }

    // ---- alerts ----

    /** Active alerts first, then newest. */
    @Transactional(readOnly = true)
    public List<AlertView> listAlerts(UUID patientId) {
        requirePatient(patientId);
        return alerts.findByPatientIdOrderByCreatedAtDesc(patientId).stream()
                .sorted(Comparator.comparing((PatientAlert a) -> !a.isActive()))
                .map(AlertView::from).toList();
    }

    @Transactional
    public AlertView addAlert(UUID actorId, UUID patientId, AlertCategory category, String message) {
        requireActivePatient(patientId);
        requireMessage(message);
        PatientAlert saved = alerts.saveAndFlush(new PatientAlert(patientId, category, message, actorId));
        events.publishEvent(new PatientEvent.AlertAdded(actorId, patientId, saved.getId()));
        return AlertView.from(saved);
    }

    @Transactional
    public AlertView updateAlert(UUID actorId, UUID patientId, UUID alertId, long expectedVersion,
                                 String message, boolean active) {
        requireActivePatient(patientId);
        requireMessage(message);
        PatientAlert alert = alerts.findById(alertId)
                .filter(a -> a.getPatientId().equals(patientId))
                .orElseThrow(() -> new NotFoundException("Alert not found"));
        if (alert.getVersion() != expectedVersion) {
            throw new ObjectOptimisticLockingFailureException(PatientAlert.class, alertId);
        }
        alert.update(message, active, actorId);
        PatientAlert saved = alerts.saveAndFlush(alert);
        events.publishEvent(new PatientEvent.AlertUpdated(actorId, patientId, alertId, active));
        return AlertView.from(saved);
    }

    // ---- shared ----

    private Patient requirePatient(UUID patientId) {
        return patients.findById(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
    }

    private void requireActivePatient(UUID patientId) {
        if (requirePatient(patientId).isArchived()) {
            throw new BusinessRuleException("PATIENT_ARCHIVED", "Archived patients cannot be edited. Restore first");
        }
    }

    private static void requireMessage(String message) {
        if (message == null || message.isBlank()) {
            throw new FieldValidationException(List.of(new FieldViolation("message", "Message is required")));
        }
    }
}
