package com.clinic.cms.patient.application;

import com.clinic.cms.patient.domain.Patient;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

/** One row of the patient list: enough to pick the right person, not the whole record. */
public record PatientSummary(UUID id, String patientNumber, String firstName, String lastName, String sex,
                             LocalDate dateOfBirth, int ageYears, String phone, String district, String status,
                             Instant registeredAt) {

    static PatientSummary from(Patient p, LocalDate today) {
        return new PatientSummary(p.getId(), p.getPatientNumber(), p.getFirstName(), p.getLastName(),
                p.getSex().name(), p.getDateOfBirth(), Period.between(p.getDateOfBirth(), today).getYears(),
                p.getPhone(), p.getDistrict(), p.getStatus().name(), p.getCreatedAt());
    }
}
