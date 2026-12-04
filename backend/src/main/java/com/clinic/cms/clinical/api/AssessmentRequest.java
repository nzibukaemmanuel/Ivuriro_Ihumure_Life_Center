package com.clinic.cms.clinical.api;

import com.clinic.cms.clinical.domain.NursingAssessment.Readings;
import com.clinic.cms.clinical.domain.TriagePriority;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Every measurement is optional (a nurse may not be able to take them all) but at least one is needed. Ranges only
 * catch impossible numbers such as a slipped decimal point; they say nothing about whether the patient is well.
 */
public record AssessmentRequest(
        @DecimalMin(value = "30.0", message = "Temperature must be between 30 and 45 °C")
        @DecimalMax(value = "45.0", message = "Temperature must be between 30 and 45 °C")
        @Digits(integer = 2, fraction = 1, message = "Temperature can have one decimal place") BigDecimal temperatureC,
        @Min(value = 20, message = "Pulse must be between 20 and 250") @Max(value = 250, message = "Pulse must be between 20 and 250") Integer pulseBpm,
        @Min(value = 50, message = "Top blood pressure must be between 50 and 300") @Max(value = 300, message = "Top blood pressure must be between 50 and 300") Integer systolicMmhg,
        @Min(value = 20, message = "Bottom blood pressure must be between 20 and 200") @Max(value = 200, message = "Bottom blood pressure must be between 20 and 200") Integer diastolicMmhg,
        @Min(value = 4, message = "Breathing rate must be between 4 and 80") @Max(value = 80, message = "Breathing rate must be between 4 and 80") Integer respiratoryRate,
        @Min(value = 50, message = "Oxygen must be between 50 and 100 %") @Max(value = 100, message = "Oxygen must be between 50 and 100 %") Integer oxygenPercent,
        @DecimalMin(value = "0.3", message = "Weight must be between 0.3 and 400 kg")
        @DecimalMax(value = "400.0", message = "Weight must be between 0.3 and 400 kg")
        @Digits(integer = 3, fraction = 1, message = "Weight can have one decimal place") BigDecimal weightKg,
        @DecimalMin(value = "20.0", message = "Height must be between 20 and 250 cm")
        @DecimalMax(value = "250.0", message = "Height must be between 20 and 250 cm")
        @Digits(integer = 3, fraction = 1, message = "Height can have one decimal place") BigDecimal heightCm,
        @Min(value = 0, message = "Pain score is 0 to 10") @Max(value = 10, message = "Pain score is 0 to 10") Integer painScore,
        @NotBlank(message = "Say why the patient has come") @Size(max = 300) String chiefComplaint,
        @NotNull(message = "Choose a triage priority") TriagePriority priority,
        @Size(max = 500) String note) {

    Readings readings() {
        return new Readings(temperatureC, pulseBpm, systolicMmhg, diastolicMmhg, respiratoryRate, oxygenPercent, weightKg,
                heightCm, painScore);
    }
}
