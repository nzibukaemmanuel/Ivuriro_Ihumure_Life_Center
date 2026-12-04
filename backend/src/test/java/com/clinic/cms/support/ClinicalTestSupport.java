package com.clinic.cms.support;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Cleanup for tests that check patients in (which opens visits). */
public final class ClinicalTestSupport {

    private ClinicalTestSupport() {
    }

    /**
     * Assessments are append-only in production. Tests switch the guard off just long enough to clean up, and must
     * call this before deleting appointments, patients or users, which visits and assessments point at.
     */
    public static void clearVisits(JdbcClient jdbc) {
        jdbc.sql("alter table nursing_assessments disable trigger user").update();
        jdbc.sql("delete from nursing_assessments").update();
        jdbc.sql("alter table nursing_assessments enable trigger user").update();
        jdbc.sql("delete from visits").update();
    }
}
