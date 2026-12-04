package com.clinic.cms.audit.application;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes audit entries. Joins the caller's transaction, so an action and its audit row commit or
 * roll back together; if the audit insert fails, the action fails too (fail closed).
 *
 * <p>Rule for every caller: {@code details} may hold ids, codes and counts, never patient data,
 * names, emails, passwords or tokens.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final int IP_MAX = 45;

    private final JdbcClient jdbc;

    @Transactional
    public void record(String action, UUID actorId, String entityType, UUID entityId,
                       String ipAddress, Map<String, String> details) {
        if (action == null || action.isBlank() || action.length() > 60) {
            throw new IllegalArgumentException("Audit action must be 1-60 characters");
        }
        if (entityType != null && entityType.length() > 60) {
            throw new IllegalArgumentException("Audit entity type must be at most 60 characters");
        }
        jdbc.sql("""
                insert into audit_log (actor_id, action, entity_type, entity_id, ip_address, details)
                values (cast(:actorId as uuid), :action, :entityType, cast(:entityId as uuid),
                        :ip, cast(:details as jsonb))
                """)
                .param("actorId", actorId == null ? null : actorId.toString())
                .param("action", action)
                .param("entityType", entityType)
                .param("entityId", entityId == null ? null : entityId.toString())
                .param("ip", truncate(ipAddress))
                .param("details", JsonText.object(details))
                .update();
    }

    private static String truncate(String ip) {
        return ip == null || ip.length() <= IP_MAX ? ip : ip.substring(0, IP_MAX);
    }
}
