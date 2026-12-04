package com.clinic.cms.patient.application;

import java.time.Instant;

/**
 * Where one type of consent stands now.
 *
 * @param status GRANTED; WITHDRAWN (was granted, later taken back); DECLINED (refused and never granted);
 *               NOT_RECORDED (nobody has asked or written it down yet)
 */
public record ConsentStatus(String consentType, String status, String givenBy, Instant since) {
}
