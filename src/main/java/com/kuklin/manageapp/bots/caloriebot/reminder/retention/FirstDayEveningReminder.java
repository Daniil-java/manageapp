package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfileService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.settings.telegram.CalorieRemindersSettingsHandler;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Вечер дня первого блюда, записано меньше {@link #FULL_DAY_DISHES} блюд: «первый день: 1 приём пищи, 450 из 2000 ккал —
 * запиши ужин». У новичка должна быть цель на вечер, а не голая цифра в итогах дня. Окно — до итогов дня (21:00
 * по умолчанию), чтобы ужин успел в них попасть. Один раз за всё время.
 */
@Component
@Order(2)
@RequiredArgsConstructor
public class FirstDayEveningReminder implements RetentionReminder {
    static final int FROM_HOUR = 18;
    static final int TO_HOUR = 21;
    static final int FULL_DAY_DISHES = 3;

    private final CalorieTelegramBot calorieTelegramBot;
    private final CalorieTexts texts;
    private final UserNutritionProfileService userNutritionProfileService;
    private final ReminderService reminderService;
    private final CalorieRemindersSettingsHandler remindersSettings;

    @Override
    public ReminderType getType() {
        return ReminderType.FIRST_DAY_EVENING;
    }

    @Override
    public boolean isDue(RetentionContext context) {
        return context.isHourBetween(FROM_HOUR, TO_HOUR)
                && context.getToday().equals(context.getFirstDishDay())
                && !context.getTodayDishes().isEmpty()
                && context.getTodayDishes().size() < FULL_DAY_DISHES
                && !reminderService.hasSent(context.getUserId(), getType(), Instant.EPOCH);
    }

    @Override
    public void send(RetentionContext context) {
        Long userId = context.getUserId();
        int dishes = context.getTodayDishes().size();
        String calories = String.valueOf(context.getTodayDishes().stream()
                .map(Dish::getCalories).mapToInt(c -> c == null ? 0 : c).sum());
        UserNutritionProfile profile = userNutritionProfileService.getOrCreateProfile(userId);
        String text = userNutritionProfileService.checkTargetCalculateParams(profile)
                ? texts.get(userId, BotTextKeys.REMINDER_FIRST_DAY_EVENING_NORM, dishes, calories,
                        String.valueOf(profile.getCaloriesNormPerDay()))
                : texts.get(userId, BotTextKeys.REMINDER_FIRST_DAY_EVENING, dishes, calories);
        calorieTelegramBot.sendReturnedMessage(context.getChatId(), text,
                TelegramKeyboard.builder().row(remindersSettings.buildMuteButton(context.getUserId())).build(), null);
    }
}
