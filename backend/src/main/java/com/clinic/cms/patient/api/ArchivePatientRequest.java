package com.clinic.cms.patient.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The reason is kept on the record for administrators, for example "Duplicate of IIL-000012". */
public record ArchivePatientRequest(@NotBlank @Size(max = 300) String reason) {
}
