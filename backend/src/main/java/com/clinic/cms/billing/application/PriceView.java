package com.clinic.cms.billing.application;

import java.time.Instant;
import java.util.UUID;

/** One line of the price list. Prices are whole Uganda shillings; medicines are priced per unit (tablet, bottle...). */
public record PriceView(UUID id, String kind, String refCode, String label, String unitLabel, long priceUgx,
                        Instant updatedAt, String updatedBy) { }
