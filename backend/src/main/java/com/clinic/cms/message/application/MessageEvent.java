package com.clinic.cms.message.application;

import java.util.UUID;

/** Published for the audit module. Ids only: the subject and text of a message are never copied. */
public sealed interface MessageEvent {

    record Sent(UUID messageId, UUID senderId, UUID recipientId) implements MessageEvent { }
}
