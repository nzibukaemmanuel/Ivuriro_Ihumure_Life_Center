package com.clinic.cms.user.application;

import com.clinic.cms.user.domain.Permission;
import com.clinic.cms.user.domain.Role;
import java.util.List;

public record RoleView(String code, String name, String description, List<String> permissions) {

    static RoleView from(Role r) {
        return new RoleView(r.getCode(), r.getName(), r.getDescription(),
                r.getPermissions().stream().map(Permission::getCode).sorted().toList());
    }
}
