package com.clinic.cms.patient.domain;

import java.time.LocalDate;

/** The editable demographic details of a patient, grouped so create and update take the same shape. */
public record PatientDetails(
        String firstName,
        String lastName,
        String otherNames,
        Sex sex,
        LocalDate dateOfBirth,
        boolean dobEstimated,
        String phone,
        String alternativePhone,
        String email,
        String nationalId,
        String district,
        String address,
        String nextOfKinName,
        String nextOfKinRelationship,
        String nextOfKinPhone,
        String bloodGroup) {
}
