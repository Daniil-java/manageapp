package com.kuklin.manageapp.bots.caloriebot.fasting.telegram;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieBotUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieMenuButtons;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService.MarkResult;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.telegram.Command;
import com.kuklin.manageapp.common.telegram.TelegramBot;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.MaybeInaccessibleMessage;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * «🍃 День без еды». Кнопка меню («/fasting») переключает отметку за сегодня; кнопки на экране дня
 * и в напоминаниях несут дату («/fasting s 2026-12-27» — отметить, «/fasting u …» — снять):
 * нажатие после полуночи относится к дню из сообщения, а не к новому.
 * Ответ нейтральный, без похвалы: бот не поощряет голодание.
 */
@Component
@RequiredArgsConstructor
public class FastingDayCalorieUpdateHandler implements CalorieBotUpdateHandler {
    private static final String DELIMITER = TelegramBot.DEFAULT_DELIMETER;
    private static final String MARK_CMD = Command.CALORIE_FASTING.getCommandText() + DELIMITER + "s" + DELIMITER;
    private static final String UNMARK_CMD = Command.CALORIE_FASTING.getCommandText() + DELIMITER + "u" + DELIMITER;

    /** Отметить из сообщения под PDF-отчётом: там может быть несколько дней, остальные кнопки остаются. */
    private static final String REPORT_MARK_CMD = Command.CALORIE_FASTING.getCommandText() + DELIMITER + "r" + DELIMITER;

    private final CalorieTelegramBot calorieTelegramBot;
    private final FastingDayService fastingDayService;
    private final CalorieTexts texts;
    private final CalorieMenuButtons menuButtons;

    /** Текст и кнопки ответа. */
    private record Reply(String text, InlineKeyboardMarkup keyboard) {
    }

    public static String buildMarkData(LocalDate day) {
        return MARK_CMD + day;
    }

    public static String buildReportMarkData(LocalDate day) {
        return REPORT_MARK_CMD + day;
    }

    public static String buildUnmarkData(LocalDate day) {
        return UNMARK_CMD + day;
    }

    @Override
    public void handle(Update update, TelegramUser telegramUser) {
        Long userId = telegramUser.getAppUserId();
        if (update.hasCallbackQuery()) {
            var message = update.getCallbackQuery().getMessage();
            String data = update.getCallbackQuery().getData();
            Reply reply = processData(userId, data);
            calorieTelegramBot.sendEditMessage(message.getChatId(), reply.text(), message.getMessageId(),
                    addOtherReportDays(reply.keyboard(), message, data));
        } else {
            Reply reply = toggleToday(userId);
            calorieTelegramBot.sendReturnedMessage(update.getMessage().getChatId(), reply.text(), reply.keyboard(), null);
        }
    }

    /** Кнопки других дней из сообщения под отчётом — над кнопками ответа: можно отметить их подряд. */
    private static InlineKeyboardMarkup addOtherReportDays(InlineKeyboardMarkup keyboard, MaybeInaccessibleMessage message,
                                                           String pressedData) {
        if (!(message instanceof Message withContent) || withContent.getReplyMarkup() == null) return keyboard;
        List<List<InlineKeyboardButton>> rows = new ArrayList<>(withContent.getReplyMarkup().getKeyboard().stream()
                .filter(row -> row.stream().allMatch(b -> b.getCallbackData() != null
                        && b.getCallbackData().startsWith(REPORT_MARK_CMD) && !b.getCallbackData().equals(pressedData)))
                .toList());
        if (rows.isEmpty()) return keyboard;
        rows.addAll(keyboard.getKeyboard());
        return new InlineKeyboardMarkup(rows);
    }

    private Reply processData(Long userId, String data) {
        if (data.startsWith(REPORT_MARK_CMD)) {
            LocalDate day = parseDayOrNull(data.substring(REPORT_MARK_CMD.length()));
            if (day != null) return markDayFromReport(userId, day);
        }
        if (data.startsWith(MARK_CMD)) {
            LocalDate day = parseDayOrNull(data.substring(MARK_CMD.length()));
            if (day != null) return markDay(userId, day);
        }
        if (data.startsWith(UNMARK_CMD)) {
            LocalDate day = parseDayOrNull(data.substring(UNMARK_CMD.length()));
            if (day != null) return unmarkDay(userId, day);
        }
        return toggleToday(userId);
    }

    private Reply toggleToday(Long userId) {
        LocalDate today = fastingDayService.getUserToday(userId);
        return fastingDayService.isMarked(userId, today) ? unmarkDay(userId, today) : markDay(userId, today);
    }

    private Reply markDay(Long userId, LocalDate day) {
        MarkResult result = fastingDayService.markDay(userId, day);
        if (result == MarkResult.MARKED) {
            return new Reply(texts.get(userId, BotTextKeys.FASTING_MARKED, formatDay(userId, day)),
                    buildKeyboard(userId, TelegramKeyboard.button(
                            texts.get(userId, BotTextKeys.FASTING_BUTTON_UNMARK), buildUnmarkData(day))));
        }
        String text = result == MarkResult.HAS_DISHES
                ? texts.get(userId, BotTextKeys.FASTING_HAS_DISHES, formatDay(userId, day))
                : texts.get(userId, BotTextKeys.FASTING_OUT_OF_RANGE, FastingDayService.MAX_DAYS_BACK);
        return new Reply(text, menuButtons.buildBackToMenuKeyboard(userId));
    }

    /** Готовый PDF не меняется — подсказываем собрать новый; сами не собираем: это ещё один запрос к ИИ и лимит. */
    private Reply markDayFromReport(Long userId, LocalDate day) {
        Reply reply = markDay(userId, day);
        if (!fastingDayService.isMarked(userId, day)) return reply;
        return new Reply(reply.text() + "\n\n" + texts.get(userId, BotTextKeys.FASTING_REBUILD_REPORT), reply.keyboard());
    }

    private Reply unmarkDay(Long userId, LocalDate day) {
        fastingDayService.unmarkDay(userId, day);
        return new Reply(texts.get(userId, BotTextKeys.FASTING_UNMARKED, formatDay(userId, day)),
                buildKeyboard(userId, TelegramKeyboard.button(
                        texts.get(userId, BotTextKeys.BUTTON_FASTING), buildMarkData(day))));
    }

    private InlineKeyboardMarkup buildKeyboard(Long userId, InlineKeyboardButton button) {
        return TelegramKeyboard.builder()
                .row(button)
                .row(menuButtons.buildBackToMenuButton(userId))
                .build();
    }

    private String formatDay(Long userId, LocalDate day) {
        return day.format(DateTimeFormatter.ofPattern("d MMMM", texts.languageOf(userId).getLocale()));
    }

    private static LocalDate parseDayOrNull(String day) {
        try {
            return LocalDate.parse(day);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    @Override
    public String getHandlerListName() {
        return Command.CALORIE_FASTING.getCommandText();
    }
}
