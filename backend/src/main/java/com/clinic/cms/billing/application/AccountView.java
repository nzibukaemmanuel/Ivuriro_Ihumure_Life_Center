package com.clinic.cms.billing.application;

import java.util.List;
import java.util.UUID;

/** A patient's account: what has been charged, what has been paid, what is still owed, and the history. */
public record AccountView(PatientRef patient, long chargedUgx, long paidUgx, long balanceUgx,
                          List<EntryView> entries, boolean truncated) {

    public record PatientRef(UUID id, String patientNumber, String fullName, boolean archived) { }
}
