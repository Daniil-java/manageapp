package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.dish.telegram.RepeatDishCalorieUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.settings.telegram.CalorieRemindersSettingsHandler;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * «Второй день»: утро после дня первого блюда, сегодня ещё пусто. Что было вчера и кнопки «🔁 Как вчера: …»
 * (первые {@link #MAX_BUTTONS} блюда вчерашнего дня) — запись в одно нажатие. Второй день решает, будет ли
 * привычка; самый частый ответ «ем то же, что вчера» не должен требовать фото. Один раз за всё время.
 */
@Component
@Order(1)
@RequiredArgsConstructor
public class SecondDayReminder implements RetentionReminder {
    static final int FROM_HOUR = 9;
    static final int TO_HOUR = 12;
    static final int MAX_BUTTONS = 2;
    static final int MAX_NAME_LENGTH = 28;

    private final CalorieTelegramBot calorieTelegramBot;
    private final CalorieTexts texts;
    private final RepeatDishCalorieUpdateHandler repeatDishHandler;
    private final ReminderService reminderService;
    private final CalorieRemindersSettingsHandler remindersSettings;

    @Override
    public ReminderType getType() {
        return ReminderType.SECOND_DAY;
    }

    @Override
    public boolean isDue(RetentionContext context) {
        return context.isHourBetween(FROM_HOUR, TO_HOUR)
                && context.getToday().minusDays(1).equals(context.getFirstDishDay())
                && context.getTodayDishes().isEmpty()
                && !context.getYesterdayDishes().isEmpty()
                && !reminderService.hasSent(context.getUserId(), getType(), Instant.EPOCH);
    }

    @Override
    public void send(RetentionContext context) {
        Long userId = context.getUserId();
        List<Dish> yesterday = context.getYesterdayDishes().stream()
                .sorted(Comparator.comparing(Dish::getCreated, Comparator.nullsLast(Comparator.<Instant>naturalOrder())))
                .toList();
        int calories = yesterday.stream().mapToInt(d -> d.getCalories() == null ? 0 : d.getCalories()).sum();
        String text = texts.get(userId, BotTextKeys.REMINDER_SECOND_DAY, yesterday.size(), String.valueOf(calories))
                + "\n\n" + texts.get(userId, BotTextKeys.REMINDER_SECOND_DAY_SAME);
        calorieTelegramBot.sendReturnedMessage(context.getChatId(), text, buildKeyboard(userId, yesterday), null);
    }

    private InlineKeyboardMarkup buildKeyboard(Long userId, List<Dish> yesterday) {
        TelegramKeyboard.TelegramKeyboardBuilder builder = TelegramKeyboard.builder();
        yesterday.stream().limit(MAX_BUTTONS).forEach(dish -> builder.row(TelegramKeyboard.button(
                texts.get(userId, BotTextKeys.REMINDER_SECOND_DAY_BUTTON, getShortName(dish.getName())),
                repeatDishHandler.buildRepeatCallback(dish.getId()))));
        return builder.row(remindersSettings.buildMuteButton(userId)).build();
    }

    static String getShortName(String name) {
        if (name == null) return "";
        return name.length() <= MAX_NAME_LENGTH ? name : name.substring(0, MAX_NAME_LENGTH - 1) + "…";
    }
}
