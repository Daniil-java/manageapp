package com.kuklin.manageapp.bots.caloriebot.settings.telegram;

import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.telegram.TelegramBot;
import com.kuklin.manageapp.common.telegram.Command;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

/**
 * Обработчик настройки уведомлений/напоминаний: итоги дня, «давно не ел», мотивирующие напоминания
 * (первые дни, серия, возврат). Кнопка «🔕 Не напоминать» под самими мотивирующими напоминаниями
 * ({@link #buildMuteButton}) приходит сюда же: выключает их и пишет, где включить обратно.
 */
@Component
@RequiredArgsConstructor
public class CalorieRemindersSettingsHandler implements CalorieSettingsHandler{
    private final CalorieTelegramBot calorieTelegramBot;
    private final UserSettingsService userSettingsService;
    private final CalorieTexts texts;
    private final SettingsTexts settingsTexts;
    //Команда переключения булевых параметров
    private static final String TOGGLE_CMD = "TOGGLE";
    //Команды для идентификации уведомлений
    private static final String DAILY = "DAILY";
    private static final String MEAL = "MEAL";
    static final String RETENTION = "RETENTION";
    //Выключить мотивирующие напоминания кнопкой под самим напоминанием
    static final String MUTE_CMD = "MUTE";

    /** «🔕 Не напоминать» — под мотивирующими напоминаниями (RetentionReminder, пинки новичку). */
    public InlineKeyboardButton buildMuteButton(Long appUserId) {
        return TelegramKeyboard.button(texts.get(appUserId, BotTextKeys.REMINDER_MUTE_BUTTON),
                getHandlerListName() + TelegramBot.DEFAULT_DELIMETER + RETENTION
                        + TelegramBot.DEFAULT_DELIMETER + MUTE_CMD);
    }
    @Override
    public String getLabelKey() {
        return BotTextKeys.SETTINGS_BUTTON_REMINDERS;
    }

    //Ожидаю только callback
    @Override
    public void handle(Update update, TelegramUser telegramUser) {
        if (!update.hasCallbackQuery()) return;

        CallbackQuery query = update.getCallbackQuery();
        Message message = TelegramBot.getCallbackMessage(query);
        Long chatId = message.getChatId();
        String data = query.getData();
        AppLanguage language = texts.languageOf(telegramUser.getAppUserId());

        //Получаем настройки пользователя
        UserSettings settings =
                userSettingsService.getOrCreate(telegramUser.getAppUserId());

        //Если калбэк пришел с начальными данными
        if (data.equals(getHandlerListName())) {
            calorieTelegramBot.sendEditMessage(
                    chatId,
                    settingsTexts.buildRemindersText(settings, language),
                    message.getMessageId(),
                    buildReminderKeyboard(language)
            );
            return;
        }

        //Разбиваем данные колбэка на части
        String[] cmd = data.split(TelegramBot.DEFAULT_DELIMETER);
        if (cmd.length < 2) return;

        //Обработка команд настройки напоминаний о приеме пищи
        if (MEAL.equals(cmd[1])) {
            handleMeal(query, telegramUser, settings, cmd, language);
            return;
        }

        //Мотивирующие напоминания: экран, переключение, «🔕 Не напоминать» под напоминанием
        if (RETENTION.equals(cmd[1])) {
            handleRetention(query, telegramUser, settings, cmd, language);
            return;
        }

        //Обработка команд настройки ежедневных отчетов
        if (DAILY.equals(cmd[1])) {
            handleDaily(query, telegramUser, settings, cmd, language);
        }
    }


    private void handleDaily(
            CallbackQuery query,
            TelegramUser user,
            UserSettings userSettings,
            String[] cmd,
            AppLanguage language
    ) {
        Long chatId = query.getMessage().getChatId();

        int hour = userSettings.getDailySummaryHour();
        boolean enabled = userSettings.isDailySummaryEnabled();

        if (cmd.length >= 4) {
            hour = Integer.parseInt(cmd[3]);
            enabled = "ON".equals(cmd[4]);
        }

        if (cmd.length >= 3) {
            switch (cmd[2]) {
                case "INC" -> hour = (hour + 1) % 24;
                case "DEC" -> hour = (hour + 23) % 24;
                case "TOGGLE" -> enabled = !enabled;
                case "SAVE" -> {
                    userSettingsService.setDailySummaryTimeOrNull(user.getAppUserId(), hour);
                    if (enabled)
                        userSettingsService.enableDailySummaryOrNull(user.getAppUserId());
                    else
                        userSettingsService.disableDailySummary(user.getAppUserId());

                    calorieTelegramBot.sendEditMessage(
                            chatId,
                            settingsTexts.buildRemindersText(userSettings, language),
                            query.getMessage().getMessageId(),
                            buildReminderKeyboard(language)
                    );
                    return;
                }
            }
        }

        calorieTelegramBot.sendEditMessage(
                chatId,
                settingsTexts.buildDailySummaryText(userSettings, language, false),
                query.getMessage().getMessageId(),
                buildDailyKeyboard(hour, enabled, language)
        );
    }

    /** «🍽 Напоминания о еде»: первое нажатие открывает экран, кнопка состояния — переключает. */
    private void handleMeal(
            CallbackQuery query,
            TelegramUser user,
            UserSettings userSettings,
            String[] cmd,
            AppLanguage language
    ) {
        // Раньше переключало уже на открытии экрана — и показывало старое состояние в тексте
        if (cmd.length >= 3 && TOGGLE_CMD.equals(cmd[2])) {
            if (userSettings.isMealReminderEnabled()) {
                userSettingsService.disableMealReminder(user.getAppUserId());
            } else {
                userSettingsService.enableMealReminderOrNull(user.getAppUserId());
            }
        }

        UserSettings updated =
                userSettingsService.getOrCreate(user.getAppUserId());

        calorieTelegramBot.sendEditMessage(
                query.getMessage().getChatId(),
                settingsTexts.buildMealReminderText(updated, language),
                query.getMessage().getMessageId(),
                buildMealKeyboard(updated, language)
        );
    }

    /**
     * Мотивирующие напоминания. «MUTE» — нажали «🔕 Не напоминать» под самим напоминанием: выключаем, убираем
     * кнопки под ним и отдельным сообщением говорим, где включить обратно. «TOGGLE» — кнопка на экране настроек.
     * Без действия — открыть экран.
     */
    private void handleRetention(
            CallbackQuery query,
            TelegramUser user,
            UserSettings userSettings,
            String[] cmd,
            AppLanguage language
    ) {
        Long appUserId = user.getAppUserId();
        Long chatId = query.getMessage().getChatId();
        Integer messageId = query.getMessage().getMessageId();
        String action = cmd.length >= 3 ? cmd[2] : "";

        if (MUTE_CMD.equals(action)) {
            userSettingsService.setRetentionRemindersEnabled(appUserId, false);
            calorieTelegramBot.sendEditMessageReplyMarkupNull(chatId, messageId);
            calorieTelegramBot.sendReturnedMessage(chatId, texts.get(language, BotTextKeys.REMINDER_MUTED));
            return;
        }
        if (TOGGLE_CMD.equals(action)) {
            userSettingsService.setRetentionRemindersEnabled(appUserId, !userSettings.isRetentionRemindersEnabled());
        }

        UserSettings updated = userSettingsService.getOrCreate(appUserId);
        calorieTelegramBot.sendEditMessage(
                chatId,
                settingsTexts.buildRetentionRemindersText(updated, language, true),
                messageId,
                buildRetentionKeyboard(updated, language)
        );
    }

    private InlineKeyboardMarkup buildRetentionKeyboard(UserSettings s, AppLanguage language) {
        String stateText = texts.get(language, s.isRetentionRemindersEnabled()
                ? BotTextKeys.COMMON_BUTTON_ON
                : BotTextKeys.COMMON_BUTTON_OFF);
        return TelegramKeyboard.builder()
                .row(TelegramKeyboard.button(stateText, getHandlerListName()
                        + TelegramBot.DEFAULT_DELIMETER + RETENTION
                        + TelegramBot.DEFAULT_DELIMETER + TOGGLE_CMD))
                .row(TelegramKeyboard.button(getBackLabel(language), getHandlerListName()))
                .build();
    }

    private InlineKeyboardMarkup buildMealKeyboard(UserSettings s, AppLanguage language) {
        TelegramKeyboard.TelegramKeyboardBuilder builder = TelegramKeyboard.builder();

        String stateText = texts.get(language, s.isMealReminderEnabled()
                ? BotTextKeys.COMMON_BUTTON_ON
                : BotTextKeys.COMMON_BUTTON_OFF);

        builder.row(
                TelegramKeyboard.button(
                        stateText,
                        getHandlerListName()
                                + TelegramBot.DEFAULT_DELIMETER + MEAL
                                + TelegramBot.DEFAULT_DELIMETER + TOGGLE_CMD
                )
        );

        builder.row(
                TelegramKeyboard.button(getBackLabel(language), getHandlerListName())
        );

        return builder.build();
    }

    private InlineKeyboardMarkup buildReminderKeyboard(AppLanguage language) {
        TelegramKeyboard.TelegramKeyboardBuilder b = TelegramKeyboard.builder();

        String cb = getHandlerListName() + TelegramBot.DEFAULT_DELIMETER;

        b.row(TelegramKeyboard.button(texts.get(language, BotTextKeys.SETTINGS_BUTTON_DAILY), cb + DAILY));
        b.row(TelegramKeyboard.button(texts.get(language, BotTextKeys.SETTINGS_BUTTON_MEAL), cb + MEAL));
        b.row(TelegramKeyboard.button(texts.get(language, BotTextKeys.SETTINGS_BUTTON_RETENTION), cb + RETENTION));
        b.row(TelegramKeyboard.button(texts.get(language, BotTextKeys.SETTINGS_BUTTON_BACK_TO_SETTINGS),
                Command.CALORIE_SETTINGS.getCommandText()));

        return b.build();
    }

    private InlineKeyboardMarkup buildDailyKeyboard(int hour, boolean enabled, AppLanguage language) {
        TelegramKeyboard.TelegramKeyboardBuilder b = TelegramKeyboard.builder();

        String base = getHandlerListName()
                + TelegramBot.DEFAULT_DELIMETER + DAILY
                + TelegramBot.DEFAULT_DELIMETER;

        String state = enabled ? "ON" : "OFF";

        b.row(
                TelegramKeyboard.button("➖", base + "DEC" + TelegramBot.DEFAULT_DELIMETER + hour + TelegramBot.DEFAULT_DELIMETER + state),
                TelegramKeyboard.button(
                        String.format("%02d:00", hour),
                        "IGNORE"
                ),
                TelegramKeyboard.button("➕", base + "INC" + TelegramBot.DEFAULT_DELIMETER + hour + TelegramBot.DEFAULT_DELIMETER + state)
        );

        b.row(
                TelegramKeyboard.button(
                        texts.get(language, enabled ? BotTextKeys.COMMON_BUTTON_ON : BotTextKeys.COMMON_BUTTON_OFF),
                        base + "TOGGLE" + TelegramBot.DEFAULT_DELIMETER + hour + TelegramBot.DEFAULT_DELIMETER + state
                )
        );

        b.row(
                TelegramKeyboard.button(
                        "💾 " + texts.get(language, BotTextKeys.COMMON_BUTTON_SAVE),
                        base + "SAVE" + TelegramBot.DEFAULT_DELIMETER + hour + TelegramBot.DEFAULT_DELIMETER + state
                )
        );

        b.row(
                TelegramKeyboard.button(getBackLabel(language), getHandlerListName())
        );

        return b.build();
    }

    /** «← Назад» / «← Back» — к списку напоминаний. */
    private String getBackLabel(AppLanguage language) {
        return texts.get(language, BotTextKeys.COMMON_BUTTON_BACK);
    }

    @Override
    public String getHandlerListName() {
        return Command.CALORIE_SETTINGS_REMINDERS.getCommandText();
    }
}
