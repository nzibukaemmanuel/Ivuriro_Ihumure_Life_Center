package com.clinic.cms.patient.api;

import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Body for registering a patient. Format rules (phones, National ID, dates) are checked in the service. */
public record PatientRequest(
        @NotBlank @Size(max = 80) String firstName,
        @NotBlank @Size(max = 80) String lastName,
        @Size(max = 80) String otherNames,
        @NotNull Sex sex,
        @NotNull LocalDate dateOfBirth,
        Boolean dobEstimated,
        @Size(max = 30) String phone,
        @Size(max = 30) String alternativePhone,
        @Email @Size(max = 254) String email,
        @Size(max = 30) String nationalId,
        @Size(max = 80) String district,
        @Size(max = 200) String address,
        @Size(max = 150) String nextOfKinName,
        @Size(max = 60) String nextOfKinRelationship,
        @Size(max = 30) String nextOfKinPhone,
        @Size(max = 5) String bloodGroup,
        /** Set by the client after the user has reviewed possible duplicates and says this is a different person. */
        Boolean confirmNotDuplicate) {

    PatientDetails toDetails() {
        return new PatientDetails(firstName, lastName, otherNames, sex, dateOfBirth, Boolean.TRUE.equals(dobEstimated), phone,
                alternativePhone, email, nationalId, district, address, nextOfKinName, nextOfKinRelationship,
                nextOfKinPhone, bloodGroup);
    }

    boolean confirmed() {
        return Boolean.TRUE.equals(confirmNotDuplicate);
    }
}
