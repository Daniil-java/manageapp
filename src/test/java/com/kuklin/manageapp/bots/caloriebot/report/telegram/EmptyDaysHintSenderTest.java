package com.kuklin.manageapp.bots.caloriebot.report.telegram;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.I18nProperties;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EmptyDaysHintSenderTest {
    private static final Long USER_ID = 7L;
    private static final Long CHAT_ID = 700L;
    private static final LocalDate FROM = LocalDate.of(2026, 12, 21);
    private static final LocalDate TO = LocalDate.of(2026, 12, 27);

    private final UserSettingsService settingsService = mock(UserSettingsService.class);
    private final CalorieTelegramBot bot = mock(CalorieTelegramBot.class);
    private final FastingDayService fastingDayService = mock(FastingDayService.class);
    private final EmptyDaysHintSender sender =
            new EmptyDaysHintSender(bot, fastingDayService, new CalorieTexts(new I18nProperties(), settingsService));

    @BeforeEach
    void setUp() {
        when(settingsService.findLanguageCode(USER_ID)).thenReturn("ru");
    }

    private void givenEmptyDays(LocalDate from, LocalDate... days) {
        when(fastingDayService.findEmptyDays(USER_ID, from, TO)).thenReturn(List.of(days));
    }

    @Test
    void weekWithGapGetsButtonForThatDay() {
        givenEmptyDays(FROM, TO);

        sender.sendIfNeeded(CHAT_ID, USER_ID, FROM, TO);

        verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("📭 Нет записей за 27.12 — в средние этот день не вошёл."),
                argThat((InlineKeyboardMarkup k) -> k.getKeyboard().size() == 1
                        && k.getKeyboard().get(0).get(0).getText().equals("🍃 27.12 — день без еды")
                        && k.getKeyboard().get(0).get(0).getCallbackData().equals("/fasting r 2026-12-27")), isNull());
    }

    @Test
    void onlyThreeLatestDaysGetButtons() {
        givenEmptyDays(FROM, FROM, FROM.plusDays(1), FROM.plusDays(2), TO);

        sender.sendIfNeeded(CHAT_ID, USER_ID, FROM, TO);

        ArgumentCaptor<InlineKeyboardMarkup> keyboard = ArgumentCaptor.forClass(InlineKeyboardMarkup.class);
        verify(bot).sendReturnedMessage(eq(CHAT_ID), contains("Остальные дни"), keyboard.capture(), isNull());
        assertThat(keyboard.getValue().getKeyboard()).extracting(row -> row.get(0).getCallbackData())
                .containsExactly("/fasting r 2026-12-27", "/fasting r 2026-12-23", "/fasting r 2026-12-22");
    }

    @Test
    void longPeriodGetsTextOnly() {
        givenEmptyDays(TO.minusDays(29), FROM, TO);

        sender.sendIfNeeded(CHAT_ID, USER_ID, TO.minusDays(29), TO);

        verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("📭 Без записей — 2 дня"));
        verifyNoMoreInteractions(bot);
    }

    @Test
    void noGapsOrErrorSendNothing() {
        sender.sendIfNeeded(CHAT_ID, USER_ID, FROM, TO);

        when(fastingDayService.findEmptyDays(any(), any(), any())).thenThrow(new IllegalStateException("db"));
        assertThatCode(() -> sender.sendIfNeeded(CHAT_ID, USER_ID, FROM, TO)).doesNotThrowAnyException();
        verifyNoInteractions(bot);
    }
}
