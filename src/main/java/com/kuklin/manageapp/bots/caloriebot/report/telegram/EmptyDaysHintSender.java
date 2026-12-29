package com.kuklin.manageapp.bots.caloriebot.report.telegram;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService;
import com.kuklin.manageapp.bots.caloriebot.fasting.telegram.FastingDayCalorieUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.report.dto.ReportKind;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Сообщение под PDF-отчётом: за какие дни нет записей и кнопки «день без еды» — пропуск замечают, глядя в отчёт.
 * До недели — кнопки (не больше {@link #MAX_BUTTONS}, самые свежие), длиннее — только подсказка, где отметить.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmptyDaysHintSender {
    static final int MAX_BUTTONS = 3;
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("dd.MM");

    private final CalorieTelegramBot calorieTelegramBot;
    private final FastingDayService fastingDayService;
    private final CalorieTexts texts;

    /** Пустых дней за from–to нет — ничего не шлём. Ошибка — только в лог: отчёт уже отправлен. */
    public void sendIfNeeded(Long chatId, Long userId, LocalDate from, LocalDate to) {
        try {
            List<LocalDate> emptyDays = fastingDayService.findEmptyDays(userId, from, to);
            if (emptyDays.isEmpty()) return;
            if (ChronoUnit.DAYS.between(from, to) + 1 > ReportKind.WEEK.getDays()) {
                calorieTelegramBot.sendReturnedMessage(chatId,
                        texts.get(userId, BotTextKeys.REPORT_EMPTY_DAYS_LONG, emptyDays.size()));
                return;
            }
            sendWithButtons(chatId, userId, emptyDays);
        } catch (Exception e) {
            log.error("Can't send empty days hint for userId={}", userId, e);
        }
    }

    private void sendWithButtons(Long chatId, Long userId, List<LocalDate> emptyDays) {
        AppLanguage language = texts.languageOf(userId);
        String dates = emptyDays.stream().map(DAY_FORMAT::format).collect(Collectors.joining(", "));
        String text = texts.get(language, BotTextKeys.REPORT_EMPTY_DAYS, dates, emptyDays.size());
        if (emptyDays.size() > MAX_BUTTONS) {
            text += "\n\n" + texts.get(language, BotTextKeys.REPORT_EMPTY_DAYS_MORE);
        }

        TelegramKeyboard.TelegramKeyboardBuilder keyboard = TelegramKeyboard.builder();
        emptyDays.stream().sorted(Comparator.reverseOrder()).limit(MAX_BUTTONS)
                .forEach(day -> keyboard.row(TelegramKeyboard.button(
                        texts.get(language, BotTextKeys.REPORT_EMPTY_DAYS_BUTTON, DAY_FORMAT.format(day)),
                        FastingDayCalorieUpdateHandler.buildReportMarkData(day))));
        calorieTelegramBot.sendReturnedMessage(chatId, text, keyboard.build(), null);
    }
}
