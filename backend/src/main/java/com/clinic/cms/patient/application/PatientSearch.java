package com.clinic.cms.patient.application;

import com.clinic.cms.patient.domain.PatientStatus;
import java.time.LocalDate;

/**
 * @param text           words to look for in names, patient number, National ID or phone (every word must match something)
 * @param status         null means ACTIVE: archived patients stay out of everyday lists unless asked for
 * @param registeredFrom first day (clinic time) a patient was registered, inclusive; null means no lower limit
 * @param registeredTo   last day (clinic time) a patient was registered, inclusive; null means no upper limit
 */
public record PatientSearch(String text, PatientStatus status, LocalDate registeredFrom, LocalDate registeredTo) {

    public PatientSearch(String text, PatientStatus status) {
        this(text, status, null, null);
    }
}
