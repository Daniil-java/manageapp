package com.kuklin.manageapp.bots.caloriebot.settings;

import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.scheduler.ScheduleProcessor;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import com.kuklin.manageapp.common.services.TelegramUserService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

/**
 * Шедулер для напоминаний о приеме пищи.
 * Подсказка внутри дня, который человек уже ведёт: напоминает, только если сегодня (по его времени) блюдо
 * уже записано и с него прошёл интервал. Кто сегодня ничего не записал — того зовут напоминания о возврате
 * (RetentionReminderSchedulerProcessor), а не «давно не ел» каждые 3 часа.
 * Новичкам (первые 14 дней) не шлётся: им — свои напоминания первых дней, по одному в день.
 * Тихие часы — {@link ReminderService}.
 */
@Component
@AllArgsConstructor
@Slf4j
public class MealReminderSchedulerProcessor implements ScheduleProcessor {
    private final UserSettingsService userSettingsService;
    private final CalorieTelegramBot calorieTelegramBot;
    private final TelegramUserService telegramUserService;
    private final DishService dishService;
    private final CalorieTexts calorieTexts;
    private final ReminderService reminderService;

    @Override
    public void process() {
        //Получение всех пользователей, у которых включены напоминания о приеме пищи
        List<UserSettings> users =
                userSettingsService.getAllUserSettingWithEnabledMealReminder();

        Instant nowUtc = Instant.now();

        for (UserSettings settings : users) {
            try {
                processUser(settings, nowUtc);
            } catch (Exception e) {
                log.error(
                        "[MealReminder] Error for userId={}",
                        settings.getUserId(),
                        e
                );
            }
        }
    }

    private void processUser(UserSettings settings, Instant nowUtc) {

        //Глобальный стоп
        if (!settings.isRemindersEnabled() || !settings.isMealReminderEnabled()) {
            return;
        }
        if (ReminderService.isNewbie(settings, nowUtc)) {
            return;
        }

        Instant lastReminderUtc = settings.getMealLastReminderUtc();

        //Если уже слали — проверяем интервал
        if (lastReminderUtc != null) {

            long minutesSinceLast =
                    Duration.between(lastReminderUtc, nowUtc).toMinutes();

            int intervalMinutes = settings.getMealReminderIntervalMinutes();

            // ещё рано
            if (minutesSinceLast < intervalMinutes) {
                return;
            }
        }

        // Последнее блюдо: не сегодня — день не ведёт (его зовут напоминания о возврате),
        // недавно — «давно не ел» было бы неправдой
        Instant lastDish = dishService.getLastDishTimeOrNull(settings.getUserId());
        ZoneId zone = settings.getZoneId();
        if (lastDish == null || lastDish.isBefore(nowUtc.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant())) {
            return;
        }
        if (lastDish.isAfter(nowUtc.minus(Duration.ofMinutes(settings.getMealReminderIntervalMinutes())))) {
            return;
        }
        if (!reminderService.isAllowed(settings, nowUtc)) {
            return;
        }

        // --- ОТПРАВКА ---
        TelegramUser tgUser = telegramUserService
                .findByAppUserIdAndBotIdentifier(settings.getUserId(), BotIdentifier.CALORIE_BOT)
                .orElse(null);
        if (tgUser != null) {
            calorieTelegramBot.sendReturnedMessage(
                    tgUser.getTelegramId(),
                    calorieTexts.get(settings.getUserId(), BotTextKeys.REMINDER_MEAL)
            );
            reminderService.recordSent(settings.getUserId(), ReminderType.MEAL, nowUtc);
        }

        // Фиксируем момент отправки (UTC)
        userSettingsService.updateMealLastReminder(settings.getUserId());
    }

    @Override
    public String getSchedulerName() {
        return getClass().getSimpleName();
    }
}
