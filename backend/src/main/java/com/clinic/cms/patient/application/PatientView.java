package com.clinic.cms.patient.application;

import com.clinic.cms.patient.domain.Patient;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

/** A patient as shown to staff. */
public record PatientView(UUID id, String patientNumber, String firstName, String lastName, String otherNames,
                          String sex, LocalDate dateOfBirth, boolean dobEstimated, int ageYears,
                          String phone, String alternativePhone, String email, String nationalId,
                          String district, String address, String nextOfKinName, String nextOfKinRelationship,
                          String nextOfKinPhone, String bloodGroup, String status, Instant archivedAt,
                          String archiveReason, Instant createdAt, long version) {

    static PatientView from(Patient p, LocalDate today) {
        return new PatientView(p.getId(), p.getPatientNumber(), p.getFirstName(), p.getLastName(),
                p.getOtherNames(), p.getSex().name(), p.getDateOfBirth(), p.isDobEstimated(),
                Period.between(p.getDateOfBirth(), today).getYears(), p.getPhone(), p.getAlternativePhone(),
                p.getEmail(), p.getNationalId(), p.getDistrict(), p.getAddress(), p.getNextOfKinName(),
                p.getNextOfKinRelationship(), p.getNextOfKinPhone(), p.getBloodGroup(), p.getStatus().name(),
                p.getArchivedAt(), p.getArchiveReason(), p.getCreatedAt(), p.getVersion());
    }
}
