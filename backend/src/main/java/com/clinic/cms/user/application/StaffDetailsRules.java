package com.clinic.cms.user.application;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.util.PhoneNumbers;
import com.clinic.cms.user.domain.StaffDetails;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Cleans and checks staff identification: blanks become null, phone to +256 form, National ID upper-cased. */
final class StaffDetailsRules {

    /** Uganda NIN is 14 characters (letters and digits). */
    private static final Pattern NIN = Pattern.compile("[A-Z0-9]{14}");
    private static final Pattern LICENSE = Pattern.compile("[A-Z0-9][A-Z0-9/.\\- ]{1,49}");

    private StaffDetailsRules() {
    }

    static StaffDetails check(StaffDetails d) {
        if (d == null) {
            return StaffDetails.NONE;
        }
        List<FieldViolation> problems = new ArrayList<>();

        String phone = blankToNull(d.phone());
        if (phone != null) {
            var normalized = PhoneNumbers.normalize(phone);
            if (normalized.isEmpty()) {
                problems.add(new FieldViolation("phone", "Enter a Ugandan phone number such as 0700 123456 or +256700123456"));
            } else {
                phone = normalized.get();
            }
        }

        String nin = blankToNull(d.nationalId());
        if (nin != null) {
            nin = nin.toUpperCase(Locale.ROOT);
            if (!NIN.matcher(nin).matches()) {
                problems.add(new FieldViolation("nationalId", "National ID must be 14 letters and digits"));
            }
        }

        String license = blankToNull(d.professionalLicenseNumber());
        if (license != null) {
            license = license.toUpperCase(Locale.ROOT);
            if (!LICENSE.matcher(license).matches()) {
                problems.add(new FieldViolation("professionalLicenseNumber",
                        "Licence number may contain letters, digits, spaces and / . -"));
            }
        }

        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
        return new StaffDetails(phone, nin, blankToNull(d.jobTitle()), blankToNull(d.department()), license);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
