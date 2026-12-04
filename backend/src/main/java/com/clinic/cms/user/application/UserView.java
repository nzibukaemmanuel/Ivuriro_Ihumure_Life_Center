package com.clinic.cms.user.application;

import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.domain.User;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Administrator-facing view of an account. Never includes password material. */
public record UserView(UUID id, String email, String fullName, String status, boolean mustChangePassword,
                       boolean locked, Set<String> roles, Instant lastLoginAt, Instant createdAt, long version,
                       String staffNumber, String phone, String nationalId, String jobTitle, String department,
                       String professionalLicenseNumber) {
    static UserView from(User u, Instant now) {
        return new UserView(u.getId(), u.getEmail(), u.getFullName(), u.getStatus().name(),
                u.isMustChangePassword(), u.isLocked(now),
                u.getRoles().stream().map(Role::getCode).collect(Collectors.toCollection(java.util.TreeSet::new)),
                u.getLastLoginAt(), u.getCreatedAt(), u.getVersion(),
                u.getStaffNumber(), u.getPhone(), u.getNationalId(), u.getJobTitle(), u.getDepartment(),
                u.getProfessionalLicenseNumber());
    }
}
