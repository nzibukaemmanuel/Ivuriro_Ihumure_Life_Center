package com.clinic.cms.message;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class MessageApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired JdbcClient jdbc;

    private String nurse;
    private String doc;
    private String pharm;
    private UUID nurseId;
    private UUID docId;

    @BeforeEach
    void setUp() throws Exception {
        nurseId = activeUser(userService, "nurse@clinic.test", "NURSE").getId();
        docId = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        activeUser(userService, "pharm@clinic.test", "PHARMACIST");
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        doc = bearer(mvc, "doc@clinic.test", PASSWORD);
        pharm = bearer(mvc, "pharm@clinic.test", PASSWORD);
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("delete from messages").update();
        tokens.deleteAll();
        users.deleteAll();
    }

    private ResultActions call(String auth, String path) throws Exception {
        return mvc.perform(get("/api/v1/messages" + path).header(HttpHeaders.AUTHORIZATION, auth));
    }

    private ResultActions send(String auth, String json) throws Exception {
        return mvc.perform(post("/api/v1/messages").header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String json(UUID to, String subject, String body) {
        return "{\"recipientId\":" + (to == null ? "null" : "\"" + to + "\"") + ",\"subject\":\"" + subject + "\",\"body\":\"" + body + "\"}";
    }

    @Test
    void sendingShowsInTheRecipientsInboxAndTheSendersSentListOnly() throws Exception {
        send(nurse, json(docId, "Bed 4", "Please review when free")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.otherName").exists());
        call(doc, "/inbox").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].subject").value("Bed 4")).andExpect(jsonPath("$[0].read").value(false));
        call(nurse, "/sent").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].read").value(true));
        call(nurse, "/inbox").andExpect(jsonPath("$.length()").value(0));
        call(pharm, "/inbox").andExpect(jsonPath("$.length()").value(0));
        call(pharm, "/sent").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void unreadCountDropsWhenTheRecipientReadsIt() throws Exception {
        String id = JsonPath.read(send(nurse, json(docId, "Hi", "Hello")).andReturn().getResponse().getContentAsString(), "$.id");
        call(doc, "/unread-count").andExpect(jsonPath("$.unread").value(1));
        mvc.perform(post("/api/v1/messages/" + id + "/read").header(HttpHeaders.AUTHORIZATION, doc)).andExpect(status().isNoContent());
        call(doc, "/unread-count").andExpect(jsonPath("$.unread").value(0));
        call(doc, "/inbox").andExpect(jsonPath("$[0].read").value(true));
    }

    @Test
    void onlyTheRecipientCanMarkAMessageRead() throws Exception {
        String id = JsonPath.read(send(nurse, json(docId, "Hi", "Hello")).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(post("/api/v1/messages/" + id + "/read").header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/messages/" + id + "/read").header(HttpHeaders.AUTHORIZATION, pharm)).andExpect(status().isNotFound());
        call(doc, "/unread-count").andExpect(jsonPath("$.unread").value(1));
    }

    @Test
    void rejectsEmptyOversizedAndSelfAddressedMessagesWithEveryProblemAtOnce() throws Exception {
        send(nurse, json(null, " ", " ")).andExpect(status().isBadRequest());
        send(nurse, json(nurseId, "Note", "To me")).andExpect(status().isBadRequest());
        send(nurse, json(docId, "x".repeat(151), "ok")).andExpect(status().isBadRequest());
        send(nurse, json(docId, "ok", "x".repeat(2001))).andExpect(status().isBadRequest());
        send(nurse, json(UUID.randomUUID(), "ok", "ok")).andExpect(status().isBadRequest());
        assertThat(jdbc.sql("select count(*) from messages").query(Long.class).single()).isZero();
    }

    @Test
    void cannotMessageADisabledPerson() throws Exception {
        jdbc.sql("update users set status = 'DISABLED' where id = :id").param("id", docId).update();
        send(nurse, json(docId, "Hi", "Hello")).andExpect(status().isBadRequest());
        call(nurse, "/people").andExpect(jsonPath("$[?(@.id=='" + docId + "')]").isEmpty());
    }

    @Test
    void peopleListsActiveColleaguesWithRolesButNotTheCaller() throws Exception {
        call(nurse, "/people").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.id=='" + nurseId + "')]").isEmpty());
    }

    @Test
    void sendingIsAuditedWithoutTheText() throws Exception {
        String id = JsonPath.read(send(nurse, json(docId, "Secret subject", "Secret body")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        var rows = jdbc.sql("select details::text from audit_log where action = 'MESSAGE_SENT' and entity_id = cast(:id as uuid)").param("id", id).query(String.class).list();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).doesNotContain("Secret").contains(docId.toString());
    }

    @Test
    void eachPersonCanRemoveAMessageFromTheirOwnListOnly() throws Exception {
        String id = JsonPath.read(send(nurse, json(docId, "Bed 4", "Please review")).andReturn().getResponse().getContentAsString(), "$.id");
        // the recipient removes it: gone from their inbox and their unread count, still in the sender's Sent
        mvc.perform(delete("/api/v1/messages/" + id).header(HttpHeaders.AUTHORIZATION, doc)).andExpect(status().isNoContent());
        call(doc, "/inbox").andExpect(jsonPath("$.length()").value(0));
        call(doc, "/unread-count").andExpect(jsonPath("$.unread").value(0));
        call(nurse, "/sent").andExpect(jsonPath("$.length()").value(1));
        // a stranger cannot remove it
        mvc.perform(delete("/api/v1/messages/" + id).header(HttpHeaders.AUTHORIZATION, pharm)).andExpect(status().isNotFound());
        // once the sender removes it too, the row is gone
        mvc.perform(delete("/api/v1/messages/" + id).header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isNoContent());
        call(nurse, "/sent").andExpect(jsonPath("$.length()").value(0));
        assertThat(jdbc.sql("select count(*) from messages").query(Long.class).single()).isZero();
        mvc.perform(delete("/api/v1/messages/" + id).header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isNotFound());
    }

    @Test
    void requiresSignIn() throws Exception {
        mvc.perform(get("/api/v1/messages/inbox")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/messages").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }
}
