package com.clinic.cms.patient.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.util.PhoneNumbers;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PatientRulesTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

    private static PatientDetails with(LocalDate dob, String phone, String nin, String blood) {
        return new PatientDetails("Grace", "Akello", null, Sex.FEMALE, dob, false, phone, null, null, nin,
                null, null, null, null, null, blood);
    }

    private static List<String> problemFields(PatientDetails d) {
        return org.junit.jupiter.api.Assertions.assertThrows(FieldValidationException.class,
                () -> PatientRules.check(d, TODAY)).getViolations().stream().map(FieldViolation::field).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0700123456", "0700 123 456", "256700123456", "+256700123456", "+256-700-123-456",
            "(0700) 123456", " +256 700 123 456 "})
    void everyCommonWayOfTypingAUgandanNumberBecomesOneForm(String typed) {
        assertThat(PhoneNumbers.normalize(typed)).contains("+256700123456");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "070012345", "07001234567", "+254700123456", "+1 202 555 0100", "0700-12-34-5x"})
    void otherNumbersAreRejected(String typed) {
        assertThat(PhoneNumbers.normalize(typed)).isEmpty();
    }

    @Test
    void validDetailsComeBackCleaned() {
        PatientDetails d = PatientRules.check(with(LocalDate.of(1990, 5, 17), "0700 123 456", " cm12345678abcd ", " ab+ "), TODAY);
        assertThat(d.phone()).isEqualTo("+256700123456");
        assertThat(d.nationalId()).isEqualTo("CM12345678ABCD");
        assertThat(d.bloodGroup()).isEqualTo("AB+");
    }

    @Test
    void blankOptionalFieldsAreFine() {
        PatientDetails d = PatientRules.check(with(LocalDate.of(1990, 5, 17), "  ", "", ""), TODAY);
        assertThat(d.phone()).isNull();
        assertThat(d.nationalId()).isNull();
        assertThat(d.bloodGroup()).isNull();
    }

    @Test
    void birthDateMustBePlausible() {
        assertThat(problemFields(with(TODAY.plusDays(1), null, null, null))).containsExactly("dateOfBirth");
        assertThat(problemFields(with(LocalDate.of(1899, 12, 31), null, null, null))).containsExactly("dateOfBirth");
        assertThat(PatientRules.check(with(TODAY, null, null, null), TODAY).dateOfBirth()).isEqualTo(TODAY); // born today
    }

    @Test
    void reportsEveryProblemAtOnce() {
        PatientDetails d = new PatientDetails(" ", "", null, Sex.MALE, TODAY.plusYears(1), false, "12", "nope", null,
                "SHORT", null, null, null, null, "x", "Z+");
        assertThat(problemFields(d)).containsExactlyInAnyOrder("firstName", "lastName", "dateOfBirth", "phone",
                "alternativePhone", "nextOfKinPhone", "nationalId", "bloodGroup");
    }

    @Test
    void nationalIdMustBeFourteenLettersAndDigits() {
        assertThat(problemFields(with(LocalDate.of(1990, 1, 1), null, "CM1234567", null))).containsExactly("nationalId");
        assertThatThrownBy(() -> PatientRules.check(with(LocalDate.of(1990, 1, 1), null, "CM1234-5678ABCD", null), TODAY))
                .isInstanceOf(FieldValidationException.class);
    }
}
