package com.clinic.cms.user.api;

import com.clinic.cms.user.domain.StaffDetails;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** The staff details are replaced as sent: a field left out is cleared. */
public record UpdateUserRequest(
        @NotBlank @Size(max = 150) String fullName,
        @NotEmpty @Size(max = 10) Set<@NotBlank @Size(max = 40) String> roleCodes,
        @Size(max = 30) String phone,
        @Size(max = 30) String nationalId,
        @Size(max = 100) String jobTitle,
        @Size(max = 100) String department,
        @Size(max = 50) String professionalLicenseNumber) {

    StaffDetails details() {
        return new StaffDetails(phone, nationalId, jobTitle, department, professionalLicenseNumber);
    }
}
