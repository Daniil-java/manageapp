package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.fasting.telegram.FastingDayCalorieUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.settings.telegram.CalorieRemindersSettingsHandler;
import com.kuklin.manageapp.bots.caloriebot.report.dto.StreakDto;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Серия под угрозой: вечером серия от {@link #MIN_STREAK} дней, а сегодня ни еды, ни воды. Серия уже видна
 * на экране «Сегодня» и под первым блюдом дня — человеку есть что терять. Вода тоже спасает серию — так
 * и пишем: в день без еды (голодание) достаточно воды или кнопки «День без еды». Не чаще раза в день.
 */
@Component
@Order(4)
@RequiredArgsConstructor
public class StreakAtRiskReminder implements RetentionReminder {
    static final int FROM_HOUR = 19;
    static final int TO_HOUR = 22;
    static final int MIN_STREAK = 2;

    private final CalorieTelegramBot calorieTelegramBot;
    private final CalorieTexts texts;
    private final ReminderService reminderService;
    private final CalorieRemindersSettingsHandler remindersSettings;

    @Override
    public ReminderType getType() {
        return ReminderType.STREAK_AT_RISK;
    }

    @Override
    public boolean isDue(RetentionContext context) {
        if (!context.isHourBetween(FROM_HOUR, TO_HOUR) || !context.getTodayDishes().isEmpty()) {
            return false;
        }
        StreakDto streak = context.getStreak();
        return streak.current() >= MIN_STREAK
                && !streak.todayLogged()
                && !reminderService.hasSent(context.getUserId(), getType(), context.getStartOfToday());
    }

    @Override
    public void send(RetentionContext context) {
        calorieTelegramBot.sendReturnedMessage(context.getChatId(),
                texts.get(context.getUserId(), BotTextKeys.REMINDER_STREAK_AT_RISK, context.getStreak().current()),
                TelegramKeyboard.builder()
                        .row(TelegramKeyboard.button(texts.get(context.getUserId(), BotTextKeys.BUTTON_FASTING),
                                FastingDayCalorieUpdateHandler.buildMarkData(context.getToday())))
                        .row(remindersSettings.buildMuteButton(context.getUserId())).build(), null);
    }
}
