package com.clinic.cms.user.application;

import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.user.domain.PasswordPolicy;
import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.domain.StaffDetails;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.RoleRepository;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Business operations on staff accounts. Controllers (step 5) delegate here. */
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;

    /** Creates an account with a temporary password the user must change at first login. */
    @Transactional
    public User createUser(CreateUserCommand cmd) {
        String email = User.normalizeEmail(cmd.email());
        if (users.existsByEmail(email)) {
            throw new BusinessRuleException("USER_EMAIL_TAKEN", "A user with this email already exists");
        }
        requireStrongPassword(cmd.temporaryPassword(), email);
        StaffDetails details = checkedDetails(cmd.details(), null);

        Set<String> codes = cmd.roleCodes() == null ? Set.of() : cmd.roleCodes();
        List<Role> found = roles.findByCodeIn(codes);
        if (found.size() != codes.size()) {
            throw new BusinessRuleException("UNKNOWN_ROLE", "One or more roles do not exist");
        }

        User user = new User(email, cmd.fullName().trim(), passwordEncoder.encode(cmd.temporaryPassword()));
        user.replaceRoles(new HashSet<>(found));
        user.updateDetails(details);
        user.assignClinic(cmd.clinicId());
        if (cmd.actorId() != null) {
            user.stampCreatedBy(cmd.actorId());
        }
        // Flush now: assigns generated timestamps for the response and surfaces a concurrent
        // duplicate-email insert here, where it is translated to a 409.
        return users.saveAndFlush(user);
    }

    /** Administrator sets a new temporary password: user must change it, and any lockout is cleared. */
    @Transactional
    public void resetPassword(UUID userId, String temporaryPassword) {
        User user = users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
        requireStrongPassword(temporaryPassword, user.getEmail());
        user.changePassword(passwordEncoder.encode(temporaryPassword), true);
        user.unlock();
    }

    /** Self-service change: requires the current password, clears the must-change flag. */
    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword) {
        User user = users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessRuleException("INVALID_CURRENT_PASSWORD", "Current password is incorrect");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BusinessRuleException("PASSWORD_REUSED", "New password must differ from the current one");
        }
        requireStrongPassword(newPassword, user.getEmail());
        user.changePassword(passwordEncoder.encode(newPassword), false);
    }

    /**
     * Cleans and checks staff details, then makes sure no other account already has the same National ID or
     * licence number. {@code selfId} is the account being edited (null when creating).
     */
    StaffDetails checkedDetails(StaffDetails details, UUID selfId) {
        StaffDetails d = StaffDetailsRules.check(details);
        if (d.nationalId() != null && (selfId == null ? users.existsByNationalId(d.nationalId())
                : users.existsByNationalIdAndIdNot(d.nationalId(), selfId))) {
            throw new BusinessRuleException("STAFF_NATIONAL_ID_TAKEN", "Another staff account already has this National ID");
        }
        String licence = d.professionalLicenseNumber();
        if (licence != null && (selfId == null ? users.existsByProfessionalLicenseNumber(licence)
                : users.existsByProfessionalLicenseNumberAndIdNot(licence, selfId))) {
            throw new BusinessRuleException("STAFF_LICENSE_TAKEN", "Another staff account already has this licence number");
        }
        return d;
    }

    private void requireStrongPassword(String password, String email) {
        List<String> problems = PasswordPolicy.violations(password, email);
        if (!problems.isEmpty()) {
            throw new BusinessRuleException("WEAK_PASSWORD", "Password " + String.join(", ", problems));
        }
    }
}
