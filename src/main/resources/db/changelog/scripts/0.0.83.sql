--liquibase formatted sql
--changeset DanielK:87

-- Тему сначала оценивают по анонсу, потом по полному тексту: мрачный финал в анонсе не виден
ALTER TABLE channel_video_project
    ADD COLUMN IF NOT EXISTS text_checked BOOLEAN NOT NULL DEFAULT FALSE;

-- Как ролик смотрят. Цифры присылает Пульт, NULL — ещё не присылал
ALTER TABLE channel_video_link
    ADD COLUMN IF NOT EXISTS views    BIGINT,
    ADD COLUMN IF NOT EXISTS likes    BIGINT,
    ADD COLUMN IF NOT EXISTS comments BIGINT,
    ADD COLUMN IF NOT EXISTS stats_at TIMESTAMP WITH TIME ZONE;
