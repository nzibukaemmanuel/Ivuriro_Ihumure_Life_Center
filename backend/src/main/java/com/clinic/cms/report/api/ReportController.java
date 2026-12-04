package com.clinic.cms.report.api;

import com.clinic.cms.report.application.ReportService;
import com.clinic.cms.report.application.ReportView;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Management figures. Read-only, and limited to the Administrator and the Accountant. */
@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
class ReportController {

    private final ReportService service;

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('REPORT_READ')")
    ReportView summary(@AuthenticationPrincipal Jwt jwt,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.summary(UUID.fromString(jwt.getSubject()), from, to);
    }
}
