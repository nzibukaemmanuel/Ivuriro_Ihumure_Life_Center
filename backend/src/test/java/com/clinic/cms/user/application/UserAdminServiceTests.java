package com.clinic.cms.user.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.common.error.BadRequestException;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.domain.UserStatus;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
@RecordApplicationEvents
class UserAdminServiceTests {

    private static final String PASSWORD = "correct horse battery staple";

    @Autowired UserAdminService admin;
    @Autowired UserRepository users;
    @Autowired ApplicationEvents events;

    private final UUID actor = UUID.randomUUID();

    private UserView create(String email, String name, String role) {
        return admin.create(new CreateUserCommand(email, name, PASSWORD, Set.of(role), null, actor));
    }

    private static String code(Throwable t) {
        return ((BusinessRuleException) t).getCode();
    }

    // ---- create / read ----

    @Test
    void createRecordsWhoCreatedItAndPublishesAnEvent() {
        UserView v = create("new@clinic.test", "New Person", "DOCTOR");

        assertThat(v.roles()).containsExactly("DOCTOR");
        assertThat(v.mustChangePassword()).isTrue();
        assertThat(users.findById(v.id()).orElseThrow().getCreatedBy()).isEqualTo(actor);
        assertThat(events.stream(UserEvent.Created.class)).singleElement()
                .satisfies(e -> assertThat(e.userId()).isEqualTo(v.id()));
    }

    @Test
    void getThrowsNotFoundForUnknownId() {
        assertThatThrownBy(() -> admin.get(UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }

    // ---- search / paging ----

    @Test
    void searchFiltersByTextStatusAndRole() {
        create("alice@clinic.test", "Alice Mutoni", "DOCTOR");
        create("bob@clinic.test", "Bob Kamau", "NURSE");
        UserView carol = create("carol@clinic.test", "Carol Mutoni", "NURSE");
        users.findById(carol.id()).orElseThrow().deactivate();
        PageRequest page = PageRequest.of(0, 20, Sort.by("email"));

        assertThat(admin.search(new UserSearch("mutoni", null, null), page).map(UserView::email))
                .containsExactly("alice@clinic.test", "carol@clinic.test");
        assertThat(admin.search(new UserSearch("BOB@", null, null), page).map(UserView::email))
                .containsExactly("bob@clinic.test");
        assertThat(admin.search(new UserSearch(null, UserStatus.DISABLED, null), page).map(UserView::email))
                .containsExactly("carol@clinic.test");
        assertThat(admin.search(new UserSearch(null, null, "NURSE"), page).map(UserView::email))
                .containsExactly("bob@clinic.test", "carol@clinic.test");
    }

    @Test
    void searchTreatsPercentAndUnderscoreLiterally() {
        create("alice@clinic.test", "Alice", "DOCTOR");
        PageRequest page = PageRequest.of(0, 20);

        assertThat(admin.search(new UserSearch("%", null, null), page)).isEmpty();
        assertThat(admin.search(new UserSearch("_lice", null, null), page)).isEmpty();
    }

    @Test
    void searchPagesAndSorts() {
        for (String n : new String[] {"a", "b", "c", "d", "e"}) {
            create(n + "@clinic.test", "User " + n, "NURSE");
        }

        var second = admin.search(UserSearch.none(), PageRequest.of(1, 2, Sort.by(Sort.Direction.DESC, "email")));

        assertThat(second.getTotalElements()).isEqualTo(5);
        assertThat(second.getTotalPages()).isEqualTo(3);
        assertThat(second.map(UserView::email)).containsExactly("c@clinic.test", "b@clinic.test");
        assertThat(second.getContent()).allSatisfy(u -> assertThat(u.roles()).isNotEmpty());
    }

    @Test
    void searchRejectsSortingByUnapprovedFields() {
        assertThatThrownBy(() -> admin.search(UserSearch.none(), PageRequest.of(0, 5, Sort.by("passwordHash"))))
                .isInstanceOf(BadRequestException.class);
    }

    // ---- update ----

    @Test
    void updateChangesNameAndRoles() {
        UserView v = create("up@clinic.test", "Old Name", "NURSE");

        UserView updated = admin.update(actor, v.id(), "  New Name ", Set.of("DOCTOR", "RECEPTIONIST"));

        assertThat(updated.fullName()).isEqualTo("New Name");
        assertThat(updated.roles()).containsExactly("DOCTOR", "RECEPTIONIST");
        assertThat(events.stream(UserEvent.Updated.class)).hasSize(1);
    }

    @Test
    void updateRejectsEmptyAndUnknownRoles() {
        UserView v = create("r@clinic.test", "R", "NURSE");

        assertThatThrownBy(() -> admin.update(actor, v.id(), "R", Set.of())).satisfies(t -> assertThat(code(t)).isEqualTo("ROLE_REQUIRED"));
        assertThatThrownBy(() -> admin.update(actor, v.id(), "R", Set.of("WIZARD"))).satisfies(t -> assertThat(code(t)).isEqualTo("UNKNOWN_ROLE"));
    }

    @Test
    void administratorCannotChangeTheirOwnRoles() {
        UserView me = create("me@clinic.test", "Me", "ADMINISTRATOR");

        assertThatThrownBy(() -> admin.update(me.id(), me.id(), "Me", Set.of("ADMINISTRATOR", "DOCTOR")))
                .satisfies(t -> assertThat(code(t)).isEqualTo("SELF_ROLE_CHANGE"));
        // Renaming yourself is fine.
        assertThat(admin.update(me.id(), me.id(), "Me Renamed", Set.of("ADMINISTRATOR")).fullName()).isEqualTo("Me Renamed");
    }

    @Test
    void lastAdministratorCannotLoseTheRoleButOneOfTwoCan() {
        UserView only = create("only@clinic.test", "Only Admin", "ADMINISTRATOR");

        assertThatThrownBy(() -> admin.update(actor, only.id(), "Only Admin", Set.of("NURSE")))
                .satisfies(t -> assertThat(code(t)).isEqualTo("LAST_ADMINISTRATOR"));

        create("second@clinic.test", "Second Admin", "ADMINISTRATOR");
        assertThat(admin.update(actor, only.id(), "Only Admin", Set.of("NURSE")).roles()).containsExactly("NURSE");
    }

    // ---- deactivate / activate ----

    @Test
    void deactivateEndsAccessAndPublishesEventOnce() {
        UserView v = create("gone@clinic.test", "Gone", "NURSE");

        assertThat(admin.deactivate(actor, v.id()).status()).isEqualTo("DISABLED");
        assertThat(admin.deactivate(actor, v.id()).status()).isEqualTo("DISABLED"); // idempotent

        assertThat(events.stream(UserEvent.Deactivated.class)).hasSize(1);
        assertThat(users.findById(v.id()).orElseThrow().getUpdatedBy()).isEqualTo(actor);
    }

    @Test
    void cannotDeactivateYourselfOrTheLastAdministrator() {
        UserView only = create("sole@clinic.test", "Sole", "ADMINISTRATOR");

        assertThatThrownBy(() -> admin.deactivate(only.id(), only.id()))
                .satisfies(t -> assertThat(code(t)).isEqualTo("SELF_DEACTIVATION"));
        assertThatThrownBy(() -> admin.deactivate(actor, only.id()))
                .satisfies(t -> assertThat(code(t)).isEqualTo("LAST_ADMINISTRATOR"));

        UserView other = create("other@clinic.test", "Other", "ADMINISTRATOR");
        assertThat(admin.deactivate(actor, other.id()).status()).isEqualTo("DISABLED");
        // Now `only` is the last one again.
        assertThatThrownBy(() -> admin.deactivate(actor, only.id()))
                .satisfies(t -> assertThat(code(t)).isEqualTo("LAST_ADMINISTRATOR"));
    }

    @Test
    void activateRestoresAccountAndClearsLockout() {
        UserView v = create("back@clinic.test", "Back", "NURSE");
        User u = users.findById(v.id()).orElseThrow();
        for (int i = 0; i < User.MAX_FAILED_ATTEMPTS; i++) {
            u.recordFailedLogin(java.time.Instant.now());
        }
        admin.deactivate(actor, v.id());

        UserView back = admin.activate(actor, v.id());

        assertThat(back.status()).isEqualTo("ACTIVE");
        assertThat(back.locked()).isFalse();
        assertThat(events.stream(UserEvent.Activated.class)).hasSize(1);
    }

    // ---- reset password ----

    @Test
    void resetPasswordForcesChangeAndUnlocks() {
        UserView v = create("pw@clinic.test", "Pw", "NURSE");
        User u = users.findById(v.id()).orElseThrow();
        u.changePassword(u.getPasswordHash(), false);
        for (int i = 0; i < User.MAX_FAILED_ATTEMPTS; i++) {
            u.recordFailedLogin(java.time.Instant.now());
        }
        assertThat(u.isLocked(java.time.Instant.now())).isTrue();

        admin.resetPassword(actor, v.id(), "a brand new temporary phrase");

        assertThat(u.isMustChangePassword()).isTrue();
        assertThat(u.isLocked(java.time.Instant.now())).isFalse();
        assertThat(events.stream(UserEvent.PasswordReset.class)).hasSize(1);
    }

    @Test
    void resetPasswordRejectsWeakPasswordsAndSelfReset() {
        UserView v = create("pw2@clinic.test", "Pw2", "NURSE");

        assertThatThrownBy(() -> admin.resetPassword(actor, v.id(), "short"))
                .satisfies(t -> assertThat(code(t)).isEqualTo("WEAK_PASSWORD"));
        assertThatThrownBy(() -> admin.resetPassword(v.id(), v.id(), "a brand new temporary phrase"))
                .satisfies(t -> assertThat(code(t)).isEqualTo("SELF_PASSWORD_RESET"));
    }

    // ---- roles ----

    @Test
    void listRolesShowsPermissions() {
        var roles = admin.listRoles();

        assertThat(roles).extracting(RoleView::code).contains("ADMINISTRATOR", "DOCTOR", "NURSE", "RECEPTIONIST");
        assertThat(roles.stream().filter(r -> r.code().equals("ADMINISTRATOR")).findFirst().orElseThrow().permissions())
                .contains("USER_READ", "USER_WRITE", "ROLE_READ", "AUDIT_READ");
    }
}
