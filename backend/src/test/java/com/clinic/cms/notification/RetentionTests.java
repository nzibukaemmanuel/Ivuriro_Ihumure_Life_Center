package com.clinic.cms.notification;

import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.message.application.MessageRetention;
import com.clinic.cms.notification.application.NotificationRetention;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class RetentionTests {

    @Autowired JdbcClient jdbc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired NotificationRetention notifications;
    @Autowired MessageRetention messages;

    @AfterEach
    void cleanUp() {
        jdbc.sql("delete from messages").update();
        tokens.deleteAll();
        users.deleteAll();
    }

    private void note(UUID user, int ageDays, boolean read) {
        jdbc.sql("insert into notifications (id, user_id, kind, title, created_at, read_at) values (:id, :u, 'X', 'T', now() - make_interval(days => :a), :r)")
                .param("id", UUID.randomUUID()).param("u", user).param("a", ageDays)
                .param("r", read ? java.sql.Timestamp.from(java.time.Instant.now()) : null).update();
    }

    @Test
    void oldReadNotificationsGoUnreadOnesStayTwiceAsLong() {
        UUID u = activeUser(userService, "ret@clinic.test", "NURSE").getId();
        note(u, 100, true);   // read and older than 90 days: removed
        note(u, 10, true);    // read but recent: kept
        note(u, 100, false);  // unread, older than 90 but not 180: kept
        note(u, 200, false);  // unread and older than 180: removed
        assertThat(notifications.purge(90)).isEqualTo(2);
        assertThat(jdbc.sql("select count(*) from notifications where user_id = :u").param("u", u).query(Long.class).single()).isEqualTo(2);
    }

    @Test
    void zeroTurnsItOffForBoth() {
        UUID u = activeUser(userService, "ret2@clinic.test", "NURSE").getId();
        note(u, 500, true);
        assertThat(notifications.purge(0)).isZero();
        assertThat(messages.purge(0)).isZero();
        assertThat(jdbc.sql("select count(*) from notifications where user_id = :u").param("u", u).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void oldMessagesAreRemovedOnlyWhenAskedTo() {
        UUID a = activeUser(userService, "m1@clinic.test", "NURSE").getId();
        UUID b = activeUser(userService, "m2@clinic.test", "DOCTOR").getId();
        for (int age : new int[] {400, 10}) {
            jdbc.sql("insert into messages (id, sender_id, recipient_id, subject, body, created_at) values (:id, :a, :b, 's', 'b', now() - make_interval(days => :age))")
                    .param("id", UUID.randomUUID()).param("a", a).param("b", b).param("age", age).update();
        }
        assertThat(messages.purge(365)).isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from messages").query(Long.class).single()).isEqualTo(1);
    }
}
