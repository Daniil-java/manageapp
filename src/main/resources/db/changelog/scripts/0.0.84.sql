--liquibase formatted sql
--changeset DanielK:88

-- «День без еды»: пользователь сам отметил, что не ел. В отчётах такой день — 0 ккал,
-- а день просто без записей в средние не входит. Есть блюда за день — отметка не действует
CREATE TABLE IF NOT EXISTS fasting_days
(
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT                   NOT NULL,
    day        DATE                     NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_fasting_days_user_day UNIQUE (user_id, day)
);
