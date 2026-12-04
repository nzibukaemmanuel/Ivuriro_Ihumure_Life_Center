package com.clinic.cms.patient.application;

import com.clinic.cms.patient.domain.PatientStatus;

/**
 * @param text   words to look for in names, patient number, National ID or phone (every word must match something)
 * @param status null means ACTIVE: archived patients stay out of everyday lists unless asked for
 */
public record PatientSearch(String text, PatientStatus status) {
}
