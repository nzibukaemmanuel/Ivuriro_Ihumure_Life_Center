package com.clinic.cms.user.api;

import com.clinic.cms.user.domain.StaffDetails;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record CreateUserRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Size(max = 256) String temporaryPassword,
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
