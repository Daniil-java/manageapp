package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;

/**
 * Одно напоминание, зовущее вернуться: само решает, пора ли (своё окно часов, свои условия, «уже слали»),
 * и само собирает сообщение. Можно ли сейчас писать человеку вообще (тихие часы, одно в день новичку,
 * три без ответа) — решает не оно, а ReminderService в RetentionReminderSchedulerProcessor.
 * Порядок бинов (@Order) — приоритет: за прогон уходит первое подошедшее.
 */
public interface RetentionReminder {

    ReminderType getType();

    /** Пора ли отправить это напоминание сейчас. */
    boolean isDue(RetentionContext context);

    /** Отправить. Запись в журнал делает шедулер. */
    void send(RetentionContext context);
}
