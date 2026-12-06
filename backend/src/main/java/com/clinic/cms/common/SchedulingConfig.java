package com.clinic.cms.common;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on the nightly housekeeping jobs (each module owns its own job and its own tables). */
@Configuration
@EnableScheduling
class SchedulingConfig { }
