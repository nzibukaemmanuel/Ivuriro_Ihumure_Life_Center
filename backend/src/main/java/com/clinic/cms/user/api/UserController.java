package com.clinic.cms.user.api;

import com.clinic.cms.common.api.PageResponse;
import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserAdminService;
import com.clinic.cms.user.application.UserSearch;
import com.clinic.cms.user.application.UserView;
import com.clinic.cms.user.domain.UserStatus;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Account administration. Every method is permission-checked on the server, whatever the UI hides. */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
class UserController {

    private final UserAdminService service;

    @GetMapping
    @PreAuthorize("hasAuthority('USER_READ')")
    PageResponse<UserView> list(@RequestParam(required = false) String search,
                                @RequestParam(required = false) UserStatus status,
                                @RequestParam(required = false) String role,
                                @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate createdFrom,
                                @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate createdTo,
                                @PageableDefault(size = 20, sort = "fullName") Pageable pageable) {
        return PageResponse.from(service.search(new UserSearch(search, status, role, createdFrom, createdTo), pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('USER_READ')")
    UserView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('USER_WRITE')")
    ResponseEntity<UserView> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateUserRequest body) {
        UserView created = service.create(new CreateUserCommand(body.email(), body.fullName(),
                body.temporaryPassword(), body.roleCodes(), null, actor(jwt), body.details()));
        return ResponseEntity.created(URI.create("/api/v1/users/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('USER_WRITE')")
    UserView update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                    @Valid @RequestBody UpdateUserRequest body) {
        return service.update(actor(jwt), id, body.fullName(), body.roleCodes(), body.details());
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAuthority('USER_WRITE')")
    UserView deactivate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.deactivate(actor(jwt), id);
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAuthority('USER_WRITE')")
    UserView activate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.activate(actor(jwt), id);
    }

    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasAuthority('USER_WRITE')")
    ResponseEntity<Void> resetPassword(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                       @Valid @RequestBody ResetPasswordRequest body) {
        service.resetPassword(actor(jwt), id, body.temporaryPassword());
        return ResponseEntity.noContent().build();
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
