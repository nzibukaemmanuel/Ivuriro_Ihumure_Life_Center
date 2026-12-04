package com.clinic.cms.clinical.api;

import com.clinic.cms.clinical.application.ConsultationService.DiagnosisInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Saving a draft. {@code version} is the one the doctor last saw: a stale one is refused rather than overwriting. */
public record SaveConsultationRequest(
        @NotNull(message = "Send the version you are editing") Long version,
        @Size(max = 4000) String history,
        @Size(max = 4000) String examination,
        @Size(max = 4000) String plan,
        @Valid List<DiagnosisBody> diagnoses) {

    public record DiagnosisBody(@Size(max = 10) String icd10Code,
                                @NotBlank(message = "Every diagnosis needs a name") @Size(max = 200) String description,
                                Boolean primary) { }

    List<DiagnosisInput> diagnosisInputs() {
        return diagnoses == null ? List.of()
                : diagnoses.stream().map(d -> new DiagnosisInput(d.icd10Code(), d.description(), Boolean.TRUE.equals(d.primary()))).toList();
    }
}
