package com.clinic.cms.system.api;

import com.clinic.cms.system.application.SystemStatusService;
import com.clinic.cms.system.application.SystemStatusView;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** For the people who run the system (the audit-log readers): is it healthy, and does anything need attention. */
@RestController
@RequestMapping("/api/v1/system")
@RequiredArgsConstructor
class SystemController {

    private final SystemStatusService service;

    @GetMapping("/status")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    SystemStatusView status() {
        return service.status();
    }
}
