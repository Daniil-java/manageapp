package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.report.StreakService;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.scheduler.ScheduleProcessor;
import com.kuklin.manageapp.common.services.TelegramUserService;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Напоминания первых дней, серии и возврата ({@link RetentionReminder}) — одним шедулером: кандидаты
 * выбираются один раз, факты о пользователе собираются один раз ({@link RetentionContext}), а за прогон
 * человеку уходит не больше одного напоминания — первое подошедшее по приоритету (@Order бинов).
 * Общие правила (тихие часы, одно в день новичку, три без ответа) — {@link ReminderService#isAllowed}.
 * Кандидаты — записывали блюда за последние {@link #ACTIVE_WINDOW}: дальше напоминаний о возврате нет.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RetentionReminderSchedulerProcessor implements ScheduleProcessor {
    static final Duration ACTIVE_WINDOW = Duration.ofDays(6);

    private final List<RetentionReminder> reminders;
    private final UserSettingsService userSettingsService;
    private final TelegramUserService telegramUserService;
    private final DishService dishService;
    private final StreakService streakService;
    private final ReminderService reminderService;
    private final FastingDayService fastingDayService;

    @Override
    public void process() {
        processAt(Instant.now());
    }

    void processAt(Instant now) {
        for (UserSettings settings : userSettingsService.findRetentionReminderCandidates(now.minus(ACTIVE_WINDOW))) {
            try {
                processUser(settings, now);
            } catch (Exception e) {
                log.error("[RetentionReminder] Error for userId={}", settings.getUserId(), e);
            }
        }
    }

    private void processUser(UserSettings settings, Instant now) {
        Long userId = settings.getUserId();
        TelegramUser tgUser = telegramUserService
                .findByAppUserIdAndBotIdentifier(userId, BotIdentifier.CALORIE_BOT)
                .orElse(null);
        if (tgUser == null) return;

        LocalDate today = now.atZone(settings.getZoneId()).toLocalDate();
        RetentionContext context = new RetentionContext(settings, tgUser.getTelegramId(), now,
                dishService.getDishesForDate(userId, today),
                dishService.getLastDishTimeOrNull(userId),
                () -> dishService.getDishesForDate(userId, today.minusDays(1)),
                () -> streakService.getStreak(userId),
                day -> fastingDayService.isMarked(userId, day));

        for (RetentionReminder reminder : reminders) {
            if (!reminder.isDue(context)) continue;
            if (!reminderService.isAllowed(settings, now)) return;
            reminder.send(context);
            reminderService.recordSent(userId, reminder.getType(), now);
            log.info("[RetentionReminder] {} sent to userId={}", reminder.getType(), userId);
            return;
        }
    }

    @Override
    public String getSchedulerName() {
        return getClass().getSimpleName();
    }
}
