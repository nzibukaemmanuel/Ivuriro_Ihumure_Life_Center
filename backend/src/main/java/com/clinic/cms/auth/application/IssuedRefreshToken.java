package com.clinic.cms.auth.application;

import java.time.Instant;

/** The raw token value exists only here and in the cookie sent to the browser; the database keeps a hash. */
public record IssuedRefreshToken(String rawValue, Instant expiresAt) {
}
