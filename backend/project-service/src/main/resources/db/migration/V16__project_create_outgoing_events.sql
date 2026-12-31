-- Project module: events for the notification service (notifications, audit log). An event is stored in the transaction of the
-- change it is about and deleted once it has arrived, so the table is normally empty.
CREATE TABLE outgoing_events (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    -- By this the receiver recognises an event that is sent again.
    event_id        CHAR(36)     NOT NULL,
    kind            VARCHAR(20)  NOT NULL,
    payload         TEXT         NOT NULL,
    request_id      VARCHAR(64)  NULL,
    created_at      DATETIME(6)  NOT NULL,
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6)  NOT NULL,
    -- Set when the service gave up on the event, after days of trying.
    failed_at       DATETIME(6)  NULL,
    last_error      VARCHAR(200) NULL,
    CONSTRAINT pk_outgoing_events PRIMARY KEY (id),
    CONSTRAINT uk_outgoing_events_event UNIQUE (event_id),
    CONSTRAINT ck_outgoing_events_kind CHECK (kind IN ('TASK', 'MEMBERSHIP', 'AUDIT'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_outgoing_events_due ON outgoing_events (failed_at, next_attempt_at);
