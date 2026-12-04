package com.clinic.cms.laboratory.api;

import jakarta.validation.constraints.NotNull;

public record VersionRequest(@NotNull(message = "Send the version you are changing") Long version) {
}
