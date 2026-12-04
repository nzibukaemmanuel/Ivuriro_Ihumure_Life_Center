package com.clinic.cms.report.application;

import java.time.LocalDate;
import java.util.UUID;

/** Management reporting activity, published for the audit module. Dates only: the figures themselves are not copied. */
public sealed interface ReportEvent {

    record SummaryViewed(UUID actorId, LocalDate from, LocalDate to) implements ReportEvent { }
}
