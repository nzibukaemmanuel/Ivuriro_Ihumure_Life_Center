package com.clinic.cms.message.api;

import com.clinic.cms.message.application.MessageService;
import com.clinic.cms.message.application.MessageService.MessageView;
import com.clinic.cms.message.application.MessageService.Person;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in person's own messages. Every signed-in staff member has them; no extra permission is needed. */
@RestController
@RequestMapping("/api/v1/messages")
@RequiredArgsConstructor
class MessageController {

    /** What the header badge needs. */
    record Unread(long unread) { }

    private final MessageService service;

    @GetMapping("/inbox")
    @PreAuthorize("isAuthenticated()")
    List<MessageView> inbox(@AuthenticationPrincipal Jwt jwt) {
        return service.inbox(me(jwt));
    }

    @GetMapping("/sent")
    @PreAuthorize("isAuthenticated()")
    List<MessageView> sent(@AuthenticationPrincipal Jwt jwt) {
        return service.sent(me(jwt));
    }

    @GetMapping("/unread-count")
    @PreAuthorize("isAuthenticated()")
    Unread unread(@AuthenticationPrincipal Jwt jwt) {
        return new Unread(service.unread(me(jwt)));
    }

    @GetMapping("/people")
    @PreAuthorize("isAuthenticated()")
    List<Person> people(@AuthenticationPrincipal Jwt jwt) {
        return service.people(me(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("isAuthenticated()")
    MessageView send(@AuthenticationPrincipal Jwt jwt, @RequestBody SendRequest request) {
        return service.send(me(jwt), request.recipientId(), request.subject(), request.body());
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("isAuthenticated()")
    ResponseEntity<Void> read(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.markRead(me(jwt), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    ResponseEntity<Void> remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.remove(me(jwt), id);
        return ResponseEntity.noContent().build();
    }

    private static UUID me(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
