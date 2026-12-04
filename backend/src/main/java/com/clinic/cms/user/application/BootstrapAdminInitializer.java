package com.clinic.cms.user.application;

import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the first administrator on an empty database so the system is not locked out
 * from the start. Does nothing once any user exists. Logs never contain the email or password.
 */
@Slf4j
@Component
class BootstrapAdminInitializer implements ApplicationRunner {

    private final UserService userService;
    private final UserRepository users;
    private final String email;
    private final String password;
    private final String fullName;

    BootstrapAdminInitializer(UserService userService, UserRepository users,
                              @Value("${cms.bootstrap-admin.email:}") String email,
                              @Value("${cms.bootstrap-admin.password:}") String password,
                              @Value("${cms.bootstrap-admin.full-name:System Administrator}") String fullName) {
        this.userService = userService;
        this.users = users;
        this.email = email;
        this.password = password;
        this.fullName = fullName.isBlank() ? "System Administrator" : fullName.trim();
    }

    @Override
    public void run(ApplicationArguments args) {
        bootstrap();
    }

    /** @return true if an administrator was created */
    boolean bootstrap() {
        if (users.count() > 0) {
            return false;
        }
        if (email.isBlank() || password.isBlank()) {
            log.warn("No users exist and no bootstrap administrator is configured "
                    + "(set CMS_BOOTSTRAP_ADMIN_EMAIL and CMS_BOOTSTRAP_ADMIN_PASSWORD)");
            return false;
        }
        userService.createUser(new CreateUserCommand(email, fullName, password,
                Set.of("ADMINISTRATOR"), null));
        log.info("Bootstrap administrator created; password change is required at first login");
        return true;
    }
}
