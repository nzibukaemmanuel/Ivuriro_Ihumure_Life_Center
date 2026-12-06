package com.clinic.cms.message.application;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Short messages between signed-in staff. Everything is scoped to the signed-in user: you only ever see messages you
 * sent or received, and only the recipient can mark one as read. Messages are for the team, not for the patient
 * record, so the screen tells people to keep clinical detail in the chart.
 */
@Service
@RequiredArgsConstructor
public class MessageService {

    public static final int MAX_SUBJECT = 150;
    public static final int MAX_BODY = 2000;
    private static final int PAGE = 100;

    /** A message as one of its two people sees it. {@code other} is the person on the other end. */
    public record MessageView(UUID id, UUID otherId, String otherName, String subject, String body, Instant createdAt, boolean read) { }

    /** Somebody who can be written to. */
    public record Person(UUID id, String name, String role) { }

    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public List<MessageView> inbox(UUID me) {
        return jdbc.sql("""
                select m.id, m.sender_id as other_id, u.full_name as other_name, m.subject, m.body, m.created_at, m.read_at
                  from messages m join users u on u.id = m.sender_id
                 where m.recipient_id = :me and m.recipient_hidden_at is null order by m.created_at desc, m.id limit :n
                """).param("me", me).param("n", PAGE).query((rs, i) -> view(rs, true)).list();
    }

    @Transactional(readOnly = true)
    public List<MessageView> sent(UUID me) {
        return jdbc.sql("""
                select m.id, m.recipient_id as other_id, u.full_name as other_name, m.subject, m.body, m.created_at, m.read_at
                  from messages m join users u on u.id = m.recipient_id
                 where m.sender_id = :me and m.sender_hidden_at is null order by m.created_at desc, m.id limit :n
                """).param("me", me).param("n", PAGE).query((rs, i) -> view(rs, false)).list();
    }

    @Transactional(readOnly = true)
    public long unread(UUID me) {
        return jdbc.sql("select count(*) from messages where recipient_id = :me and read_at is null and recipient_hidden_at is null").param("me", me)
                .query(Long.class).single();
    }

    /** Active colleagues, in alphabetical order, excluding the caller. */
    @Transactional(readOnly = true)
    public List<Person> people(UUID me) {
        return jdbc.sql("""
                select u.id, u.full_name, coalesce(min(r.name), '') as role
                  from users u left join user_roles ur on ur.user_id = u.id left join roles r on r.id = ur.role_id
                 where u.status = 'ACTIVE' and u.id <> :me
                 group by u.id, u.full_name order by u.full_name, u.id
                """).param("me", me)
                .query((rs, i) -> new Person(rs.getObject("id", UUID.class), rs.getString("full_name"), rs.getString("role"))).list();
    }

    @Transactional
    public MessageView send(UUID me, UUID recipientId, String subject, String body) {
        List<FieldViolation> bad = new ArrayList<>();
        String s = subject == null ? "" : subject.strip();
        String b = body == null ? "" : body.strip();
        if (recipientId == null) {
            bad.add(new FieldViolation("recipientId", "Choose who to send this to"));
        }
        if (s.isEmpty()) {
            bad.add(new FieldViolation("subject", "This is required"));
        } else if (s.length() > MAX_SUBJECT) {
            bad.add(new FieldViolation("subject", "At most " + MAX_SUBJECT + " characters"));
        }
        if (b.isEmpty()) {
            bad.add(new FieldViolation("body", "This is required"));
        } else if (b.length() > MAX_BODY) {
            bad.add(new FieldViolation("body", "At most " + MAX_BODY + " characters"));
        }
        if (recipientId != null && recipientId.equals(me)) {
            bad.add(new FieldViolation("recipientId", "You cannot send a message to yourself"));
        }
        if (!bad.isEmpty()) {
            throw new FieldValidationException(bad);
        }
        String name = jdbc.sql("select full_name from users where id = :id and status = 'ACTIVE'").param("id", recipientId)
                .query(String.class).optional()
                .orElseThrow(() -> new FieldValidationException(List.of(new FieldViolation("recipientId", "That person cannot receive messages"))));
        UUID id = UUID.randomUUID();
        jdbc.sql("insert into messages (id, sender_id, recipient_id, subject, body) values (:id, :s, :r, :subj, :body)")
                .param("id", id).param("s", me).param("r", recipientId).param("subj", s).param("body", b).update();
        events.publishEvent(new MessageEvent.Sent(id, me, recipientId));
        return new MessageView(id, recipientId, name, s, b, Instant.now(), false);
    }

    /** Marks a received message as read. Messages you sent, or that belong to others, are "not found". */
    @Transactional
    public void markRead(UUID me, UUID id) {
        int changed = jdbc.sql("update messages set read_at = coalesce(read_at, now()) where id = :id and recipient_id = :me and recipient_hidden_at is null")
                .param("id", id).param("me", me).update();
        if (changed == 0) {
            throw new NotFoundException("Message not found");
        }
    }

    /**
     * Removes a message from the caller's own list (inbox if they received it, Sent if they sent it). The other
     * person keeps their copy; once both have removed it the row is deleted. Someone else's message is "not found".
     */
    @Transactional
    public void remove(UUID me, UUID id) {
        int changed = jdbc.sql("""
                update messages set
                    recipient_hidden_at = case when recipient_id = :me then coalesce(recipient_hidden_at, now()) else recipient_hidden_at end,
                    read_at = case when recipient_id = :me then coalesce(read_at, now()) else read_at end,
                    sender_hidden_at = case when sender_id = :me then coalesce(sender_hidden_at, now()) else sender_hidden_at end
                 where id = :id and (recipient_id = :me or sender_id = :me)
                """).param("id", id).param("me", me).update();
        if (changed == 0) {
            throw new NotFoundException("Message not found");
        }
        jdbc.sql("delete from messages where id = :id and sender_hidden_at is not null and recipient_hidden_at is not null").param("id", id).update();
    }

    private static MessageView view(java.sql.ResultSet rs, boolean received) throws java.sql.SQLException {
        return new MessageView(rs.getObject("id", UUID.class), rs.getObject("other_id", UUID.class), rs.getString("other_name"),
                rs.getString("subject"), rs.getString("body"), rs.getTimestamp("created_at").toInstant(),
                !received || rs.getTimestamp("read_at") != null);
    }
}
