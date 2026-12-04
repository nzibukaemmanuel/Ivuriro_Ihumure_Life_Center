package com.clinic.cms.laboratory.application;

import java.util.UUID;

/** Laboratory activity, published for the audit module. Ids, codes and counts only: never result values or notes. */
public sealed interface LabEvent {

    record Ordered(UUID actorId, UUID orderId, UUID visitId, String testCode, String priority) implements LabEvent { }

    record Collected(UUID actorId, UUID orderId) implements LabEvent { }

    record Resulted(UUID actorId, UUID orderId, String flag) implements LabEvent { }

    /** {@code orderedBy} and {@code testCode} let the notification module tell the ordering doctor the result is ready. */
    record Verified(UUID actorId, UUID orderId, String flag, UUID orderedBy, UUID visitId, String testCode) implements LabEvent { }

    record Cancelled(UUID actorId, UUID orderId) implements LabEvent { }

    record VisitOrdersViewed(UUID actorId, UUID visitId, int resultCount) implements LabEvent { }

    record WorklistViewed(UUID actorId, int resultCount) implements LabEvent { }
}
