-- Auth module: two-factor sign-in, forgotten passwords, sessions and the history of sign-ins.
-- Codes and links are stored as hashes only.

ALTER TABLE users ADD COLUMN two_factor_enabled BOOLEAN NOT NULL DEFAULT FALSE;

-- ENDED_BY_USER: somebody ended the session from another device.
ALTER TABLE refresh_tokens DROP CHECK ck_refresh_tokens_reason;
ALTER TABLE refresh_tokens ADD CONSTRAINT ck_refresh_tokens_reason CHECK (revoked_reason IS NULL
    OR revoked_reason IN ('ROTATED', 'LOGOUT', 'REUSE_DETECTED', 'ADMIN', 'PASSWORD_CHANGED', 'ENDED_BY_USER'));

-- Attempts to sign in to an existing account. Kept for a limited time, because addresses and devices are personal data.
CREATE TABLE login_activity (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL,
    occurred_at DATETIME(6)  NOT NULL,
    result      VARCHAR(20)  NOT NULL,
    -- refresh_tokens.family_id
    session_id  CHAR(36)     NULL,
    ip_address  VARCHAR(45)  NULL,
    -- As the browser reports it, so not reliable.
    user_agent  VARCHAR(300) NULL,
    -- When and why the session ended, if somebody ended it. A session that just expires has neither.
    ended_at    DATETIME(6)  NULL,
    end_reason  VARCHAR(20)  NULL,
    CONSTRAINT pk_login_activity PRIMARY KEY (id),
    CONSTRAINT uk_login_activity_session UNIQUE (session_id),
    CONSTRAINT fk_login_activity_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    -- CODE_NOT_ENTERED: the password was right, but no code was entered (yet).
    CONSTRAINT ck_login_activity_result CHECK (result IN ('SIGNED_IN', 'WRONG_PASSWORD', 'ACCOUNT_INACTIVE',
        'CODE_NOT_ENTERED', 'WRONG_CODE')),
    CONSTRAINT ck_login_activity_session CHECK ((result = 'SIGNED_IN') = (session_id IS NOT NULL)),
    CONSTRAINT ck_login_activity_ended CHECK ((ended_at IS NULL) = (end_reason IS NULL))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_login_activity_user ON login_activity (user_id, occurred_at);
CREATE INDEX ix_login_activity_occurred ON login_activity (occurred_at);

-- Codes sent by email. A row is deleted when its code was entered.
CREATE TABLE two_factor_codes (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    user_id        BIGINT      NOT NULL,
    purpose        VARCHAR(10) NOT NULL,
    -- SHA-256 of a random value that only the browser waiting for the code has.
    challenge_hash CHAR(64)    NOT NULL,
    -- SHA-256 of that value and the code: without the value, the code cannot be found out by trying all of them.
    code_hash      CHAR(64)    NOT NULL,
    wrong_attempts INT         NOT NULL DEFAULT 0,
    times_sent     INT         NOT NULL DEFAULT 1,
    -- For signing in: the attempt in login_activity.
    sign_in_id     BIGINT      NULL,
    created_at     DATETIME(6) NOT NULL,
    sent_at        DATETIME(6) NOT NULL,
    expires_at     DATETIME(6) NOT NULL,
    CONSTRAINT pk_two_factor_codes PRIMARY KEY (id),
    CONSTRAINT uk_two_factor_codes_challenge UNIQUE (challenge_hash),
    CONSTRAINT fk_two_factor_codes_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_two_factor_codes_sign_in FOREIGN KEY (sign_in_id) REFERENCES login_activity (id) ON DELETE SET NULL,
    CONSTRAINT ck_two_factor_codes_purpose CHECK (purpose IN ('SIGN_IN', 'ENABLE'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_two_factor_codes_user ON two_factor_codes (user_id, created_at);

-- Links to choose a new password. All of a person's rows are deleted when their password changes, so each works once.
CREATE TABLE password_reset_tokens (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    user_id    BIGINT      NOT NULL,
    token_hash CHAR(64)    NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_password_reset_tokens PRIMARY KEY (id),
    CONSTRAINT uk_password_reset_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_password_reset_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
