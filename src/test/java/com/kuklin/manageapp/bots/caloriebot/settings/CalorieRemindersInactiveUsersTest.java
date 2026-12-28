package com.kuklin.manageapp.bots.caloriebot.settings;

import com.kuklin.manageapp.bots.caloriebot.report.DailySummarySchedulerProcessor;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryCardService;
import com.kuklin.manageapp.payment.services.UserSubscriptionService;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.report.ReportService;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.I18nProperties;
import com.kuklin.manageapp.bots.caloriebot.access.model.AccessResult;
import com.kuklin.manageapp.bots.caloriebot.referral.telegram.InvitePromptSender;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderLog;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderLogRepository;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.report.telegram.TodayUpdateHandler;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import com.kuklin.manageapp.common.services.TelegramUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CalorieRemindersInactiveUsersTest {

    private static final long USER_ID = 7L;
    private static final long CHAT_ID = 700L;

    private final UserSettingsService userSettingsService = mock(UserSettingsService.class);
    private final CalorieTelegramBot bot = mock(CalorieTelegramBot.class);
    private final TelegramUserService telegramUserService = mock(TelegramUserService.class);
    private final DishService dishService = mock(DishService.class);

    @BeforeEach
    void telegramUser() {
        TelegramUser tgUser = mock(TelegramUser.class);
        when(tgUser.getTelegramId()).thenReturn(CHAT_ID);
        when(telegramUserService.findByAppUserIdAndBotIdentifier(USER_ID, BotIdentifier.CALORIE_BOT))
                .thenReturn(Optional.of(tgUser));
    }

    private void lastDish(Instant at) {
        when(dishService.getLastDishTimeOrNull(USER_ID)).thenReturn(at);
    }

    @Nested
    class DailySummary {
        private final TodayUpdateHandler todayUpdateHandler = mock(TodayUpdateHandler.class);
        private final ReportService reportService = mock(ReportService.class);
        private final SummaryCardService summaryCardService = mock(SummaryCardService.class);
        private final UserSubscriptionService subscriptionService = mock(UserSubscriptionService.class);
        private final DailySummarySchedulerProcessor processor = new DailySummarySchedulerProcessor(
                userSettingsService, todayUpdateHandler, reportService, bot, telegramUserService, dishService,
                mock(InvitePromptSender.class), summaryCardService, subscriptionService,
                new CalorieTexts(new I18nProperties(), userSettingsService));

        @Test
        void premiumGetsSummaryPictureInsteadOfTodayText() {
            lastDish(Instant.now().minusSeconds(1));
            when(userSettingsService.getZoneId(USER_ID)).thenReturn(ZoneOffset.UTC);
            when(subscriptionService.hasActiveSubscription(USER_ID, BotIdentifier.CALORIE_BOT)).thenReturn(true);
            when(summaryCardService.buildDayCardOrNull(eq(USER_ID), any())).thenReturn(new byte[]{1, 2, 3});

            processor.process();

            verify(bot).sendPhotoMessage(eq(CHAT_ID), any(byte[].class), eq("day-summary.png"),
                    startsWith("✨ Итог дня"), any());
            verify(todayUpdateHandler, never()).sendTodayMessage(any(), any());
            verify(reportService).getDayAiReport(USER_ID);
        }

        @Test
        void premiumPictureFailureFallsBackToTodayText() {
            lastDish(Instant.now().minusSeconds(1));
            when(userSettingsService.getZoneId(USER_ID)).thenReturn(ZoneOffset.UTC);
            when(subscriptionService.hasActiveSubscription(USER_ID, BotIdentifier.CALORIE_BOT)).thenReturn(true);

            processor.process();

            verify(todayUpdateHandler).sendTodayMessage(CHAT_ID, USER_ID);
        }

        @Test
        void freeUserGetsNoPicture() {
            lastDish(Instant.now().minusSeconds(1));

            processor.process();

            verifyNoInteractions(summaryCardService);
            verify(todayUpdateHandler).sendTodayMessage(CHAT_ID, USER_ID);
        }

        @BeforeEach
        void settings() {
            // Отчёт в 00:00 UTC — сейчас всегда после него, день отчёта — сегодня
            UserSettings settings = new UserSettings().setUserId(USER_ID).setTimezoneId("UTC")
                    .setRemindersEnabled(true).setDailySummaryEnabled(true).setDailySummaryHour(0);
            when(userSettingsService.getAllUserSettingWithEnabledDailySummary(true)).thenReturn(List.of(settings));
            when(reportService.getDayAiReport(USER_ID)).thenReturn(AccessResult.success("day report"));
        }

        @Test
        void dishTodaySendsReport() {
            lastDish(Instant.now().minusSeconds(1));

            processor.process();

            verify(todayUpdateHandler).sendTodayMessage(CHAT_ID, USER_ID);
            verify(reportService).getDayAiReport(USER_ID);
            verify(userSettingsService).updateDailyLastReminder(USER_ID);
        }

        @Test
        void noDishTodayNoReportNoAiButDayMarkedDone() {
            lastDish(ZonedDateTime.now(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).minusMinutes(1).toInstant());

            processor.process();

            verifyNoInteractions(todayUpdateHandler, reportService);
            verify(userSettingsService).updateDailyLastReminder(USER_ID);
        }

        @Test
        void reportsAreBuiltInParallelAndAllMarked() throws Exception {
            // 10 пользователей с блюдами, ИИ «думает» 300 мс: по одному — 3 с, по 5 сразу — около 0,6 с
            List<UserSettings> many = new ArrayList<>();
            for (long id = 1; id <= 10; id++) {
                many.add(new UserSettings().setUserId(id).setTimezoneId("UTC")
                        .setRemindersEnabled(true).setDailySummaryEnabled(true).setDailySummaryHour(0));
                when(dishService.getLastDishTimeOrNull(id)).thenReturn(Instant.now().minusSeconds(1));
                when(telegramUserService.findByAppUserIdAndBotIdentifier(id, BotIdentifier.CALORIE_BOT))
                        .thenReturn(Optional.of(new TelegramUser().setTelegramId(id * 100)));
            }
            when(userSettingsService.getAllUserSettingWithEnabledDailySummary(true)).thenReturn(many);
            when(reportService.getDayAiReport(anyLong())).thenAnswer(invocation -> {
                Thread.sleep(300);
                return AccessResult.success("day report");
            });

            long started = System.nanoTime();
            processor.process();
            long millis = (System.nanoTime() - started) / 1_000_000;

            assertThat(millis).isLessThan(2000);
            for (long id = 1; id <= 10; id++) {
                verify(userSettingsService).updateDailyLastReminder(id);
            }
        }

        @Test
        void aiFailureStillMarksDaySoTodayIsNotResent() {
            lastDish(Instant.now().minusSeconds(1));
            when(reportService.getDayAiReport(USER_ID)).thenThrow(new RuntimeException("OpenAI 503"));

            processor.process();

            verify(todayUpdateHandler, times(1)).sendTodayMessage(CHAT_ID, USER_ID);
            verify(userSettingsService).updateDailyLastReminder(USER_ID);
        }

        @Test
        void failureBeforeTodayScreenLeavesDayForRetry() {
            lastDish(Instant.now().minusSeconds(1));
            when(telegramUserService.findByAppUserIdAndBotIdentifier(USER_ID, BotIdentifier.CALORIE_BOT))
                    .thenThrow(new RuntimeException("DB down"));

            processor.process();

            verifyNoInteractions(todayUpdateHandler, reportService);
            verify(userSettingsService, never()).updateDailyLastReminder(USER_ID);
        }

        @Test
        void neverLoggedFoodNoReport() {
            lastDish(null);

            processor.process();

            verifyNoInteractions(todayUpdateHandler, reportService);
        }
    }

    @Nested
    class MealReminder {
        private final ReminderLogRepository reminderLog = mock(ReminderLogRepository.class);
        private final MealReminderSchedulerProcessor processor =
                new MealReminderSchedulerProcessor(userSettingsService, bot, telegramUserService, dishService,
                        new CalorieTexts(new I18nProperties(), userSettingsService),
                        new ReminderService(reminderLog, dishService));

        @Test
        void sentReminderGoesToReminderLog() {
            lastDish(Instant.now().minus(Duration.ofHours(4)));

            processor.process();

            verify(reminderLog).save(argThat((ReminderLog log) -> log.getType() == ReminderType.MEAL));
        }

        @Test
        void newbieGetsNoMealReminder() {
            settings.setCreatedAt(Instant.now().minus(Duration.ofDays(2)));
            lastDish(Instant.now().minus(Duration.ofHours(4)));

            processor.process();

            verify(bot, never()).sendReturnedMessage(anyLong(), anyString());
        }

        private UserSettings settings;

        @BeforeEach
        void settings() {
            // Пояс, где сейчас полдень — вне тихих часов 23:00–09:00
            int utcHour = ZonedDateTime.now(ZoneOffset.UTC).getHour();
            settings = new UserSettings().setUserId(USER_ID)
                    .setTimezoneId(ZoneOffset.ofHours(12 - utcHour).getId())
                    .setRemindersEnabled(true).setMealReminderEnabled(true).setMealReminderIntervalMinutes(180);
            when(userSettingsService.getAllUserSettingWithEnabledMealReminder()).thenReturn(List.of(settings));
        }

        @Test
        void ateLongerThanIntervalAgoGetsReminder() {
            lastDish(Instant.now().minus(Duration.ofHours(4)));

            processor.process();

            verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("🍽 Давно не было записей о еде."));
            verify(userSettingsService).updateMealLastReminder(USER_ID);
        }

        @Test
        void reminderIsInUserLanguage() {
            when(userSettingsService.findLanguageCode(USER_ID)).thenReturn("en");
            lastDish(Instant.now().minus(Duration.ofHours(4)));

            processor.process();

            verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("🍽 You haven't logged a meal"));
        }

        @Test
        void ateRecentlyNoReminder() {
            lastDish(Instant.now().minus(Duration.ofMinutes(30)));

            processor.process();

            verify(bot, never()).sendReturnedMessage(anyLong(), anyString());
            verify(userSettingsService, never()).updateMealLastReminder(any());
        }

        @Test
        void nothingLoggedTodayNoReminder() {
            // Последнее блюдо вчера (сейчас у пользователя полдень) — его зовут напоминания о возврате
            lastDish(Instant.now().minus(Duration.ofHours(13)));

            processor.process();

            verify(bot, never()).sendReturnedMessage(anyLong(), anyString());
        }

        @Test
        void neverLoggedFoodNoReminder() {
            lastDish(null);

            processor.process();

            verify(bot, never()).sendReturnedMessage(anyLong(), anyString());
        }
    }
}
