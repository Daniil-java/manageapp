package com.kuklin.manageapp.bots.caloriebot.dish.telegram;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieBotUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.report.telegram.StreakTexts;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.telegram.Command;
import com.kuklin.manageapp.common.telegram.TelegramBot;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;

/**
 * «🔁 Как вчера: …» — записать ещё раз своё блюдо одним нажатием (кнопки в утреннем напоминании «Второй день»).
 * Ответ — обычная карточка блюда с кнопками порций и, если это первая запись дня, серией. Кнопки под
 * напоминанием убираются: второе нажатие записало бы блюдо дважды.
 * <p>
 * callbackData: «/repeatdish &lt;id блюда&gt;». Чужой id — блюдо не найдётся (DishService проверяет владельца).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RepeatDishCalorieUpdateHandler implements CalorieBotUpdateHandler {
    private final CalorieTelegramBot calorieTelegramBot;
    private final DishService dishService;
    private final DishTexts dishTexts;
    private final DishKeyboards dishKeyboards;
    private final StreakTexts streakTexts;
    private final CalorieTexts texts;

    /** callbackData кнопки «Как вчера» для блюда dishId. */
    public String buildRepeatCallback(Long dishId) {
        return Command.CALORIE_REPEAT_DISH.getCommandText() + TelegramBot.DEFAULT_DELIMETER + dishId;
    }

    @Override
    public void handle(Update update, TelegramUser telegramUser) {
        if (!update.hasCallbackQuery()) return;
        CallbackQuery query = update.getCallbackQuery();
        Long chatId = query.getMessage().getChatId();
        Long appUserId = telegramUser.getAppUserId();

        Dish dish = repeatOrNull(appUserId, query.getData());
        if (dish == null) {
            calorieTelegramBot.sendReturnedMessage(chatId, texts.get(appUserId, BotTextKeys.DISH_REPEAT_FAILED));
            return;
        }
        calorieTelegramBot.sendEditMessageReplyMarkupNull(chatId, query.getMessage().getMessageId());
        String card = dishTexts.buildDishCardText(dish, appUserId);
        String streak = streakTexts.buildNewDishLineOrNull(appUserId, 1);
        calorieTelegramBot.sendReturnedMessage(chatId, streak == null ? card : card + "\n\n" + streak,
                dishKeyboards.buildPortionKeyboard(dish, appUserId), null);
    }

    private Dish repeatOrNull(Long appUserId, String data) {
        String[] parts = data.split(TelegramBot.DEFAULT_DELIMETER);
        try {
            return parts.length < 2 ? null : dishService.repeatDishOrNull(appUserId, Long.valueOf(parts[1]));
        } catch (NumberFormatException e) {
            log.warn("Bad repeat dish callback: {}", data);
            return null;
        }
    }

    @Override
    public String getHandlerListName() {
        return Command.CALORIE_REPEAT_DISH.getCommandText();
    }
}
