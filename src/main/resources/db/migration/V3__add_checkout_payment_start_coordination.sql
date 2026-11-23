ALTER TABLE checkout_sessions
    ADD COLUMN payment_start_in_progress BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN payment_start_started_at TIMESTAMP NULL;
