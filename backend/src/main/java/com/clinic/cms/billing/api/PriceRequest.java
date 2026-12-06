package com.clinic.cms.billing.api;

import jakarta.validation.constraints.NotNull;

/** The new price in whole Uganda shillings; its range is checked by the service so the message is plain. */
public record PriceRequest(@NotNull Long priceUgx) { }
