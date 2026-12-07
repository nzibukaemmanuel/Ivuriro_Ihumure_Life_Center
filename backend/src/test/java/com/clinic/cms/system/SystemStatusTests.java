package com.clinic.cms.system;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.system.application.SystemAlertJob;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** The System status page's data: who may see it, what raises each alert, and that the administrators are told once. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SystemStatusTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired JdbcClient jdbc;
    @Autowired SystemAlertJob job;

    private String admin;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "ops@clinic.test", "ADMINISTRATOR");
        admin = bearer(mvc, "ops@clinic.test", PASSWORD);
        jdbc.sql("delete from backup_runs").update();
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("delete from backup_runs").update();
        jdbc.sql("delete from notifications").update();
        tokens.deleteAll();
        users.deleteAll();
    }

    private ResultActions getStatus(String auth) throws Exception {
        var req = get("/api/v1/system/status");
        if (auth != null) req.header(HttpHeaders.AUTHORIZATION, auth);
        return mvc.perform(req);
    }

    private void backup(String hoursAgo, boolean offsite) {
        jdbc.sql("insert into backup_runs (ran_at, size_bytes, offsite) values (now() - (:h || ' hours')::interval, 2048, :o)")
                .param("h", hoursAgo).param("o", offsite).update();
    }

    @Test
    void onlyAdministratorsMaySeeItAndItReportsTheBasics() throws Exception {
        getStatus(null).andExpect(status().isUnauthorized());
        activeUser(userService, "nosy@clinic.test", "NURSE");
        getStatus(bearer(mvc, "nosy@clinic.test", PASSWORD)).andExpect(status().isForbidden());

        backup("3", true);
        getStatus(admin).andExpect(status().isOk()).andExpect(jsonPath("$.schemaVersion").value(org.hamcrest.Matchers.not("unknown")))
                .andExpect(jsonPath("$.lastBackup.offsite").value(true)).andExpect(jsonPath("$.lastBackup.ageHours").value(3))
                .andExpect(jsonPath("$.lastBackup.sizeBytes").value(2048))
                .andExpect(jsonPath("$.activeStaff").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.alerts[?(@.code=='BACKUP_STALE')]").isEmpty())
                .andExpect(jsonPath("$.alerts[?(@.code=='BACKUP_NOT_OFFSITE')]").isEmpty());
    }

    @Test
    void aMissedOrLocalOnlyBackupRaisesAnAlert() throws Exception {
        backup("40", false);
        getStatus(admin).andExpect(jsonPath("$.alerts[?(@.code=='BACKUP_STALE')].level").value("CRITICAL"))
                .andExpect(jsonPath("$.alerts[?(@.code=='BACKUP_NOT_OFFSITE')].level").value("WARN"));
    }

    @Test
    void manyFailedSignInsAndAReusedSessionRaiseAlerts() throws Exception {
        for (int i = 0; i < 22; i++) {
            jdbc.sql("insert into audit_log (action, entity_type) values ('LOGIN_FAILED', 'USER')").update();
        }
        jdbc.sql("insert into audit_log (action, entity_type) values ('REFRESH_REUSE_DETECTED', 'USER')").update();
        getStatus(admin).andExpect(jsonPath("$.alerts[?(@.code=='SIGN_IN_FAILURES')].level").value("WARN"))
                .andExpect(jsonPath("$.alerts[?(@.code=='SESSION_REUSE')].level").value("CRITICAL"))
                .andExpect(jsonPath("$.last24Hours.failedSignInsLastHour").value(org.hamcrest.Matchers.greaterThanOrEqualTo(22)));
    }

    @Test
    void administratorsAreToldOncePerAlertAndNotAgainWithinADay() {
        jdbc.sql("insert into audit_log (action, entity_type) values ('REFRESH_REUSE_DETECTED', 'USER')").update();
        int first = job.notifyAdministrators();
        assertThat(first).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.sql("select count(*) from notifications where kind = 'SYSTEM_ALERT' and link = '/system'")
                .query(Long.class).single()).isEqualTo((long) first);
        assertThat(job.notifyAdministrators()).isZero();
    }
}
