package com.clinic.cms.appointment.api;

import jakarta.validation.constraints.NotNull;

record NoShowRequest(@NotNull Long version) {
}
