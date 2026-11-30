package com.kuklin.manageapp.bots.caloriebot.reminder;

/**
 * Какое напоминание ушло пользователю — для журнала (calorie_reminder_log) и статистики в /utmstats.
 * Хранится строкой (name()): переименование константы ломает старые записи.
 */
public enum ReminderType {
    /** Новичок без блюд, первый пинок — через 3 ч после прихода. */
    FIRST_DISH_FIRST,
    /** Новичок без блюд, второй пинок — на следующий день в обед. */
    FIRST_DISH_SECOND,
    /** «Давно не было записей о еде» — по интервалу из настроек. */
    MEAL
}
