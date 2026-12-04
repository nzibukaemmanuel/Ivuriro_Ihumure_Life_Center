package com.clinic.cms.appointment.application;

import java.util.List;

public record AvailabilityView(ProviderView provider, List<DayAvailability> days) {
}
