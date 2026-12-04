package com.clinic.cms.common.api;

import java.time.Instant;

/** Error envelope for conflicts that carry structured data the client needs (for example possible duplicates). */
public record ApiErrorWithDetails(Instant timestamp, int status, String code, String message, String path,
                                  Object details) {
}
