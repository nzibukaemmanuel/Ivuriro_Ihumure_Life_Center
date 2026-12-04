package com.clinic.cms.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.common.security.RateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "cms.auth.login-rate-per-minute=3")
@AutoConfigureMockMvc
class RateLimitTests {

    @Autowired MockMvc mvc;

    @Test
    void limiterAllowsTheBurstThenReportsHowLongToWait() {
        RateLimiter limiter = new RateLimiter(2);

        assertThat(limiter.tryAcquire("ip-a")).isZero();
        assertThat(limiter.tryAcquire("ip-a")).isZero();
        assertThat(limiter.tryAcquire("ip-a")).isPositive();
    }

    @Test
    void limiterKeepsClientsIndependent() {
        RateLimiter limiter = new RateLimiter(1);

        assertThat(limiter.tryAcquire("ip-a")).isZero();
        assertThat(limiter.tryAcquire("ip-a")).isPositive();
        assertThat(limiter.tryAcquire("ip-b")).isZero();
    }

    @Test
    void loginIsThrottledAfterThePerMinuteLimit() throws Exception {
        String body = "{\"email\":\"nobody@clinic.test\",\"password\":\"whatever password\"}";
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized());
        }

        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }
}
