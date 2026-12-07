package com.clinic.cms.audit.application;

import com.clinic.cms.audit.infrastructure.AuditLogReader;
import com.clinic.cms.common.error.BadRequestException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the audit log. Reading it is itself audited, so access to the trail is traceable. */
@Service
@RequiredArgsConstructor
public class AuditQueryService {

    private final AuditLogReader reader;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public AuditFilterOptions options() {
        return reader.options();
    }

    @Transactional
    public Page<AuditLogView> search(AuditFilter filter, Pageable pageable, UUID viewerId) {
        if (filter.from() != null && filter.to() != null && !filter.from().isBefore(filter.to())) {
            throw new BadRequestException("INVALID_RANGE", "'from' must be earlier than 'to'");
        }
        boolean newestFirst = true;
        for (Sort.Order order : pageable.getSort()) {
            if (!"occurredAt".equals(order.getProperty())) {
                throw new BadRequestException("INVALID_SORT", "Sort must be: occurredAt");
            }
            newestFirst = order.isDescending();
        }
        Page<AuditLogView> page = reader.find(filter, pageable, newestFirst);

        // Record which filters were used (names only, never their values).
        Map<String, String> used = new LinkedHashMap<>();
        if (filter.actorId() != null) used.put("actorId", "set");
        if (filter.action() != null) used.put("action", "set");
        if (filter.entityType() != null) used.put("entityType", "set");
        if (filter.entityId() != null) used.put("entityId", "set");
        if (filter.from() != null) used.put("from", "set");
        if (filter.to() != null) used.put("to", "set");
        audit.record("AUDIT_LOG_VIEWED", viewerId, "AUDIT_LOG", null, null, used);
        return page;
    }
}
