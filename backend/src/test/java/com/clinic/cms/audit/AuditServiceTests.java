package com.clinic.cms.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.audit.application.AuditService;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Not @Transactional and rows are never deleted: the audit table is append-only by design, so each
 * test isolates itself with a unique entity id instead.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AuditServiceTests {

    @Autowired AuditService audit;
    @Autowired JdbcClient jdbc;

    private int rowsFor(UUID entityId) {
        return jdbc.sql("select count(*) from audit_log where entity_id = cast(:id as uuid)")
                .param("id", entityId.toString()).query(Integer.class).single();
    }

    @Test
    void recordsAnEntryWithAllFields() {
        UUID actor = UUID.randomUUID();
        UUID entity = UUID.randomUUID();

        audit.record("TEST_ACTION", actor, "TEST", entity, "203.0.113.7", Map.of("k", "v"));

        var row = jdbc.sql("""
                select actor_id, action, entity_type, ip_address, details ->> 'k' as k, occurred_at
                from audit_log where entity_id = cast(:id as uuid)""")
                .param("id", entity.toString()).query().singleRow();
        assertThat(row.get("actor_id")).isEqualTo(actor);
        assertThat(row.get("action")).isEqualTo("TEST_ACTION");
        assertThat(row.get("entity_type")).isEqualTo("TEST");
        assertThat(row.get("ip_address")).isEqualTo("203.0.113.7");
        assertThat(row.get("k")).isEqualTo("v");
        assertThat(row.get("occurred_at")).isNotNull();
    }

    @Test
    void allowsSystemActionsWithoutActorOrEntity() {
        audit.record("SYSTEM_TEST_" + UUID.randomUUID().toString().substring(0, 8), null, null, null, null, null);
    }

    @Test
    void storesTrickyDetailsAsValidJsonWithoutLosingCharacters() {
        UUID entity = UUID.randomUUID();
        String tricky = "quote\" backslash\\ newline\n tab\t unicode é";

        audit.record("TEST_ACTION", null, "TEST", entity, null, Map.of("note", tricky));

        String stored = jdbc.sql("select details ->> 'note' from audit_log where entity_id = cast(:id as uuid)")
                .param("id", entity.toString()).query(String.class).single();
        assertThat(stored).isEqualTo(tricky);
    }

    @Test
    void truncatesOverlongIpAddresses() {
        UUID entity = UUID.randomUUID();
        audit.record("TEST_ACTION", null, "TEST", entity, "x".repeat(200), null);

        assertThat(jdbc.sql("select length(ip_address) from audit_log where entity_id = cast(:id as uuid)")
                .param("id", entity.toString()).query(Integer.class).single()).isEqualTo(45);
    }

    @Test
    void rejectsInvalidActionAndEntityType() {
        assertThatThrownBy(() -> audit.record("", null, null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> audit.record(null, null, null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> audit.record("A".repeat(61), null, null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> audit.record("OK", null, "T".repeat(61), null, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void databaseRefusesToUpdateDeleteOrTruncateEntries() {
        UUID entity = UUID.randomUUID();
        audit.record("TEST_ACTION", null, "TEST", entity, null, null);

        assertThatThrownBy(() -> jdbc.sql("update audit_log set action = 'TAMPERED' where entity_id = cast(:id as uuid)")
                .param("id", entity.toString()).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("delete from audit_log where entity_id = cast(:id as uuid)")
                .param("id", entity.toString()).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("truncate table audit_log").update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");

        assertThat(rowsFor(entity)).isEqualTo(1);
    }
}
