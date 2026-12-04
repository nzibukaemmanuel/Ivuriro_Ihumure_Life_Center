package com.clinic.cms.patient.application;

import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import java.lang.reflect.InvocationTargetException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registers patients and keeps their demographic details up to date. */
@Service
@RequiredArgsConstructor
public class PatientService {

    private final PatientRepository patients;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Transactional
    public PatientView register(UUID actorId, PatientDetails requested) {
        PatientDetails details = PatientRules.check(requested, today());
        if (details.nationalId() != null && patients.existsByNationalId(details.nationalId())) {
            throw new BusinessRuleException("DUPLICATE_NATIONAL_ID",
                    "A patient with this National ID is already registered");
        }
        Patient saved = patients.saveAndFlush(new Patient(details, actorId));
        events.publishEvent(new PatientEvent.Registered(actorId, saved.getId()));
        return PatientView.from(saved, today());
    }

    /**
     * @param expectedVersion the version the caller last saw; a mismatch means someone else edited the
     *                        record in between, and the caller must reload rather than overwrite their work
     */
    @Transactional
    public PatientView update(UUID actorId, UUID id, long expectedVersion, PatientDetails requested) {
        Patient patient = patients.findById(id).orElseThrow(() -> new NotFoundException("Patient not found"));
        if (patient.isArchived()) {
            throw new BusinessRuleException("PATIENT_ARCHIVED", "Archived patients cannot be edited. Restore first");
        }
        if (patient.getVersion() != expectedVersion) {
            throw new ObjectOptimisticLockingFailureException(Patient.class, id);
        }
        PatientDetails details = PatientRules.check(requested, today());
        if (details.nationalId() != null && patients.existsByNationalIdAndIdNot(details.nationalId(), id)) {
            throw new BusinessRuleException("DUPLICATE_NATIONAL_ID",
                    "A patient with this National ID is already registered");
        }
        PatientDetails before = patient.details();
        patient.update(details, actorId);
        List<String> changed = changedFields(before, patient.details());
        if (changed.isEmpty()) {
            return PatientView.from(patient, today());
        }
        Patient saved = patients.saveAndFlush(patient);
        events.publishEvent(new PatientEvent.Updated(actorId, id, changed));
        return PatientView.from(saved, today());
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Field names whose value differs. Names only: the values are personal data and stay out of the audit log. */
    private static List<String> changedFields(PatientDetails before, PatientDetails after) {
        List<String> changed = new ArrayList<>();
        for (var component : PatientDetails.class.getRecordComponents()) {
            try {
                Object a = component.getAccessor().invoke(before);
                Object b = component.getAccessor().invoke(after);
                if (!Objects.equals(a, b)) {
                    changed.add(component.getName());
                }
            } catch (IllegalAccessException | InvocationTargetException e) {
                throw new IllegalStateException("Cannot compare patient details", e);
            }
        }
        return changed;
    }
}
