package com.clinic.cms.common.security;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Turns token claims into Spring authorities. Permission codes (e.g. USER_WRITE) become
 * authorities used by {@code @PreAuthorize("hasAuthority('USER_WRITE')")}.
 * A user who must change their password gets ONLY {@link #PASSWORD_CHANGE_REQUIRED}, so every
 * permission-protected endpoint refuses them until the password is changed.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthoritiesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    public static final String PERMISSIONS_CLAIM = "perm";
    public static final String MUST_CHANGE_CLAIM = "mcp";
    public static final String PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";

    private final AccountStatusCheck accounts;

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        if (Boolean.TRUE.equals(jwt.getClaimAsBoolean(MUST_CHANGE_CLAIM))) {
            return List.of(new SimpleGrantedAuthority(PASSWORD_CHANGE_REQUIRED));
        }
        // The token only says who the person is; what they may do is read from their roles as they are now.
        Set<String> perms;
        try {
            perms = accounts.permissionsOf(UUID.fromString(jwt.getSubject()));
        } catch (IllegalArgumentException | NullPointerException e) {
            return List.of();
        }
        return perms.stream().<GrantedAuthority>map(SimpleGrantedAuthority::new).toList();
    }
}
