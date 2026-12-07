package com.clinic.cms.billing.application;

import java.time.Instant;

/** One past change to a price. {@code changedBy} is null when that person's account no longer exists. */
public record PriceChangeView(long oldUgx, long newUgx, Instant changedAt, String changedBy) { }
