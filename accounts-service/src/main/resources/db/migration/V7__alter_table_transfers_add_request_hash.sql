ALTER TABLE transfers
    MODIFY COLUMN idempotency_key VARCHAR(36) NULL,
    ADD COLUMN request_hash CHAR(64) NULL AFTER idempotency_key,
    ADD CONSTRAINT ck_transfers_idempotency_key_and_hash
        CHECK ((idempotency_key IS NULL AND request_hash IS NULL)
            OR (idempotency_key IS NOT NULL AND request_hash IS NOT NULL));