package com.kuklin.manageapp.bots.caloriebot.fasting.telegram;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieMenuButtons;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService.MarkResult;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.I18nProperties;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;

import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FastingDayCalorieUpdateHandlerTest {
    private static final Long USER_ID = 7L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 27);

    private final UserSettingsService settingsService = mock(UserSettingsService.class);
    private final CalorieTexts texts = new CalorieTexts(new I18nProperties(), settingsService);
    private final CalorieTelegramBot bot = mock(CalorieTelegramBot.class);
    private final FastingDayService fastingDayService = mock(FastingDayService.class);
    private final FastingDayCalorieUpdateHandler handler =
            new FastingDayCalorieUpdateHandler(bot, fastingDayService, texts, new CalorieMenuButtons(texts));

    @BeforeEach
    void setUp() {
        when(settingsService.findLanguageCode(USER_ID)).thenReturn("ru");
        when(fastingDayService.getUserToday(USER_ID)).thenReturn(TODAY);
        when(fastingDayService.markDay(eq(USER_ID), any())).thenReturn(MarkResult.MARKED);
    }

    private void press(String data) {
        press(data, null);
    }

    private void press(String data, InlineKeyboardMarkup markup) {
        Message message = new Message();
        message.setReplyMarkup(markup);
        message.setMessageId(5);
        message.setChat(new Chat(700L, "private"));
        CallbackQuery query = new CallbackQuery();
        query.setData(data);
        query.setMessage(message);
        Update update = new Update();
        update.setCallbackQuery(query);
        handler.handle(update, new TelegramUser().setAppUserId(USER_ID));
    }

    private void verifyReply(String textPart, String firstButtonData) {
        verify(bot).sendEditMessage(eq(700L), contains(textPart), eq(5), argThat((InlineKeyboardMarkup k) ->
                k.getKeyboard().get(0).get(0).getCallbackData().equals(firstButtonData)));
    }

    /** Отмечается день из кнопки, а не сегодняшний. */
    @Test
    void marksDayFromButton() {
        press("/fasting s 2026-12-27");

        verify(fastingDayService).markDay(USER_ID, DAY);
        verifyReply("27 декабря", "/fasting u 2026-12-27");
    }

    /** Под отчётом несколько пустых дней: отметили один — кнопка второго остаётся. */
    @Test
    void markFromReportKeepsOtherDays() {
        InlineKeyboardMarkup hint = TelegramKeyboard.builder()
                .row(TelegramKeyboard.button("27.12", FastingDayCalorieUpdateHandler.buildReportMarkData(DAY)))
                .row(TelegramKeyboard.button("26.12", FastingDayCalorieUpdateHandler.buildReportMarkData(DAY.minusDays(1))))
                .build();

        when(fastingDayService.isMarked(USER_ID, DAY)).thenReturn(true);
        press("/fasting r 2026-12-27", hint);

        verify(fastingDayService).markDay(USER_ID, DAY);
        verify(bot).sendEditMessage(eq(700L), contains("собери его заново"), eq(5), argThat((InlineKeyboardMarkup k) ->
                k.getKeyboard().size() == 3
                        && k.getKeyboard().get(0).get(0).getCallbackData().equals("/fasting r 2026-12-26")
                        && k.getKeyboard().get(1).get(0).getCallbackData().equals("/fasting u 2026-12-27")));
    }

    @Test
    void unmarksDayFromButton() {
        press("/fasting u 2026-12-27");

        verify(fastingDayService).unmarkDay(USER_ID, DAY);
        verifyReply("снята", "/fasting s 2026-12-27");
    }

    @Test
    void menuButtonTogglesToday() {
        press("/fasting");
        verify(fastingDayService).markDay(USER_ID, TODAY);

        when(fastingDayService.isMarked(USER_ID, TODAY)).thenReturn(true);
        press("/fasting");
        verify(fastingDayService).unmarkDay(USER_ID, TODAY);
    }

    @Test
    void dayWithDishesKeepsDishes() {
        when(fastingDayService.markDay(USER_ID, DAY)).thenReturn(MarkResult.HAS_DISHES);

        press("/fasting s 2026-12-27");

        verify(bot).sendEditMessage(eq(700L), contains("уже есть записи"), eq(5), any(InlineKeyboardMarkup.class));
    }
}
