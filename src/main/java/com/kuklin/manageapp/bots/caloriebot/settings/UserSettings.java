package com.kuklin.manageapp.bots.caloriebot.settings;

import jakarta.persistence.*;
import lombok.Data;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;

@Entity
@Table(name = "user_settings")
@Data
@Accessors(chain = true)
public class UserSettings {

    public static final boolean DEF_REMINDERS_ENABLED = true;
    public static final String DEF_TIMEZONE = "Europe/Moscow";

    // daily summary defaults
    public static final boolean DEF_DAILY_SUMMARY_ENABLED = true;
    public static final int DEF_DAILY_SUMMARY_HOUR = 21;        // 21:00

    // meal reminder defaults
    public static final boolean DEF_MEAL_REMINDER_ENABLED = false;
    public static final int DEF_MEAL_REMINDER_INTERVAL_MIN = 180; // 3 часа

    // напоминания первых дней, серии и возврата — включены всем, выключаются в настройках или кнопкой под ними
    public static final boolean DEF_RETENTION_REMINDERS_ENABLED = true;

    @Id
    private Long userId;

    @Column(name = "timezone_id", nullable = false)
    private String timezoneId;

    // Общий флаг "вообще присылать что-то этому юзеру"
    @Column(name = "reminders_enabled", nullable = false)
    private boolean remindersEnabled;

    // --- Ежедневный отчет ---
    @Column(name = "daily_summary_enabled", nullable = false)
    private boolean dailySummaryEnabled;

    /**
     * Час локального времени пользователя для ежедневного отчета (0-23).
     */
    @Column(name = "daily_summary_hour", nullable = false)
    private int dailySummaryHour;

    /**
     * Когда в последний раз был отправлен daily-summary (UTC).
     */
    @Column(name = "daily_last_reminder")
    private Instant dailyLastReminder;

    /**
     * Мотивирующие напоминания (ReminderType.retention): пинки новичку без блюд, первые дни, итоги недели,
     * серия под угрозой, возврат пропавших. Общий выключатель remindersEnabled глушит и их.
     */
    @Column(name = "retention_reminders_enabled", nullable = false)
    private boolean retentionRemindersEnabled = DEF_RETENTION_REMINDERS_ENABLED;

    // --- Напоминание о еде, если давно не ел ---
    @Column(name = "meal_reminder_enabled", nullable = false)
    private boolean mealReminderEnabled;

    /**
     * Интервал в минутах без записей о еде, после которого шлём напоминание.
     */
    @Column(name = "meal_reminder_interval_minutes", nullable = false)
    private int mealReminderIntervalMinutes;

    /**
     * Когда в последний раз отправляли напоминание "ты давно не ел" (UTC).
     */
    @Column(name = "meal_last_reminder_utc")
    private Instant mealLastReminderUtc;

    @Column(name = "user_theme")
    @Enumerated(EnumType.STRING)
    private UserTheme userTheme;

    /**
     * Код языка пользователя (ru, en…). null — не выбирал, берётся язык по умолчанию
     * (calorie.i18n.default-language). Читать через {@link com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts}.
     */
    @Column(name = "language")
    private String language;

    // Когда последний раз предлагали пригласить друга (InvitePromptService). Пишется только запросом
    // UserSettingsRepository.claimInvitePrompt, поэтому при сохранении всей сущности не трогается
    @Column(name = "invite_prompt_last_at", insertable = false, updatable = false)
    private Instant invitePromptLastAt;

    // Сколько напоминаний «запиши первое блюдо» уже ушло (FirstDishNudgeSchedulerProcessor). Пишется только
    // запросом UserSettingsRepository.claimFirstDishNudge
    @Column(name = "first_dish_nudge_count", insertable = false, updatable = false)
    private int firstDishNudgeCount;

    // Когда отправлены сообщения после первого блюда (FirstDishFollowUpSender). Пишется только запросом
    // UserSettingsRepository.claimFirstDishFollowUp
    @Column(name = "first_dish_follow_up_at", insertable = false, updatable = false)
    private Instant firstDishFollowUpAt;

    // Когда новичок впервые нажал «Посмотреть пример» (SampleDishCalorieUpdateHandler). Пишется только запросом
    // UserSettingsRepository.claimFirstDishSample
    @Column(name = "first_dish_sample_at", insertable = false, updatable = false)
    private Instant firstDishSampleAt;

    // Про какой конец Premium уже предупредили (PremiumEndingSchedulerProcessor). Пишется только запросом
    // UserSettingsRepository.claimPremiumEndingNotice
    @Column(name = "premium_ending_notified_end_at", insertable = false, updatable = false)
    private Instant premiumEndingNotifiedEndAt;

    // Отложенное приветствие /start до выбора языка (StartUpdateHandler): калькулятор с лендинга
    // (CalculatorStartParam.Calculator.encode), дни пробного периода и бонуса партнёра. null — нечего показывать.
    // Пишутся только запросами UserSettingsRepository.savePendingStart / clearPendingStart
    @Column(name = "pending_start_calculator", insertable = false, updatable = false)
    private String pendingStartCalculator;

    @Column(name = "pending_start_trial_days", insertable = false, updatable = false)
    private Integer pendingStartTrialDays;

    @Column(name = "pending_start_bonus_days", insertable = false, updatable = false)
    private Integer pendingStartBonusDays;

    // --- Служебные поля ---
    @CreationTimestamp
    @Column(name = "created_at", updatable = false, nullable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public enum UserTheme {
        DAY, NIGHT
    }

    // --- Утилиты ---

    public ZoneId getZoneId() {
        if (timezoneId == null) return ZoneId.of("UTC");
        try {
            return ZoneId.of(timezoneId);
        } catch (DateTimeException e) {
            // Сохранено до проверки в PUT /calorie/settings — не ломаем пользователю все запросы и шедулеры
            return ZoneId.of(DEF_TIMEZONE);
        }
    }

    public static UserSettings createDefaultSettings(Long userId) {
        return new UserSettings()
                .setUserId(userId)
                .setTimezoneId(DEF_TIMEZONE)
                .setRemindersEnabled(DEF_REMINDERS_ENABLED)

                .setDailySummaryEnabled(DEF_DAILY_SUMMARY_ENABLED)
                .setDailySummaryHour(DEF_DAILY_SUMMARY_HOUR)

                .setMealReminderEnabled(DEF_MEAL_REMINDER_ENABLED)
                .setMealReminderIntervalMinutes(DEF_MEAL_REMINDER_INTERVAL_MIN)
                .setRetentionRemindersEnabled(DEF_RETENTION_REMINDERS_ENABLED);
    }

}
