package com.clinic.cms.notification.api;

import com.clinic.cms.notification.application.NotificationService;
import com.clinic.cms.notification.application.NotificationService.Inbox;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's own notifications. Every signed-in staff member has them; no extra permission is needed. */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
class NotificationController {

    private final NotificationService service;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    Inbox inbox(@AuthenticationPrincipal Jwt jwt) {
        return service.inbox(me(jwt));
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("isAuthenticated()")
    ResponseEntity<Void> read(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.markRead(me(jwt), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    @PreAuthorize("isAuthenticated()")
    ResponseEntity<Void> readAll(@AuthenticationPrincipal Jwt jwt) {
        service.markAllRead(me(jwt));
        return ResponseEntity.noContent().build();
    }

    private static UUID me(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
