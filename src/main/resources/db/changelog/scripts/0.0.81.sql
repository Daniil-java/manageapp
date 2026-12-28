--liquibase formatted sql

--changeset DanielK:85

-- Калорийный бот: выключатель мотивирующих напоминаний (первые дни, серия, возврат, пинки новичку).
-- Напоминания новые — включены всем, в том числе тем, кто пришёл раньше. Кто выключил все напоминания
-- общим выключателем (reminders_enabled), их тоже не получит
ALTER TABLE user_settings ADD COLUMN IF NOT EXISTS retention_reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE;
