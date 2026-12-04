package com.clinic.cms.auth.api;

import com.clinic.cms.auth.application.AuthService;
import com.clinic.cms.auth.application.AuthSession;
import com.clinic.cms.auth.application.InvalidRefreshTokenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Thin HTTP layer: parses input, sets cookies, delegates everything else to {@link AuthService}. */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
class AuthController {

    /**
     * Cookie-based endpoints require this header. A cross-site page cannot add a custom header
     * without a CORS preflight that we never approve, which blocks forged requests (CSRF) even
     * if SameSite were bypassed.
     */
    static final String CLIENT_HEADER = "X-CMS-Client";

    private final AuthService authService;
    private final RefreshCookies cookies;

    @PostMapping("/login")
    ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return respond(authService.login(body.email(), body.password(), request.getRemoteAddr()));
    }

    @PostMapping("/refresh")
    ResponseEntity<TokenResponse> refresh(
            @RequestHeader(value = CLIENT_HEADER, required = false) String clientHeader,
            @CookieValue(name = "${cms.auth.cookie-name:cms_refresh}", required = false) String refreshToken,
            HttpServletResponse response) {
        requireClientHeader(clientHeader);
        try {
            return respond(authService.refresh(refreshToken));
        } catch (InvalidRefreshTokenException e) {
            response.addHeader(HttpHeaders.SET_COOKIE, cookies.clear());
            throw e;
        }
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(
            @RequestHeader(value = CLIENT_HEADER, required = false) String clientHeader,
            @CookieValue(name = "${cms.auth.cookie-name:cms_refresh}", required = false) String refreshToken) {
        requireClientHeader(clientHeader);
        authService.logout(refreshToken);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear()).build();
    }

    /** Allowed even for accounts that must change their password: this is the one thing they can do. */
    @PostMapping("/change-password")
    ResponseEntity<TokenResponse> changePassword(@AuthenticationPrincipal Jwt jwt,
                                                 @Valid @RequestBody ChangePasswordRequest body) {
        return respond(authService.changePassword(UUID.fromString(jwt.getSubject()),
                body.currentPassword(), body.newPassword()));
    }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        return MeResponse.from(authService.currentUser(UUID.fromString(jwt.getSubject())));
    }

    private ResponseEntity<TokenResponse> respond(AuthSession session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.issue(session.refreshToken()))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(TokenResponse.from(session));
    }

    private static void requireClientHeader(String value) {
        if (value == null || value.isBlank()) {
            throw new AccessDeniedException("Missing client header");
        }
    }
}
