package com.clinic.cms.user.application;

import java.util.UUID;

/** Minimal public view of a staff account for other modules (for example the provider list). No credentials. */
public record StaffMember(UUID id, String fullName, boolean active) {
}
