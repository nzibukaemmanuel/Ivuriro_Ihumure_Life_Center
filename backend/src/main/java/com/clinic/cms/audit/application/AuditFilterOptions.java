package com.clinic.cms.audit.application;

import java.util.List;
import java.util.UUID;

/** What the audit screen can filter by: the actions and entity types that occur, and the staff who have acted. */
public record AuditFilterOptions(List<String> actions, List<String> entityTypes, List<Actor> actors) {

    public record Actor(UUID id, String name) { }
}
