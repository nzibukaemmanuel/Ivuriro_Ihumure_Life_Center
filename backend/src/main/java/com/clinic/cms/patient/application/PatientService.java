package com.clinic.cms.patient.application;

import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.ConflictWithDetailsException;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.infrastructure.PatientDuplicateReader;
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
    private final PatientDuplicateReader duplicates;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * @param confirmedNotDuplicate true when the person registering has seen the possible matches and says
     *                              this is a different patient; otherwise possible matches stop the registration
     */
    @Transactional
    public PatientView register(UUID actorId, PatientDetails requested, boolean confirmedNotDuplicate) {
        PatientDetails details = PatientRules.check(requested, today());
        if (details.nationalId() != null && patients.existsByNationalId(details.nationalId())) {
            throw new BusinessRuleException("DUPLICATE_NATIONAL_ID",
                    "A patient with this National ID is already registered");
        }
        List<DuplicateCandidate> matches = findPossibleDuplicates(details);
        if (!matches.isEmpty() && !confirmedNotDuplicate) {
            throw new ConflictWithDetailsException("POSSIBLE_DUPLICATE",
                    "This patient may already be registered. Check the matches, then confirm if it is someone else", matches);
        }
        Patient saved = patients.saveAndFlush(new Patient(details, actorId));
        events.publishEvent(new PatientEvent.Registered(actorId, saved.getId()));
        if (!matches.isEmpty()) {
            events.publishEvent(new PatientEvent.DuplicateWarningOverridden(actorId, saved.getId(), matches.size()));
        }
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

    private List<DuplicateCandidate> findPossibleDuplicates(PatientDetails d) {
        return duplicates.find(d.firstName().trim(), d.lastName().trim(), d.dateOfBirth(), d.phone()).stream()
                .map(m -> new DuplicateCandidate(m.id(), m.patientNumber(), m.firstName(), m.lastName(),
                        m.dateOfBirth(), m.district(), mask(m.phone()), m.status(), reasons(m)))
                .toList();
    }

    private static List<String> reasons(PatientDuplicateReader.Match m) {
        List<String> r = new ArrayList<>();
        if (m.phoneMatch()) {
            r.add("PHONE_AND_NAME");
        }
        if (m.birthDateMatch()) {
            r.add("BIRTHDATE_AND_NAME");
        }
        return r;
    }

    /** +256700123456 becomes +2567*****456: enough to recognise, not enough to copy. */
    static String mask(String phone) {
        if (phone == null || phone.length() < 9) {
            return null;
        }
        return phone.substring(0, 5) + "*".repeat(phone.length() - 8) + phone.substring(phone.length() - 3);
    }

    /** Hides the record from everyday lists. The record, its allergies and consent history are kept. */
    @Transactional
    public PatientView archive(UUID actorId, UUID id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new FieldValidationException(List.of(new FieldViolation("reason", "Say why the record is archived")));
        }
        Patient patient = patients.findById(id).orElseThrow(() -> new NotFoundException("Patient not found"));
        if (patient.isArchived()) {
            throw new BusinessRuleException("PATIENT_ALREADY_ARCHIVED", "The patient is already archived");
        }
        patient.archive(actorId, reason);
        Patient saved = patients.saveAndFlush(patient);
        events.publishEvent(new PatientEvent.Archived(actorId, id));
        return PatientView.from(saved, today());
    }

    @Transactional
    public PatientView restore(UUID actorId, UUID id) {
        Patient patient = patients.findById(id).orElseThrow(() -> new NotFoundException("Patient not found"));
        if (!patient.isArchived()) {
            throw new BusinessRuleException("PATIENT_NOT_ARCHIVED", "The patient is not archived");
        }
        patient.restore(actorId);
        Patient saved = patients.saveAndFlush(patient);
        events.publishEvent(new PatientEvent.Restored(actorId, id));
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
