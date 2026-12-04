-- Phase 11a: staff-to-staff messages. One row per message; the sender and the recipient each see it.

CREATE TABLE messages (
    id           UUID PRIMARY KEY,
    sender_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    recipient_id UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    subject      VARCHAR(150) NOT NULL,
    body         VARCHAR(2000) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    read_at      TIMESTAMPTZ,
    CONSTRAINT messages_not_to_self CHECK (sender_id <> recipient_id)
);

CREATE INDEX idx_messages_recipient ON messages (recipient_id, created_at DESC);
CREATE INDEX idx_messages_sender ON messages (sender_id, created_at DESC);
CREATE INDEX idx_messages_unread ON messages (recipient_id) WHERE read_at IS NULL;
