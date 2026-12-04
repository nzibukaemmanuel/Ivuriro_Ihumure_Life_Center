package com.clinic.cms.patient.application;

import java.util.List;

/** @param current one entry per consent type, always both; @param history every decision, newest first */
public record ConsentSummary(List<ConsentStatus> current, List<ConsentView> history) {
}
