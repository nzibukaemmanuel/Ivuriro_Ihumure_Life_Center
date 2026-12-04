package com.clinic.cms.user.api;

import com.clinic.cms.user.domain.StaffDetails;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** Phone, National ID, job title and department are required; the licence number is optional and cleared if left out. */
public record UpdateUserRequest(
        @NotBlank @Size(max = 150) String fullName,
        @NotEmpty @Size(max = 10) Set<@NotBlank @Size(max = 40) String> roleCodes,
        @NotBlank @Size(max = 30) String phone,
        @NotBlank @Size(max = 30) String nationalId,
        @NotBlank @Size(max = 100) String jobTitle,
        @NotBlank @Size(max = 100) String department,
        @Size(max = 50) String professionalLicenseNumber) {

    StaffDetails details() {
        return new StaffDetails(phone, nationalId, jobTitle, department, professionalLicenseNumber);
    }
}
