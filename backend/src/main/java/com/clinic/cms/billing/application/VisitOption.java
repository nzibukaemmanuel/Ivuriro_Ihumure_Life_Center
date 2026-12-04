package com.clinic.cms.billing.application;

import java.time.Instant;
import java.util.UUID;

/** A visit a charge can be attached to. {@code invoiceNumber} is set once the visit has been invoiced. */
public record VisitOption(UUID id, Instant arrivedAt, boolean completed, String invoiceNumber) { }
