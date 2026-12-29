package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.report.StreakService;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.services.TelegramUserService;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RetentionReminderSchedulerProcessorTest {

    private static final Long USER_ID = 7L;
    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    private final UserSettingsService settingsService = mock(UserSettingsService.class);
    private final TelegramUserService telegramUserService = mock(TelegramUserService.class);
    private final DishService dishService = mock(DishService.class);
    private final StreakService streakService = mock(StreakService.class);
    private final ReminderService reminderService = mock(ReminderService.class);
    private final RetentionReminder first = mock(RetentionReminder.class);
    private final RetentionReminder second = mock(RetentionReminder.class);
    private final RetentionReminderSchedulerProcessor processor = new RetentionReminderSchedulerProcessor(
            List.of(first, second), settingsService, telegramUserService, dishService, streakService, reminderService,
            mock(com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService.class));
    private final UserSettings settings = new UserSettings().setUserId(USER_ID).setTimezoneId("UTC");

    @BeforeEach
    void setUp() {
        when(settingsService.findRetentionReminderCandidates(NOW.minus(RetentionReminderSchedulerProcessor.ACTIVE_WINDOW)))
                .thenReturn(List.of(settings));
        when(telegramUserService.findByAppUserIdAndBotIdentifier(USER_ID, BotIdentifier.CALORIE_BOT))
                .thenReturn(Optional.of(new TelegramUser().setTelegramId(700L)));
        when(first.getType()).thenReturn(ReminderType.SECOND_DAY);
        when(second.getType()).thenReturn(ReminderType.COMEBACK_DAY);
        when(reminderService.isAllowed(settings, NOW)).thenReturn(true);
    }

    @Test
    void onlyFirstDueReminderIsSentAndLogged() {
        when(first.isDue(any())).thenReturn(true);
        when(second.isDue(any())).thenReturn(true);

        processor.processAt(NOW);

        verify(first).send(any());
        verify(second, never()).send(any());
        verify(reminderService).recordSent(USER_ID, ReminderType.SECOND_DAY, NOW);
    }

    @Test
    void nextReminderWhenFirstIsNotDue() {
        when(second.isDue(any())).thenReturn(true);

        processor.processAt(NOW);

        verify(second).send(any());
        verify(reminderService).recordSent(USER_ID, ReminderType.COMEBACK_DAY, NOW);
    }

    @Test
    void sharedRulesBlockSending() {
        when(first.isDue(any())).thenReturn(true);
        when(reminderService.isAllowed(settings, NOW)).thenReturn(false);

        processor.processAt(NOW);

        verify(first, never()).send(any());
        verify(reminderService, never()).recordSent(any(), any(), any());
    }

    @Test
    void streakIsNotLoadedUnlessReminderAsks() {
        processor.processAt(NOW);

        verifyNoInteractions(streakService);
    }

    @Test
    void failureForOneUserDoesNotStopOthers() {
        UserSettings other = new UserSettings().setUserId(8L).setTimezoneId("UTC");
        when(settingsService.findRetentionReminderCandidates(any())).thenReturn(List.of(settings, other));
        when(dishService.getDishesForDate(eq(USER_ID), any())).thenThrow(new RuntimeException("DB"));
        when(telegramUserService.findByAppUserIdAndBotIdentifier(8L, BotIdentifier.CALORIE_BOT))
                .thenReturn(Optional.of(new TelegramUser().setTelegramId(800L)));
        when(reminderService.isAllowed(other, NOW)).thenReturn(true);
        when(first.isDue(any())).thenReturn(true);

        processor.processAt(NOW);

        verify(reminderService).recordSent(8L, ReminderType.SECOND_DAY, NOW);
    }
}
