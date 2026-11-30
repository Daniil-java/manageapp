package com.kuklin.manageapp.bots.caloriebot.dish.telegram;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.report.telegram.StreakTexts;
import com.kuklin.manageapp.common.entities.TelegramUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RepeatDishCalorieUpdateHandlerTest {

    private static final Long USER_ID = 7L;
    private static final Long CHAT_ID = 700L;

    private final CalorieTelegramBot bot = mock(CalorieTelegramBot.class);
    private final DishService dishService = mock(DishService.class);
    private final DishTexts dishTexts = mock(DishTexts.class);
    private final DishKeyboards dishKeyboards = mock(DishKeyboards.class);
    private final StreakTexts streakTexts = mock(StreakTexts.class);
    private final CalorieTexts texts = mock(CalorieTexts.class);
    private final RepeatDishCalorieUpdateHandler handler =
            new RepeatDishCalorieUpdateHandler(bot, dishService, dishTexts, dishKeyboards, streakTexts, texts);
    private final TelegramUser user = new TelegramUser().setAppUserId(USER_ID);

    @BeforeEach
    void setUp() {
        when(dishTexts.buildDishCardText(any(), eq(USER_ID))).thenReturn("card");
        when(texts.get(eq(USER_ID), anyString())).thenAnswer(inv -> inv.getArgument(1));
    }

    private static Update callback(String data) {
        Message message = mock(Message.class);
        when(message.getChatId()).thenReturn(CHAT_ID);
        when(message.getMessageId()).thenReturn(55);
        CallbackQuery query = new CallbackQuery();
        query.setData(data);
        query.setMessage(message);
        Update update = new Update();
        update.setCallbackQuery(query);
        return update;
    }

    @Test
    void callbackCarriesDishId() {
        assertThat(handler.buildRepeatCallback(42L)).isEqualTo("/repeatdish 42");
    }

    @Test
    void repeatsDishRemovesButtonsAndShowsCardWithStreak() {
        Dish copy = new Dish().setId(43L);
        when(dishService.repeatDishOrNull(USER_ID, 42L)).thenReturn(copy);
        when(streakTexts.buildNewDishLineOrNull(USER_ID, 1)).thenReturn("streak");

        handler.handle(callback("/repeatdish 42"), user);

        verify(bot).sendEditMessageReplyMarkupNull(CHAT_ID, 55);
        verify(bot).sendReturnedMessage(eq(CHAT_ID), eq("card\n\nstreak"), any(), isNull());
    }

    @Test
    void foreignOrMissingDishReportsFailureAndKeepsButtons() {
        handler.handle(callback("/repeatdish 42"), user);

        verify(bot).sendReturnedMessage(CHAT_ID, BotTextKeys.DISH_REPEAT_FAILED);
        verify(bot, never()).sendEditMessageReplyMarkupNull(any(), any());
    }

    @Test
    void brokenCallbackReportsFailure() {
        handler.handle(callback("/repeatdish abc"), user);

        verify(dishService, never()).repeatDishOrNull(any(), any());
        verify(bot).sendReturnedMessage(CHAT_ID, BotTextKeys.DISH_REPEAT_FAILED);
    }
}
