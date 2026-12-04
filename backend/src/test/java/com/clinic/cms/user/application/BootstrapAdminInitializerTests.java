package com.clinic.cms.user.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class BootstrapAdminInitializerTests {

    @Autowired UserService service;
    @Autowired UserRepository users;

    private BootstrapAdminInitializer initializer(String email, String password) {
        return new BootstrapAdminInitializer(service, users, email, password, "Dr. Test Admin");
    }

    @Test
    void createsAdministratorOnEmptyDatabase() {
        users.deleteAll();
        assertThat(initializer("root@clinic.test", "correct horse battery staple").bootstrap()).isTrue();

        User admin = users.findByEmail("root@clinic.test").orElseThrow();
        assertThat(admin.getRoles()).extracting(Role::getCode).containsExactly("ADMINISTRATOR");
        assertThat(admin.isMustChangePassword()).isTrue();
    }

    @Test
    void doesNothingWhenUsersAlreadyExist() {
        users.deleteAll();
        initializer("root@clinic.test", "correct horse battery staple").bootstrap();
        assertThat(initializer("other@clinic.test", "correct horse battery staple").bootstrap()).isFalse();
        assertThat(users.count()).isEqualTo(1);
    }

    @Test
    void doesNothingWhenNotConfigured() {
        users.deleteAll();
        assertThat(initializer("", "").bootstrap()).isFalse();
        assertThat(users.count()).isZero();
    }
}
