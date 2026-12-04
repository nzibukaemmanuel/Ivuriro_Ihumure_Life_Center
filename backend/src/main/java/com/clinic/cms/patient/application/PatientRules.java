package com.clinic.cms.patient.application;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.util.PhoneNumbers;
import com.clinic.cms.patient.domain.PatientDetails;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Input rules for patient details. Returns a cleaned copy (phones in +256 form) or throws with every problem found. */
final class PatientRules {

    private static final LocalDate EARLIEST_BIRTH = LocalDate.of(1900, 1, 1);
    private static final Set<String> BLOOD_GROUPS = Set.of("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-");
    /** Uganda NIN is 14 characters (letters and digits). Kept loose so a valid card is never refused. */
    private static final Pattern NIN = Pattern.compile("[A-Z0-9]{14}");

    private PatientRules() {
    }

    static PatientDetails check(PatientDetails d, LocalDate today) {
        List<FieldViolation> problems = new ArrayList<>();

        if (isBlank(d.firstName())) {
            problems.add(new FieldViolation("firstName", "First name is required"));
        }
        if (isBlank(d.lastName())) {
            problems.add(new FieldViolation("lastName", "Last name is required"));
        }
        if (d.dateOfBirth() == null) {
            problems.add(new FieldViolation("dateOfBirth", "Date of birth is required"));
        } else if (d.dateOfBirth().isAfter(today)) {
            problems.add(new FieldViolation("dateOfBirth", "Date of birth cannot be in the future"));
        } else if (d.dateOfBirth().isBefore(EARLIEST_BIRTH)) {
            problems.add(new FieldViolation("dateOfBirth", "Date of birth is not plausible"));
        }

        String phone = phone("phone", d.phone(), problems);
        String alternative = phone("alternativePhone", d.alternativePhone(), problems);
        String kinPhone = phone("nextOfKinPhone", d.nextOfKinPhone(), problems);

        String nin = isBlank(d.nationalId()) ? null : d.nationalId().trim().toUpperCase(Locale.ROOT);
        if (nin != null && !NIN.matcher(nin).matches()) {
            problems.add(new FieldViolation("nationalId", "National ID must be 14 letters and digits"));
        }

        String blood = isBlank(d.bloodGroup()) ? null : d.bloodGroup().trim().toUpperCase(Locale.ROOT);
        if (blood != null && !BLOOD_GROUPS.contains(blood)) {
            problems.add(new FieldViolation("bloodGroup", "Blood group must be one of A+, A-, B+, B-, AB+, AB-, O+, O-"));
        }

        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
        return new PatientDetails(d.firstName(), d.lastName(), d.otherNames(), d.sex(), d.dateOfBirth(),
                d.dobEstimated(), phone, alternative, d.email(), nin, d.district(), d.address(),
                d.nextOfKinName(), d.nextOfKinRelationship(), kinPhone, blood);
    }

    private static String phone(String field, String raw, List<FieldViolation> problems) {
        if (isBlank(raw)) {
            return null;
        }
        var normalized = PhoneNumbers.normalize(raw);
        if (normalized.isEmpty()) {
            problems.add(new FieldViolation(field, "Enter a Ugandan phone number such as 0700 123456 or +256700123456"));
            return null;
        }
        return normalized.get();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
