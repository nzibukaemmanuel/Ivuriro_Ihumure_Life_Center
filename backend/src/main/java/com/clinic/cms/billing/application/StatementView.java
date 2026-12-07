package com.clinic.cms.billing.application;

import java.time.Instant;
import java.util.List;

/** A patient's statement: every line of the account in date order with the balance after each, ready to print. */
public record StatementView(ClinicInfo clinic, AccountView.PatientRef patient, Instant generatedAt, long chargedUgx,
                            long paidUgx, long balanceUgx, List<Line> lines, boolean truncated) {

    /** {@code chargeUgx} raises what is owed, {@code creditUgx} lowers it; {@code balanceUgx} is what was owed after this line. */
    public record Line(Instant at, String kind, String description, String number, long chargeUgx, long creditUgx, long balanceUgx) { }
}
