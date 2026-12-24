--liquibase formatted sql

--changeset DanielK:84

-- Калорийный бот: журнал напоминаний — кому, какое, когда ушло и записал ли пользователь блюдо в течение 3 ч.
-- По нему общие правила (не больше одного в день новичку, молчать после трёх без ответа) и статистика в /utmstats
CREATE TABLE IF NOT EXISTS calorie_reminder_log (
    id       BIGSERIAL PRIMARY KEY,
    user_id  BIGINT      NOT NULL,
    type     VARCHAR(50) NOT NULL,
    sent_at  TIMESTAMP   NOT NULL,
    acted_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_calorie_reminder_log_user_sent ON calorie_reminder_log (user_id, sent_at);
CREATE INDEX IF NOT EXISTS idx_calorie_reminder_log_sent ON calorie_reminder_log (sent_at);
