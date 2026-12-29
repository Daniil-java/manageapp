package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.settings.telegram.CalorieRemindersSettingsHandler;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Пропал на 4–5 дней: одно сообщение с пользой — дневник на месте (сколько дней с записями), рекорд серии
 * и «начнём новую». Без упрёков: вернуть, а не пристыдить. Одно за пропуск (с последнего блюда), дальше —
 * тишина: кандидаты шедулера — только записывавшие за последние 6 дней.
 */
@Component
@Order(5)
@RequiredArgsConstructor
public class ComebackLongReminder implements RetentionReminder {
    static final int FROM_HOUR = 12;
    static final int TO_HOUR = 15;
    static final int FROM_DAYS = 4;
    static final int TO_DAYS = 5;
    static final int MIN_BEST_STREAK = 2;

    private final CalorieTelegramBot calorieTelegramBot;
    private final CalorieTexts texts;
    private final DishService dishService;
    private final ReminderService reminderService;
    private final CalorieRemindersSettingsHandler remindersSettings;

    @Override
    public ReminderType getType() {
        return ReminderType.COMEBACK_LONG;
    }

    @Override
    public boolean isDue(RetentionContext context) {
        LocalDate lastDishDay = context.getLastDishDay();
        if (lastDishDay == null || !context.isHourBetween(FROM_HOUR, TO_HOUR)) return false;
        LocalDate today = context.getToday();
        boolean absent = !lastDishDay.isAfter(today.minusDays(FROM_DAYS)) && !lastDishDay.isBefore(today.minusDays(TO_DAYS));
        return absent && !context.isYesterdayFasting() && !reminderService.hasSent(context.getUserId(), getType(), context.getLastDish());
    }

    @Override
    public void send(RetentionContext context) {
        Long userId = context.getUserId();
        int days = dishService.findDishDays(userId, context.getZone()).size();
        int best = context.getStreak().best();
        String text = best >= MIN_BEST_STREAK
                ? texts.get(userId, BotTextKeys.REMINDER_COMEBACK_LONG_BEST, days, best)
                : texts.get(userId, BotTextKeys.REMINDER_COMEBACK_LONG, days);
        calorieTelegramBot.sendReturnedMessage(context.getChatId(), text,
                TelegramKeyboard.builder().row(remindersSettings.buildMuteButton(context.getUserId())).build(), null);
    }
}
