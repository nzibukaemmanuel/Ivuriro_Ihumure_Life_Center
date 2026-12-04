package com.clinic.cms.support;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Cleanup for tests that check patients in (which opens visits) or write consultations. */
public final class ClinicalTestSupport {

    private ClinicalTestSupport() {
    }

    /**
     * Assessments, completed notes and addenda are frozen or append-only in production. Tests switch the guards off just
     * long enough to clean up, and must call this before deleting appointments, patients or users, which these rows point at.
     */
    public static void clearVisits(JdbcClient jdbc) {
        for (String table : new String[] {"invoices", "billing_entries", "stock_movements", "stock_batches", "prescription_items", "prescriptions", "lab_orders", "consultation_addenda", "consultation_diagnoses", "consultations", "nursing_assessments"}) {
            jdbc.sql("alter table " + table + " disable trigger user").update();
            jdbc.sql("delete from " + table).update();
            jdbc.sql("alter table " + table + " enable trigger user").update();
        }
        jdbc.sql("delete from visits").update();
    }
}
