package com.clinic.cms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** What a live system must not expose, checked with the production profile switched on. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
class ProductionProfileTests {

    @Autowired MockMvc mvc;
    @Autowired Environment env;

    @Test
    void interactiveApiDocumentationIsNotServed() throws Exception {
        for (String path : new String[] {"/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs", "/v3/api-docs/swagger-config"}) {
            int code = mvc.perform(get(path)).andReturn().getResponse().getStatus();
            assertThat(code).as(path).isGreaterThanOrEqualTo(400);
        }
    }

    @Test
    void onlyHealthIsExposedAndItShowsNoDetails() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
        assertThat(mvc.perform(get("/actuator/info")).andReturn().getResponse().getStatus()).isGreaterThanOrEqualTo(400);
        assertThat(mvc.perform(get("/actuator/env")).andReturn().getResponse().getStatus()).isGreaterThanOrEqualTo(400);
    }

    @Test
    void settingsThatKeepPatientDataOutOfLogsAndFinishRequestsOnShutdown() {
        assertThat(env.getProperty("server.shutdown")).isEqualTo("graceful");
        assertThat(env.getProperty("logging.level.org.hibernate.SQL")).isEqualTo("OFF");
        assertThat(env.getProperty("logging.level.org.hibernate.orm.jdbc.bind")).isEqualTo("OFF");
        assertThat(env.getProperty("server.error.include-stacktrace")).isEqualTo("never");
        assertThat(env.getProperty("server.tomcat.remoteip.internal-proxies")).contains("192\\.168").doesNotContain("0.0.0.0/0");
    }

    @Test
    void anUnknownAddressAnswersWithoutLeakingInternals() throws Exception {
        String body = mvc.perform(get("/api/v1/does-not-exist")).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("Exception").doesNotContain("at com.clinic");
    }
}
