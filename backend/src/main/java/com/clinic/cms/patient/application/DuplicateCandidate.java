package com.clinic.cms.patient.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * An existing patient who may be the same person as the one being registered. Shows just enough to
 * compare at the desk; the phone is masked because the person doing the registering may not otherwise see it.
 *
 * @param reasons PHONE_AND_NAME and/or BIRTHDATE_AND_NAME
 */
public record DuplicateCandidate(UUID id, String patientNumber, String firstName, String lastName,
                                 LocalDate dateOfBirth, String district, String maskedPhone, String status,
                                 List<String> reasons) {
}
