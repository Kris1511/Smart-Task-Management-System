-- Notification module: the log of sent emails also has those about accounts (codes, links, warnings). They belong to no
-- notification, and neither their text nor their address is stored. All rows so far are about notifications.
ALTER TABLE email_log
    ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'NOTIFICATION',
    MODIFY COLUMN notification_id BIGINT NULL;

ALTER TABLE email_log ADD CONSTRAINT ck_email_log_kind CHECK (
    kind IN ('NOTIFICATION', 'SIGN_IN_CODE', 'TWO_FACTOR_CODE', 'PASSWORD_RESET', 'PASSWORD_CHANGED', 'TWO_FACTOR_OFF')
    AND (kind = 'NOTIFICATION') = (notification_id IS NOT NULL));
