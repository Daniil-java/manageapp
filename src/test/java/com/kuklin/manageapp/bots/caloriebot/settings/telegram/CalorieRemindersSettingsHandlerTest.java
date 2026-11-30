package com.kuklin.manageapp.bots.caloriebot.settings.telegram;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.I18nProperties;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.common.entities.TelegramUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CalorieRemindersSettingsHandlerTest {

    private static final Long USER_ID = 7L;
    private static final Long CHAT_ID = 700L;
    private static final int MESSAGE_ID = 55;

    private final CalorieTelegramBot bot = mock(CalorieTelegramBot.class);
    private final UserSettingsService settingsService = mock(UserSettingsService.class);
    private final CalorieTexts texts = new CalorieTexts(new I18nProperties(), settingsService);
    private final CalorieRemindersSettingsHandler handler =
            new CalorieRemindersSettingsHandler(bot, settingsService, texts, new SettingsTexts(texts));
    private final TelegramUser user = new TelegramUser().setAppUserId(USER_ID);
    private UserSettings settings;

    @BeforeEach
    void setUp() {
        when(settingsService.findLanguageCode(USER_ID)).thenReturn("ru");
        settings = UserSettings.createDefaultSettings(USER_ID);
        when(settingsService.getOrCreate(USER_ID)).thenReturn(settings);
    }

    private static Update callback(String data) {
        Message message = mock(Message.class);
        when(message.getChatId()).thenReturn(CHAT_ID);
        when(message.getMessageId()).thenReturn(MESSAGE_ID);
        CallbackQuery query = new CallbackQuery();
        query.setData(data);
        query.setMessage(message);
        Update update = new Update();
        update.setCallbackQuery(query);
        return update;
    }

    @Test
    void newUsersHaveRetentionRemindersOn() {
        assertThat(UserSettings.createDefaultSettings(USER_ID).isRetentionRemindersEnabled()).isTrue();
    }

    @Test
    void muteButtonPointsToThisHandler() {
        InlineKeyboardButton button = handler.buildMuteButton(USER_ID);

        assertThat(button.getText()).isEqualTo("🔕 Не напоминать");
        assertThat(button.getCallbackData()).isEqualTo("remind RETENTION MUTE");
    }

    @Test
    void muteUnderReminderTurnsOffRemovesButtonsAndTellsWhereToTurnOn() {
        handler.handle(callback("remind RETENTION MUTE"), user);

        verify(settingsService).setRetentionRemindersEnabled(USER_ID, false);
        verify(bot).sendEditMessageReplyMarkupNull(CHAT_ID, MESSAGE_ID);
        verify(bot).sendReturnedMessage(eq(CHAT_ID), contains("⚙ Настройки → ⏰ Напоминания"));
    }

    @Test
    void openingRetentionScreenDoesNotToggle() {
        handler.handle(callback("remind RETENTION"), user);

        verify(settingsService, never()).setRetentionRemindersEnabled(any(), anyBoolean());
        verify(bot).sendEditMessage(eq(CHAT_ID), contains("💪 Мотивирующие напоминания: 🟢 включены"), eq(MESSAGE_ID), any());
    }

    @Test
    void toggleOnRetentionScreenFlips() {
        handler.handle(callback("remind RETENTION TOGGLE"), user);

        verify(settingsService).setRetentionRemindersEnabled(USER_ID, false);
    }

    @Test
    void openingMealScreenNoLongerToggles() {
        handler.handle(callback("remind MEAL"), user);

        verify(settingsService, never()).enableMealReminderOrNull(any());
        verify(settingsService, never()).disableMealReminder(any());
    }

    @Test
    void mealToggleButtonToggles() {
        handler.handle(callback("remind MEAL TOGGLE"), user);

        verify(settingsService).enableMealReminderOrNull(USER_ID);
    }

    @Test
    void remindersScreenListsRetentionReminders() {
        handler.handle(callback("remind"), user);

        verify(bot).sendEditMessage(eq(CHAT_ID), contains("💪 Мотивирующие напоминания"), eq(MESSAGE_ID), any());
    }
}
