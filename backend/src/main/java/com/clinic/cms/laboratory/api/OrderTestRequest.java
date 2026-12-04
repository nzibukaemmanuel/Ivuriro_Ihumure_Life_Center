package com.clinic.cms.laboratory.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record OrderTestRequest(@NotNull(message = "Choose a test") UUID testId,
                               @Size(max = 10) String priority,
                               @Size(max = 300, message = "Keep the note under 300 characters") String note) {
}
