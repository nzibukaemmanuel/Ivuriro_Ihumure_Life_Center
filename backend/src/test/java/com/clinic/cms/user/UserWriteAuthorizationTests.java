package com.clinic.cms.user;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class UserWriteAuthorizationTests {

    private static final String ID = "00000000-0000-0000-0000-000000000000";

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;

    @AfterEach
    void cleanUp() {
        tokens.deleteAll();
        users.deleteAll();
    }

    @Test
    void a_forbidden_caller_is_refused_with_403_even_when_the_body_is_invalid() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        String nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        String[][] writes = {
            {"POST", "/api/v1/users"}, {"PUT", "/api/v1/users/" + ID}, {"POST", "/api/v1/users/" + ID + "/deactivate"},
            {"POST", "/api/v1/users/" + ID + "/activate"}, {"POST", "/api/v1/users/" + ID + "/reset-password"},
        };
        for (String[] w : writes) {
            int status = mvc.perform(request(HttpMethod.valueOf(w[0]), w[1]).header(HttpHeaders.AUTHORIZATION, nurse)
                    .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse().getStatus();
            assertThat(status).as("%s %s", w[0], w[1]).isEqualTo(403);
        }
    }
}
