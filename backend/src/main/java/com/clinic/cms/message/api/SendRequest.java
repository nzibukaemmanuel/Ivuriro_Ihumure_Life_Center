package com.clinic.cms.message.api;

import java.util.UUID;

/** Fields are optional here so the service can report every problem at once, in one error. */
record SendRequest(UUID recipientId, String subject, String body) { }
