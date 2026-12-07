package com.clinic.cms.audit;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Exports leave a record, and taking a role away works on the very next request. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ExportAndRoleChangeTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired JdbcClient jdbc;

    @AfterEach
    void cleanUp() {
        tokens.deleteAll();
        users.deleteAll();
    }

    private ResultActions export(String auth, String json) throws Exception {
        var req = post("/api/v1/audit-exports").contentType(MediaType.APPLICATION_JSON).content(json);
        if (auth != null) {
            req.header(HttpHeaders.AUTHORIZATION, auth);
        }
        return mvc.perform(req);
    }

    @Test
    void anExportIsRecordedWithTheScreenFormatAndRowCountOnly() throws Exception {
        User nurse = activeUser(userService, "nurse@clinic.test", "NURSE");
        String token = bearer(mvc, "nurse@clinic.test", PASSWORD);
        export(token, "{\"screen\":\"debtors\",\"format\":\"pdf\",\"rows\":12}").andExpect(status().isNoContent());
        var row = jdbc.sql("select actor_id, entity_type, details::text as d from audit_log where action = 'DATA_EXPORTED'")
                .query((rs, n) -> new String[] {rs.getString("actor_id"), rs.getString("entity_type"), rs.getString("d")}).single();
        assertThat(row[0]).isEqualTo(nurse.getId().toString());
        assertThat(row[1]).isEqualTo("EXPORT");
        assertThat(row[2]).contains("debtors").contains("pdf").contains("12");
    }

    @Test
    void aBadExportNoticeIsRefusedAndSigningInIsRequired() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        String token = bearer(mvc, "nurse@clinic.test", PASSWORD);
        export(token, "{\"screen\":\"Bad Screen!\",\"format\":\"pdf\",\"rows\":1}").andExpect(status().isBadRequest());
        export(token, "{\"screen\":\"debtors\",\"format\":\"exe\",\"rows\":1}").andExpect(status().isBadRequest());
        export(token, "{\"screen\":\"debtors\",\"format\":\"csv\",\"rows\":-1}").andExpect(status().isBadRequest());
        export(null, "{\"screen\":\"debtors\",\"format\":\"csv\",\"rows\":1}").andExpect(status().isUnauthorized());
        assertThat(jdbc.sql("select count(*) from audit_log where action = 'DATA_EXPORTED'").query(Long.class).single()).isZero();
    }

    @Test
    void takingARoleAwayWorksOnTheNextRequestWithTheSameToken() throws Exception {
        User accountant = activeUser(userService, "accounts@clinic.test", "ACCOUNTANT");
        String token = bearer(mvc, "accounts@clinic.test", PASSWORD);
        mvc.perform(get("/api/v1/billing/debtors").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());

        jdbc.sql("delete from user_roles where user_id = ?").param(accountant.getId()).update();
        mvc.perform(get("/api/v1/billing/debtors").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isForbidden());

        jdbc.sql("insert into user_roles (user_id, role_id) select ?, id from roles where code = 'ACCOUNTANT'")
                .param(accountant.getId()).update();
        mvc.perform(get("/api/v1/billing/debtors").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
    }
}
