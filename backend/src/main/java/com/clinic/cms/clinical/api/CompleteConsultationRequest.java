package com.clinic.cms.clinical.api;

import jakarta.validation.constraints.NotNull;

public record CompleteConsultationRequest(@NotNull(message = "Send the version you are completing") Long version) {
}
