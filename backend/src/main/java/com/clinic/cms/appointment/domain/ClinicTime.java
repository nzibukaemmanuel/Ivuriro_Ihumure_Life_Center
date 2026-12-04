package com.clinic.cms.appointment.domain;

import java.time.ZoneId;

/** The clinic keeps Uganda time (UTC+3, no daylight saving). Working hours are local; stored instants are UTC. */
public final class ClinicTime {

    public static final ZoneId ZONE = ZoneId.of("Africa/Kampala");

    private ClinicTime() {
    }
}
