-- Every price change is kept: what it was, what it became, when and by whom. Rows are only ever added.
CREATE TABLE price_changes (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    price_id   UUID        NOT NULL REFERENCES service_prices (id),
    old_ugx    BIGINT      NOT NULL,
    new_ugx    BIGINT      NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    changed_by UUID REFERENCES users (id)
);
CREATE INDEX idx_price_changes_price ON price_changes (price_id, changed_at DESC);
