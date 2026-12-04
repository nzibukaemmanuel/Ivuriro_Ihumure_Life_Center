package com.clinic.cms.user.domain;

import com.clinic.cms.common.domain.AuditableEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * A staff account. Never hard-deleted: deactivate instead, because the audit log references users.
 * Lockout rules live here so they are enforced the same way wherever login is attempted.
 */
@Getter
@Entity
@Table(name = "users")
public class User extends AuditableEntity {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final long LOCK_MINUTES = 15;

    @Column(name = "clinic_id")
    private UUID clinicId;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    /** Assigned by the database from a sequence (for example STF-000007). */
    @Generated(event = EventType.INSERT)
    @Column(name = "staff_number", nullable = false, insertable = false, updatable = false, length = 20)
    private String staffNumber;

    @Column(length = 20)
    private String phone;

    @Column(name = "national_id", length = 20)
    private String nationalId;

    @Column(name = "job_title", length = 100)
    private String jobTitle;

    @Column(length = 100)
    private String department;

    @Column(name = "professional_license_number", length = 50)
    private String professionalLicenseNumber;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword = true;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    protected User() {
        // for JPA
    }

    public User(String email, String fullName, String passwordHash) {
        this.email = normalizeEmail(email);
        this.fullName = fullName;
        this.passwordHash = passwordHash;
    }

    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Records a bad password; locks the account after too many consecutive failures. */
    public void recordFailedLogin(Instant now) {
        failedLoginAttempts++;
        if (failedLoginAttempts >= MAX_FAILED_ATTEMPTS) {
            lockedUntil = now.plusSeconds(LOCK_MINUTES * 60);
            failedLoginAttempts = 0;
        }
    }

    public void recordSuccessfulLogin(Instant now) {
        failedLoginAttempts = 0;
        lockedUntil = null;
        lastLoginAt = now;
    }

    public void changePassword(String newPasswordHash, boolean mustChangeAgain) {
        this.passwordHash = newPasswordHash;
        this.mustChangePassword = mustChangeAgain;
    }

    public void deactivate() {
        this.status = UserStatus.DISABLED;
    }

    public void activate() {
        this.status = UserStatus.ACTIVE;
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    public void updateProfile(String fullName) {
        this.fullName = fullName;
    }

    public void updateDetails(StaffDetails d) {
        this.phone = d.phone();
        this.nationalId = d.nationalId();
        this.jobTitle = d.jobTitle();
        this.department = d.department();
        this.professionalLicenseNumber = d.professionalLicenseNumber();
    }

    public void replaceRoles(Set<Role> newRoles) {
        this.roles.clear();
        this.roles.addAll(newRoles);
    }

    public void assignClinic(UUID clinicId) {
        this.clinicId = clinicId;
    }

    public void unlock() {
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    public boolean hasRole(String roleCode) {
        return roles.stream().anyMatch(r -> r.getCode().equals(roleCode));
    }

    public void stampCreatedBy(UUID actorId) {
        this.createdBy = actorId;
        this.updatedBy = actorId;
    }

    public void stampUpdatedBy(UUID actorId) {
        this.updatedBy = actorId;
    }
}
