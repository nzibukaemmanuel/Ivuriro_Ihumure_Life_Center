package com.clinic.cms.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.domain.User;
import com.jayway.jsonpath.JsonPath;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Shared helpers for HTTP tests that need real signed-in users. */
public final class AuthTestSupport {

    public static final String PASSWORD = "correct horse battery staple";
    private static final String TEMP = "temporary passphrase one";
    private static final Pattern REFRESH_COOKIE = Pattern.compile("cms_refresh=([^;]*)");

    private AuthTestSupport() {
    }

    /** Creates an account that has already completed its first-login password change. */
    public static User activeUser(UserService users, String email, String role) {
        User u = users.createUser(new CreateUserCommand(email, "Test " + role, TEMP, Set.of(role), null));
        users.changePassword(u.getId(), TEMP, PASSWORD);
        return u;
    }

    public static MvcResult login(MockMvc mvc, String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")).andReturn();
    }

    /** Signs in and returns the bearer header value. */
    public static String bearer(MockMvc mvc, String email, String password) throws Exception {
        MvcResult r = login(mvc, email, password);
        assertThat(r.getResponse().getStatus()).as("login for " + email).isEqualTo(200);
        return "Bearer " + JsonPath.<String>read(r.getResponse().getContentAsString(), "$.accessToken");
    }

    public static String refreshCookie(MvcResult loginResult) {
        String header = loginResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(header).isNotNull();
        Matcher m = REFRESH_COOKIE.matcher(header);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }
}
