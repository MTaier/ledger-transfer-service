CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(254) NOT NULL,
    hash_password VARCHAR(255) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (id),
    UNIQUE KEY uk_users_email (email)
);

ALTER TABLE accounts
    ADD COLUMN user_id BIGINT NULL AFTER id,
    ADD CONSTRAINT uk_accounts_user UNIQUE (user_id),
    ADD CONSTRAINT fk_accounts_user FOREIGN KEY (user_id) REFERENCES users (id),
    ADD CONSTRAINT ck_accounts_owner
        CHECK ((account_type = 'CUSTOMER' AND user_id IS NOT NULL)
            OR (account_type = 'CASH' AND user_id IS NULL));
