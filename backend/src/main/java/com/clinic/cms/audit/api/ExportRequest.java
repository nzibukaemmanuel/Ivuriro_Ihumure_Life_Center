package com.clinic.cms.audit.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** What was exported, never the contents: the screen it came from, the format, and how many rows. */
public record ExportRequest(@NotNull @Pattern(regexp = "[a-z0-9-]{1,60}") String screen,
                            @NotNull @Pattern(regexp = "csv|xlsx|pdf") String format,
                            @NotNull @Min(0) @Max(1_000_000) Integer rows) { }
