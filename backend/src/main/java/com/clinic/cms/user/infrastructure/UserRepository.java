package com.clinic.cms.user.infrastructure;

import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.domain.UserStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    /** Loads roles and permissions in one query; emails are stored lower-case. */
    @EntityGraph(attributePaths = {"roles", "roles.permissions"})
    Optional<User> findByEmail(String email);

    @EntityGraph(attributePaths = {"roles", "roles.permissions"})
    Optional<User> findWithRolesById(UUID id);

    /** Initialises roles for a page of users already loaded, avoiding one query per row. */
    @EntityGraph(attributePaths = "roles")
    List<User> findWithRolesByIdIn(Collection<UUID> ids);

    boolean existsByEmail(String email);

    boolean existsByNationalId(String nationalId);

    boolean existsByNationalIdAndIdNot(String nationalId, UUID id);

    boolean existsByProfessionalLicenseNumber(String number);

    boolean existsByProfessionalLicenseNumberAndIdNot(String number, UUID id);

    boolean existsByIdAndStatus(UUID id, UserStatus status);

    /**
     * Locks the rows of every user holding a role in the given status, so concurrent
     * "remove an administrator" operations are serialised and the last-admin rule cannot be raced.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u join u.roles r where r.code = :roleCode and u.status = :status")
    List<User> lockByRoleAndStatus(String roleCode, UserStatus status);

    @Query("select u from User u join u.roles r where r.code = :roleCode and u.status = :status order by lower(u.fullName)")
    List<User> findByRoleAndStatusOrderByName(String roleCode, UserStatus status);
}
