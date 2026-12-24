package com.kuklin.manageapp.bots.caloriebot.onboarding;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.onboarding.telegram.SampleDishCalorieUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.onboarding.telegram.StartUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.settings.telegram.CalorieRemindersSettingsHandler;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.scheduler.ScheduleProcessor;
import com.kuklin.manageapp.common.services.TelegramUserService;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Напоминания новичку, который так и не записал ни одного блюда. Обычное напоминание о еде
 * (MealReminderSchedulerProcessor) таким не уходит: оно считает от последнего блюда.
 * <ol>
 *     <li>через {@link #FIRST_AFTER} после прихода;</li>
 *     <li>на следующий день, в обед ({@link #LUNCH_FROM}–{@link #LUNCH_TO} по времени пользователя), но не раньше
 *     {@link #SECOND_AFTER} после прихода — пришедший до ~20:00 получит его завтра, позже — послезавтра;</li>
 *     <li>на 3–4 день, тоже в обед, не раньше {@link #THIRD_AFTER} после прихода — другой заход:
 *     «ничего не взвешивай, просто сфоткай тарелку».</li>
 * </ol>
 * Больше трёх не шлём, пришедшим раньше
 * {@link #CANDIDATE_WINDOW} не шлём — старые пользователи без блюд их не получат.
 * Первое блюдо останавливает напоминания: такие пользователи не попадают в выборку.
 * Тихие часы и «не больше одного в день» — общие правила {@link ReminderService}, там же журнал.
 * Кто ещё не смотрел пример записи — под напоминанием кнопка «Посмотреть пример». Кто так и не выбрал язык —
 * вместо напоминания снова вопрос о языке: ответ продолжит отложенный /start.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FirstDishNudgeSchedulerProcessor implements ScheduleProcessor {
    static final Duration FIRST_AFTER = Duration.ofHours(3);
    static final Duration SECOND_AFTER = Duration.ofHours(16);
    static final Duration THIRD_AFTER = Duration.ofHours(60);
    static final Duration CANDIDATE_WINDOW = Duration.ofDays(5);
    static final int MAX_NUDGES = 3;
    private static final List<ReminderType> TYPES = List.of(
            ReminderType.FIRST_DISH_FIRST, ReminderType.FIRST_DISH_SECOND, ReminderType.FIRST_DISH_THIRD);
    private static final List<String> TEXT_KEYS = List.of(BotTextKeys.REMINDER_FIRST_DISH_FIRST,
            BotTextKeys.REMINDER_FIRST_DISH_SECOND, BotTextKeys.REMINDER_FIRST_DISH_THIRD);
    static final int LUNCH_FROM = 12;
    static final int LUNCH_TO = 15;

    private final UserSettingsService userSettingsService;
    private final TelegramUserService telegramUserService;
    private final CalorieTelegramBot calorieTelegramBot;
    private final CalorieTexts texts;
    private final StartUpdateHandler startUpdateHandler;
    private final SampleDishCalorieUpdateHandler sampleDishHandler;
    private final ReminderService reminderService;
    private final CalorieRemindersSettingsHandler remindersSettings;

    @Override
    public void process() {
        processAt(Instant.now());
    }

    void processAt(Instant now) {
        for (UserSettings settings : userSettingsService.findFirstDishNudgeCandidates(
                now.minus(CANDIDATE_WINDOW), MAX_NUDGES)) {
            try {
                processUser(settings, now);
            } catch (Exception e) {
                log.error("[FirstDishNudge] Error for userId={}", settings.getUserId(), e);
            }
        }
    }

    private void processUser(UserSettings settings, Instant now) {
        int hour = now.atZone(settings.getZoneId()).getHour();
        Duration age = Duration.between(settings.getCreatedAt(), now);
        int sent = settings.getFirstDishNudgeCount();
        boolean lunch = hour >= LUNCH_FROM && hour < LUNCH_TO;
        int nudge; // какое по счёту шлём: 1, 2 или 3
        if (sent >= 2) {
            if (age.compareTo(THIRD_AFTER) < 0 || !lunch) return;
            nudge = 3;
        } else if (sent > 0 || age.compareTo(SECOND_AFTER) >= 0) {
            // Первое проспали (пришёл поздно вечером, ночь) и уже завтра — сразу второе, первое не догоняем
            if (age.compareTo(SECOND_AFTER) < 0 || !lunch) return;
            nudge = 2;
        } else {
            if (age.compareTo(FIRST_AFTER) < 0) return;
            nudge = 1;
        }

        if (!reminderService.isAllowed(settings, now)) {
            return;
        }
        if (!userSettingsService.claimFirstDishNudge(settings.getUserId(), sent, nudge)) {
            return;
        }
        telegramUserService.findByAppUserIdAndBotIdentifier(settings.getUserId(), BotIdentifier.CALORIE_BOT)
                .ifPresent(tgUser -> {
                    sendNudge(settings, tgUser, nudge);
                    reminderService.recordSent(settings.getUserId(), TYPES.get(nudge - 1), now);
                });
    }

    private void sendNudge(UserSettings settings, TelegramUser tgUser, int nudge) {
        if (settings.getLanguage() == null) {
            startUpdateHandler.sendLanguageQuestion(tgUser.getTelegramId(), tgUser.getLanguageCode());
            return;
        }
        Long userId = settings.getUserId();
        calorieTelegramBot.sendReturnedMessage(tgUser.getTelegramId(), texts.get(userId, TEXT_KEYS.get(nudge - 1)),
                buildKeyboard(settings), null);
    }

    /** «Посмотреть пример» — кто ещё не смотрел; ниже всем — «🔕 Не напоминать». */
    private InlineKeyboardMarkup buildKeyboard(UserSettings settings) {
        TelegramKeyboard.TelegramKeyboardBuilder builder = TelegramKeyboard.builder();
        if (settings.getFirstDishSampleAt() == null) {
            builder.row(sampleDishHandler.buildSampleButton(texts.languageOf(settings.getUserId())));
        }
        return builder.row(remindersSettings.buildMuteButton(settings.getUserId())).build();
    }

    @Override
    public String getSchedulerName() {
        return getClass().getSimpleName();
    }
}
