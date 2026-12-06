-- Each person can remove a message from their own inbox or sent list. The other person still has it; the row is only
-- deleted once both have removed it (or by the retention job, if the clinic turns that on).
ALTER TABLE messages
    ADD COLUMN sender_hidden_at    TIMESTAMPTZ,
    ADD COLUMN recipient_hidden_at TIMESTAMPTZ;

DROP INDEX idx_messages_unread;
CREATE INDEX idx_messages_unread ON messages (recipient_id) WHERE read_at IS NULL AND recipient_hidden_at IS NULL;
