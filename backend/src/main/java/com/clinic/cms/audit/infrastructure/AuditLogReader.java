package com.clinic.cms.audit.infrastructure;

import com.clinic.cms.audit.application.AuditFilter;
import com.clinic.cms.audit.application.AuditLogView;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Read-only access to the audit table. Plain SQL with named parameters: filter values are never
 * concatenated into the statement, and the sort direction comes from a two-value whitelist.
 */
@Repository
@RequiredArgsConstructor
public class AuditLogReader {

    private final JdbcClient jdbc;

    public Page<AuditLogView> find(AuditFilter f, Pageable pageable, boolean newestFirst) {
        StringBuilder where = new StringBuilder(" where 1 = 1");
        Map<String, Object> params = new HashMap<>();
        if (f.actorId() != null) {
            where.append(" and actor_id = :actorId");
            params.put("actorId", f.actorId());
        }
        if (f.action() != null && !f.action().isBlank()) {
            where.append(" and action = :action");
            params.put("action", f.action().trim());
        }
        if (f.entityType() != null && !f.entityType().isBlank()) {
            where.append(" and entity_type = :entityType");
            params.put("entityType", f.entityType().trim());
        }
        if (f.entityId() != null) {
            where.append(" and entity_id = :entityId");
            params.put("entityId", f.entityId());
        }
        if (f.from() != null) {
            where.append(" and occurred_at >= :from");
            params.put("from", OffsetDateTime.ofInstant(f.from(), ZoneOffset.UTC));
        }
        if (f.to() != null) {
            where.append(" and occurred_at < :to");
            params.put("to", OffsetDateTime.ofInstant(f.to(), ZoneOffset.UTC));
        }

        Long total = jdbc.sql("select count(*) from audit_log" + where)
                .params(params).query(Long.class).single();

        String dir = newestFirst ? "desc" : "asc";
        List<AuditLogView> rows = jdbc.sql("""
                select id, occurred_at, actor_id, action, entity_type, entity_id, ip_address,
                       cast(details as text) as details
                from audit_log""" + where + " order by occurred_at " + dir + ", id " + dir
                + " limit :limit offset :offset")
                .params(params)
                .param("limit", pageable.getPageSize())
                .param("offset", pageable.getOffset())
                .query((rs, i) -> new AuditLogView(
                        rs.getObject("id", UUID.class),
                        rs.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("actor_id", UUID.class),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getObject("entity_id", UUID.class),
                        rs.getString("ip_address"),
                        rs.getString("details")))
                .list();
        return new PageImpl<>(rows, pageable, total);
    }
}
