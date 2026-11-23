CREATE TABLE checkout_sessions (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    last_activity_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP,
    CONSTRAINT uk_checkout_sessions_order UNIQUE (order_id),
    CONSTRAINT fk_checkout_sessions_order FOREIGN KEY (order_id) REFERENCES orders(id)
);

CREATE UNIQUE INDEX ux_checkout_sessions_active_user
    ON checkout_sessions (user_id)
    WHERE status = 'ACTIVE';

CREATE INDEX idx_checkout_sessions_status_expires
    ON checkout_sessions (status, expires_at);

ALTER TABLE checkout_sessions
    ADD CONSTRAINT ck_checkout_sessions_status
    CHECK (status IN ('ACTIVE', 'COMPLETED', 'ABANDONED', 'EXPIRED'));

