package com.clinic.cms.appointment.api;

import jakarta.validation.constraints.NotNull;

record CheckInRequest(@NotNull Long version) {
}
