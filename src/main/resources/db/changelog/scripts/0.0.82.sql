--liquibase formatted sql
--changeset DanielK:86

-- ════════════════════════════════════════════════════════
--  CHANNEL POSTER: КОНВЕЙЕР РОЛИКОВ
--  Тема → выбор админа → черновик сценария → финальный сценарий → готовый ролик → ссылки на публикации.
--  Сами видеофайлы на сервер не попадают: только тексты, статусы и ссылки.
-- ════════════════════════════════════════════════════════

-- Для чего источник: POST — посты канала (как раньше), VIDEO — истории для роликов
ALTER TABLE channel_content_source
    ADD COLUMN IF NOT EXISTS purpose VARCHAR(10) NOT NULL DEFAULT 'POST',
    ADD COLUMN IF NOT EXISTS archive_page INTEGER;           -- следующая страница архива ленты, NULL — архива нет

CREATE TABLE IF NOT EXISTS channel_video_project (
    id             BIGSERIAL PRIMARY KEY,
    source_id      BIGINT REFERENCES channel_content_source (id) ON DELETE SET NULL,  -- NULL — идея ИИ или своя тема
    source_name    TEXT,
    external_id    TEXT        NOT NULL UNIQUE,     -- guid / ссылка / wiki:Статья / own:uuid — для дедупликации
    url            TEXT,
    title          TEXT        NOT NULL,            -- заголовок как в источнике
    summary        TEXT,
    content        TEXT,                            -- текст источника, по нему пишется сценарий
    status         VARCHAR(20) NOT NULL,            -- VideoProject.Status
    score          INTEGER,                         -- 0–10: насколько история годится для ролика
    headline       TEXT,                            -- тема по-русски, как её видит админ
    pitch          TEXT,                            -- о чём ролик, 2–3 предложения
    reason         TEXT,
    in_focus       BOOLEAN,                         -- про главную тему канала (channel_video_rule FOCUS)
    suggest_after  TIMESTAMP WITH TIME ZONE,        -- «Потом»: до этого времени тему не предлагаем
    draft          JSONB,                           -- черновик сценария от ИИ (VideoCard)
    final_card     JSONB,                           -- доведённый сценарий (VideoCard)
    own_script     BOOLEAN     NOT NULL DEFAULT FALSE, -- текст в content написал админ, слова не меняем
    note           TEXT,                            -- что админ попросил поправить
    draft_attempts INTEGER     NOT NULL DEFAULT 0,
    last_error     TEXT,
    created        TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated        TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_video_project_status ON channel_video_project (status);

-- Где вышел ролик: одна публикация на аккаунт
CREATE TABLE IF NOT EXISTS channel_video_link (
    id         BIGSERIAL PRIMARY KEY,
    project_id BIGINT      NOT NULL REFERENCES channel_video_project (id) ON DELETE CASCADE,
    platform   VARCHAR(20) NOT NULL,
    lang       VARCHAR(5)  NOT NULL,
    account    TEXT        NOT NULL,
    url        TEXT        NOT NULL,
    created    TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_video_link UNIQUE (project_id, platform, account)
);

-- Ключи к /video/**: по одному на программу (Пульт, Claude). Храним только SHA-256
CREATE TABLE IF NOT EXISTS channel_video_api_token (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(40) NOT NULL UNIQUE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created    TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

-- О чём ролики (FOCUS, одна запись) и о чём не надо (BAN) — /video rules
CREATE TABLE IF NOT EXISTS channel_video_rule (
    id      BIGSERIAL PRIMARY KEY,
    kind    VARCHAR(10) NOT NULL,
    text    TEXT        NOT NULL,
    created TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

INSERT INTO channel_video_rule (kind, text)
VALUES ('FOCUS', 'еда и напитки: люди и случаи из истории — повара, изобретатели продуктов, основатели сетей и брендов, скандалы, провалы и случайные открытия');

-- Источники историй. Важны не новости, а архивы: archive_page — какую страницу читать следующей
INSERT INTO channel_content_source (type, name, address, max_items, purpose, archive_page)
VALUES ('RSS', 'Today I Found Out · Food', 'https://www.todayifoundout.com/index.php/tag/food/feed/', 10, 'VIDEO', 2),
       ('RSS', 'All That''s Interesting · Food', 'https://allthatsinteresting.com/tag/food/feed', 100, 'VIDEO', NULL),
       ('RSS', 'JSTOR Daily · Food', 'https://daily.jstor.org/tag/food/feed/', 10, 'VIDEO', 2),
       ('RSS', 'JSTOR Daily · Alcohol', 'https://daily.jstor.org/tag/alcohol/feed/', 10, 'VIDEO', 2),
       ('RSS', 'JSTOR Daily · Restaurants', 'https://daily.jstor.org/tag/restaurants/feed/', 10, 'VIDEO', 2),
       ('RSS', 'JSTOR Daily · Cooking', 'https://daily.jstor.org/tag/cooking/feed/', 10, 'VIDEO', NULL),
       ('RSS', 'Gastropod', 'https://gastropod.com/feed/', 10, 'VIDEO', NULL),
       ('RSS', 'Damn Interesting', 'https://www.damninteresting.com/feed/', 10, 'VIDEO', 2),
       ('RSS', 'Today I Found Out', 'https://www.todayifoundout.com/index.php/feed/', 10, 'VIDEO', 2),
       ('RSS', '99% Invisible', 'https://99percentinvisible.org/feed/', 10, 'VIDEO', 2),
       ('RSS', 'Smithsonian · History', 'https://www.smithsonianmag.com/rss/history/', 20, 'VIDEO', NULL)
ON CONFLICT (type, address) DO NOTHING;
