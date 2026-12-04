package com.clinic.cms.user.application;

import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.domain.UserStatus;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only lookup of staff by role, so other modules never reach into the user tables themselves. */
@Service
@RequiredArgsConstructor
public class StaffDirectory {

    private final UserRepository users;

    /** Active staff holding the role, in name order. */
    @Transactional(readOnly = true)
    public List<StaffMember> activeWithRole(String roleCode) {
        return users.findByRoleAndStatusOrderByName(roleCode, UserStatus.ACTIVE).stream()
                .map(StaffDirectory::member)
                .toList();
    }

    /** The account if it exists and holds the role; active or not. */
    @Transactional(readOnly = true)
    public Optional<StaffMember> findWithRole(UUID id, String roleCode) {
        return users.findWithRolesById(id).filter(u -> u.hasRole(roleCode)).map(StaffDirectory::member);
    }

    /** Any staff account by id, whatever its role or status (for showing a name on an old record). */
    @Transactional(readOnly = true)
    public Optional<StaffMember> find(UUID id) {
        return users.findById(id).map(StaffDirectory::member);
    }

    private static StaffMember member(User u) {
        return new StaffMember(u.getId(), u.getFullName(), u.getStatus() == UserStatus.ACTIVE);
    }
}
