package com.clinic.cms.appointment.application;

import java.util.List;

public record ScheduleView(ProviderView provider, List<WorkingBlockView> workingHours, List<TimeOffView> timeOff) {
}
