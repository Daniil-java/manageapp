package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.fasting.telegram.FastingDayCalorieUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.settings.telegram.CalorieRemindersSettingsHandler;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Вчера не было ни одной записи о еде (последнее блюдо — позавчера): днём одно мягкое сообщение —
 * «ничего страшного, запиши сегодня хотя бы одно». Пропуск дня — момент, когда бросают чаще всего:
 * кажется, что «всё равно уже сбился». Одно за пропуск (с последнего блюда).
 */
@Component
@Order(6)
@RequiredArgsConstructor
public class ComebackDayReminder implements RetentionReminder {
    static final int FROM_HOUR = 12;
    static final int TO_HOUR = 15;

    private final CalorieTelegramBot calorieTelegramBot;
    private final CalorieTexts texts;
    private final ReminderService reminderService;
    private final CalorieRemindersSettingsHandler remindersSettings;

    @Override
    public ReminderType getType() {
        return ReminderType.COMEBACK_DAY;
    }

    @Override
    public boolean isDue(RetentionContext context) {
        return context.isHourBetween(FROM_HOUR, TO_HOUR)
                && context.getToday().minusDays(2).equals(context.getLastDishDay())
                && !context.isYesterdayFasting()
                && !reminderService.hasSent(context.getUserId(), getType(), context.getLastDish());
    }

    @Override
    public void send(RetentionContext context) {
        calorieTelegramBot.sendReturnedMessage(context.getChatId(),
                texts.get(context.getUserId(), BotTextKeys.REMINDER_COMEBACK_DAY),
                TelegramKeyboard.builder()
                        .row(TelegramKeyboard.button(texts.get(context.getUserId(), BotTextKeys.FASTING_BUTTON_YESTERDAY),
                                FastingDayCalorieUpdateHandler.buildMarkData(context.getToday().minusDays(1))))
                        .row(remindersSettings.buildMuteButton(context.getUserId())).build(), null);
    }
}
