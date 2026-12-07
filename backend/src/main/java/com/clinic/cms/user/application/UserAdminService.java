package com.clinic.cms.user.application;

import com.clinic.cms.common.error.BadRequestException;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.domain.StaffDetails;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.domain.UserStatus;
import com.clinic.cms.user.infrastructure.RoleRepository;
import com.clinic.cms.user.infrastructure.UserRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Administrator operations on accounts. Rules enforced here (not in the controller):
 * an administrator cannot deactivate, re-role or reset the password of their own account, and the
 * last active administrator can never be removed, so the clinic cannot lock itself out.
 */
@Service
@RequiredArgsConstructor
public class UserAdminService {

    static final String ADMIN_ROLE = "ADMINISTRATOR";
    private static final Set<String> SORTABLE = Set.of("email", "fullName", "createdAt", "status", "lastLoginAt", "staffNumber");

    private final UserRepository users;
    private final RoleRepository roles;
    private final UserService userService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<UserView> search(UserSearch search, Pageable pageable) {
        pageable.getSort().forEach(order -> {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new BadRequestException("INVALID_SORT",
                        "Sort must be one of: " + String.join(", ", new java.util.TreeSet<>(SORTABLE)));
            }
        });
        Page<User> page = users.findAll(toSpec(search), pageable);
        // One extra query initialises the roles of every user on this page (no per-row queries).
        users.findWithRolesByIdIn(page.getContent().stream().map(User::getId).toList());
        var now = clock.instant();
        return page.map(u -> UserView.from(u, now));
    }

    @Transactional(readOnly = true)
    public UserView get(UUID id) {
        return UserView.from(load(id), clock.instant());
    }

    @Transactional
    public UserView create(CreateUserCommand cmd) {
        User user = userService.createUser(cmd);
        events.publishEvent(new UserEvent.Created(cmd.actorId(), user.getId()));
        return UserView.from(user, clock.instant());
    }

    /** Name and roles only; the staff details already on the account are left as they are. */
    @Transactional
    public UserView update(UUID actorId, UUID targetId, String fullName, Set<String> roleCodes) {
        return update(actorId, targetId, fullName, roleCodes, null);
    }

    /** @param details replaces the staff details (null fields clear them); a null object leaves them unchanged */
    @Transactional
    public UserView update(UUID actorId, UUID targetId, String fullName, Set<String> roleCodes, StaffDetails details) {
        User target = load(targetId);
        Set<Role> newRoles = resolveRoles(roleCodes);

        Set<String> newCodes = new HashSet<>();
        newRoles.forEach(r -> newCodes.add(r.getCode()));
        Set<String> oldCodes = new HashSet<>();
        target.getRoles().forEach(r -> oldCodes.add(r.getCode()));

        if (!oldCodes.equals(newCodes)) {
            if (actorId.equals(targetId)) {
                throw new BusinessRuleException("SELF_ROLE_CHANGE", "You cannot change your own roles");
            }
            if (target.hasRole(ADMIN_ROLE) && !newCodes.contains(ADMIN_ROLE)) {
                guardLastAdministrator(target);
            }
            target.replaceRoles(newRoles);
        }
        target.updateProfile(fullName.trim());
        if (details != null) {
            target.updateDetails(userService.checkedDetails(details, targetId));
        }
        target.stampUpdatedBy(actorId);
        events.publishEvent(new UserEvent.Updated(actorId, targetId));
        return UserView.from(target, clock.instant());
    }

    /** Idempotent. Ends the user's sessions (the auth module reacts to the event in this transaction). */
    @Transactional
    public UserView deactivate(UUID actorId, UUID targetId) {
        if (actorId.equals(targetId)) {
            throw new BusinessRuleException("SELF_DEACTIVATION", "You cannot deactivate your own account");
        }
        User target = load(targetId);
        if (target.isActive()) {
            guardLastAdministrator(target);
            target.deactivate();
            target.stampUpdatedBy(actorId);
            events.publishEvent(new UserEvent.Deactivated(actorId, targetId));
        }
        return UserView.from(target, clock.instant());
    }

    @Transactional
    public UserView activate(UUID actorId, UUID targetId) {
        User target = load(targetId);
        if (!target.isActive()) {
            target.activate();
            target.stampUpdatedBy(actorId);
            events.publishEvent(new UserEvent.Activated(actorId, targetId));
        }
        return UserView.from(target, clock.instant());
    }

    @Transactional
    public void resetPassword(UUID actorId, UUID targetId, String temporaryPassword) {
        if (actorId.equals(targetId)) {
            throw new BusinessRuleException("SELF_PASSWORD_RESET",
                    "Use change password for your own account");
        }
        load(targetId);
        userService.resetPassword(targetId, temporaryPassword);
        events.publishEvent(new UserEvent.PasswordReset(actorId, targetId));
    }

    @Transactional(readOnly = true)
    public List<RoleView> listRoles() {
        return roles.findAllByOrderByNameAsc().stream().map(RoleView::from).toList();
    }

    private User load(UUID id) {
        return users.findWithRolesById(id).orElseThrow(() -> new NotFoundException("User not found"));
    }

    private Set<Role> resolveRoles(Set<String> codes) {
        if (codes == null || codes.isEmpty()) {
            throw new BusinessRuleException("ROLE_REQUIRED", "At least one role is required");
        }
        List<Role> found = roles.findByCodeIn(codes);
        if (found.size() != codes.size()) {
            throw new BusinessRuleException("UNKNOWN_ROLE", "One or more roles do not exist");
        }
        return new HashSet<>(found);
    }

    /** Takes row locks on all active administrators so two concurrent removals cannot both succeed. */
    private void guardLastAdministrator(User target) {
        if (!target.hasRole(ADMIN_ROLE) || !target.isActive()) {
            return;
        }
        if (users.lockByRoleAndStatus(ADMIN_ROLE, UserStatus.ACTIVE).size() <= 1) {
            throw new BusinessRuleException("LAST_ADMINISTRATOR",
                    "At least one active administrator must remain");
        }
    }

    private static Specification<User> toSpec(UserSearch s) {
        return (root, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            if (s.status() != null) {
                all.add(cb.equal(root.get("status"), s.status()));
            }
            if (s.roleCode() != null && !s.roleCode().isBlank()) {
                all.add(cb.equal(root.join("roles").get("code"), s.roleCode()));
            }
            if (s.createdFrom() != null) {
                all.add(cb.greaterThanOrEqualTo(root.<java.time.Instant>get("createdAt"),
                        s.createdFrom().atStartOfDay(java.time.ZoneId.of("Africa/Kampala")).toInstant()));
            }
            if (s.createdTo() != null) {
                all.add(cb.lessThan(root.<java.time.Instant>get("createdAt"),
                        s.createdTo().plusDays(1).atStartOfDay(java.time.ZoneId.of("Africa/Kampala")).toInstant()));
            }
            if (s.text() != null && !s.text().isBlank()) {
                String escaped = s.text().trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                String like = "%" + escaped + "%";
                all.add(cb.or(cb.like(cb.lower(root.get("email")), like, '\\'),
                        cb.like(cb.lower(root.get("fullName")), like, '\\'),
                        cb.like(cb.lower(root.get("staffNumber")), like, '\\')));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
