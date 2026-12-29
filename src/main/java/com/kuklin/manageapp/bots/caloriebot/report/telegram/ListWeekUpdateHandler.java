package com.kuklin.manageapp.bots.caloriebot.report.telegram;

import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfileService;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieMenuButtons;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieBotUpdateHandler;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.telegram.Command;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class ListWeekUpdateHandler implements CalorieBotUpdateHandler {
    private final CalorieTelegramBot calorieTelegramBot;
    private final DishService dishService;
    private final UserNutritionProfileService userNutritionProfileService;
    private final CalorieMenuButtons menuButtons;
    private final WeekTexts weekTexts;
    private final FastingDayService fastingDayService;

    @Override
    public void handle(Update update, TelegramUser telegramUser) {
        List<Dish> dishes = dishService.getWeekDishes(telegramUser.getAppUserId());
        // Те же дни, что у getWeekDishes: сегодня и семь дней до него
        LocalDate today = fastingDayService.getUserToday(telegramUser.getAppUserId());
        Set<LocalDate> fastingDays = fastingDayService.findMarkedDays(telegramUser.getAppUserId(), today.minusDays(7), today);
        UserNutritionProfile profile = userNutritionProfileService.getOrCreateProfile(telegramUser.getAppUserId());
        calorieTelegramBot.sendReturnedMessage(
                update.getMessage().getChatId(),
                weekTexts.buildWeekReportText(dishes, fastingDays, profile, telegramUser.getAppUserId()),
                menuButtons.buildKeyboard(telegramUser.getAppUserId()),
                null
        );
    }

    @Override
    public String getHandlerListName() {
        return Command.CALORIE_WEEK_LIST.getCommandText();
    }
}
