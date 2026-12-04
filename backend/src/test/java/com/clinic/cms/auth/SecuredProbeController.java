package com.clinic.cms.auth;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Test-only endpoints used to prove authentication and permission checks are enforced server-side. */
@RestController
class SecuredProbeController {

    @GetMapping("/probe/authenticated")
    String authenticated() {
        return "ok";
    }

    @GetMapping("/probe/user-write")
    @PreAuthorize("hasAuthority('USER_WRITE')")
    String userWrite() {
        return "ok";
    }
}
