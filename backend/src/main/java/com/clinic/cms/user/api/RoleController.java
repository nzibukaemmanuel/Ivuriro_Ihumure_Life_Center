package com.clinic.cms.user.api;

import com.clinic.cms.user.application.RoleView;
import com.clinic.cms.user.application.UserAdminService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/roles")
@RequiredArgsConstructor
class RoleController {

    private final UserAdminService service;

    @GetMapping
    @PreAuthorize("hasAuthority('ROLE_READ')")
    List<RoleView> list() {
        return service.listRoles();
    }
}
