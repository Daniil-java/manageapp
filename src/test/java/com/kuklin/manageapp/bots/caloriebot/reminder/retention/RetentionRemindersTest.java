package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.dish.telegram.RepeatDishCalorieUpdateHandler;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.I18nProperties;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfileService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryCardService;
import com.kuklin.manageapp.bots.caloriebot.report.dto.StreakDto;
import com.kuklin.manageapp.bots.caloriebot.subscription.telegram.PremiumOfferButtons;
import com.kuklin.manageapp.payment.services.UserSubscriptionService;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.bots.caloriebot.settings.telegram.CalorieRemindersSettingsHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Условия и тексты напоминаний первых дней, серии и возврата. Пояс пользователя — UTC, «сегодня» — 30.11.2026. */
class RetentionRemindersTest {

    private static final Long USER_ID = 7L;
    private static final Long CHAT_ID = 700L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);

    private final UserSettingsService settingsService = mock(UserSettingsService.class);
    private final CalorieTexts texts = new CalorieTexts(new I18nProperties(), settingsService);
    private final CalorieTelegramBot bot = mock(CalorieTelegramBot.class);
    private final ReminderService reminderService = mock(ReminderService.class);
    private final CalorieRemindersSettingsHandler remindersSettings = mock(CalorieRemindersSettingsHandler.class);

    private UserSettings settings;
    private final java.util.Set<LocalDate> fastingDays = new java.util.HashSet<>();
    private List<Dish> today = List.of();
    private List<Dish> yesterday = List.of();
    private Instant lastDish;
    private StreakDto streak = new StreakDto(0, 0, false, List.of());

    @BeforeEach
    void setUp() {
        when(settingsService.findLanguageCode(USER_ID)).thenReturn("ru");
        settings = new UserSettings().setUserId(USER_ID).setTimezoneId("UTC");
        when(remindersSettings.buildMuteButton(USER_ID)).thenReturn(new InlineKeyboardButton("mute"));
    }

    private RetentionContext at(int hour) {
        Instant now = TODAY.atTime(hour, 10).toInstant(ZoneOffset.UTC);
        return new RetentionContext(settings, CHAT_ID, now, today, lastDish, () -> yesterday, () -> streak,
                fastingDays::contains);
    }

    /** Под напоминанием — последней строкой «🔕 Не напоминать». */
    static boolean hasMuteButton(InlineKeyboardMarkup keyboard) {
        List<List<InlineKeyboardButton>> rows = keyboard.getKeyboard();
        return rows.get(rows.size() - 1).get(0).getText().equals("mute");
    }

    private static Instant dayAt(LocalDate day, int hour) {
        return day.atTime(hour, 0).toInstant(ZoneOffset.UTC);
    }

    private static Dish dish(long id, String name, int calories, Instant created) {
        return new Dish().setId(id).setName(name).setCalories(calories).setCreated(created);
    }

    @Nested
    class SecondDay {
        private final RepeatDishCalorieUpdateHandler repeatHandler = mock(RepeatDishCalorieUpdateHandler.class);
        private final SecondDayReminder reminder = new SecondDayReminder(bot, texts, repeatHandler, reminderService, remindersSettings);

        @BeforeEach
        void firstDishYesterday() {
            settings.setFirstDishFollowUpAt(dayAt(TODAY.minusDays(1), 13));
            yesterday = List.of(
                    dish(2, "Гречка с курицей", 520, dayAt(TODAY.minusDays(1), 13)),
                    dish(1, "Овсянка с бананом", 410, dayAt(TODAY.minusDays(1), 8)),
                    dish(3, "Йогурт", 120, dayAt(TODAY.minusDays(1), 17)));
            when(repeatHandler.buildRepeatCallback(anyLong())).thenAnswer(inv -> "/repeatdish " + inv.getArgument(0));
        }

        @Test
        void morningAfterFirstDayIsDue() {
            assertThat(reminder.isDue(at(9))).isTrue();
            assertThat(reminder.isDue(at(8))).isFalse();
            assertThat(reminder.isDue(at(12))).isFalse();
        }

        @Test
        void notDueWhenAlreadyLoggedToday() {
            today = List.of(dish(9, "Кофе", 50, dayAt(TODAY, 8)));

            assertThat(reminder.isDue(at(10))).isFalse();
        }

        @Test
        void notDueOnThirdDayOrTwice() {
            settings.setFirstDishFollowUpAt(dayAt(TODAY.minusDays(2), 13));
            assertThat(reminder.isDue(at(10))).isFalse();

            settings.setFirstDishFollowUpAt(dayAt(TODAY.minusDays(1), 13));
            when(reminderService.hasSent(USER_ID, ReminderType.SECOND_DAY, Instant.EPOCH)).thenReturn(true);
            assertThat(reminder.isDue(at(10))).isFalse();
        }

        @Test
        void textWithYesterdayTotalsAndRepeatButtonsForEarliestDishes() {
            reminder.send(at(10));

            verify(bot).sendReturnedMessage(eq(CHAT_ID),
                    argThat((String text) -> text.contains("Вчера ты записал 3 блюда, 1050 ккал")
                            && text.contains("запишу в одно касание")),
                    argThat((InlineKeyboardMarkup keyboard) -> {
                        List<InlineKeyboardButton> buttons = keyboard.getKeyboard().stream().flatMap(List::stream).toList();
                        return buttons.size() == 3
                                && buttons.get(0).getText().equals("🔁 Как вчера: Овсянка с бананом")
                                && buttons.get(0).getCallbackData().equals("/repeatdish 1")
                                && buttons.get(1).getCallbackData().equals("/repeatdish 2")
                                && buttons.get(2).getText().equals("mute");
                    }),
                    isNull());
        }

        @Test
        void longNameIsShortened() {
            assertThat(SecondDayReminder.getShortName("Салат из свежих овощей с оливковым маслом"))
                    .hasSize(SecondDayReminder.MAX_NAME_LENGTH).endsWith("…");
        }
    }

    @Nested
    class FirstDayEvening {
        private final UserNutritionProfileService profileService = mock(UserNutritionProfileService.class);
        private final FirstDayEveningReminder reminder = new FirstDayEveningReminder(bot, texts, profileService, reminderService, remindersSettings);

        @BeforeEach
        void firstDishToday() {
            settings.setFirstDishFollowUpAt(dayAt(TODAY, 13));
            today = List.of(dish(1, "Суп", 450, dayAt(TODAY, 13)));
            when(profileService.getOrCreateProfile(USER_ID)).thenReturn(mock(UserNutritionProfile.class));
        }

        @Test
        void eveningOfFirstDayIsDue() {
            assertThat(reminder.isDue(at(18))).isTrue();
            assertThat(reminder.isDue(at(17))).isFalse();
            assertThat(reminder.isDue(at(21))).isFalse();
        }

        @Test
        void fullDayIsNotDue() {
            today = List.of(dish(1, "a", 1, null), dish(2, "b", 1, null), dish(3, "c", 1, null));

            assertThat(reminder.isDue(at(19))).isFalse();
        }

        @Test
        void textWithNormWhenProfileFilled() {
            UserNutritionProfile profile = mock(UserNutritionProfile.class);
            when(profile.getCaloriesNormPerDay()).thenReturn(2000);
            when(profileService.getOrCreateProfile(USER_ID)).thenReturn(profile);
            when(profileService.checkTargetCalculateParams(profile)).thenReturn(true);

            reminder.send(at(19));

            verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("🌙 Первый день в дневнике: 1 приём пищи, 450 из 2000 ккал"), argThat(RetentionRemindersTest::hasMuteButton), isNull());
        }

        @Test
        void textWithoutNorm() {
            reminder.send(at(19));

            verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("🌙 Первый день в дневнике: 1 приём пищи, 450 ккал"), argThat(RetentionRemindersTest::hasMuteButton), isNull());
        }
    }

    @Nested
    class FirstWeek {
        private final DishService dishService = mock(DishService.class);
        private final SummaryCardService summaryCardService = mock(SummaryCardService.class);
        private final UserSubscriptionService subscriptionService = mock(UserSubscriptionService.class);
        private final PremiumOfferButtons premiumOfferButtons = mock(PremiumOfferButtons.class);
        private final FirstWeekReminder reminder = new FirstWeekReminder(bot, texts, dishService, summaryCardService,
                subscriptionService, premiumOfferButtons, reminderService);

        @BeforeEach
        void firstDishWeekAgo() {
            settings.setFirstDishFollowUpAt(dayAt(TODAY.minusDays(7), 13));
            when(dishService.countDishDaysBetween(eq(USER_ID), any(), any(), any())).thenReturn(5L);
            when(premiumOfferButtons.buildPremiumButton(any())).thenReturn(new InlineKeyboardButton("premium"));
        }

        @Test
        void morningOfEighthDayIsDue() {
            assertThat(reminder.isDue(at(9))).isTrue();
            assertThat(reminder.isDue(at(12))).isFalse();

            settings.setFirstDishFollowUpAt(dayAt(TODAY.minusDays(6), 13));
            assertThat(reminder.isDue(at(9))).isFalse();
        }

        @Test
        void almostEmptyWeekIsNotDue() {
            when(dishService.countDishDaysBetween(eq(USER_ID), any(), any(), any())).thenReturn(1L);

            assertThat(reminder.isDue(at(10))).isFalse();
        }

        @Test
        void weekCountedFromFirstDayTillToday() {
            reminder.isDue(at(10));

            verify(dishService).countDishDaysBetween(eq(USER_ID), any(),
                    eq(dayAt(TODAY.minusDays(7), 0)), eq(dayAt(TODAY, 0)));
        }

        @Test
        void freeUserGetsPictureWithPremiumOffer() {
            when(summaryCardService.buildWeekCardOrNull(USER_ID, TODAY.minusDays(7))).thenReturn(new byte[]{1});

            reminder.send(at(10));

            verify(bot).sendPhotoMessage(eq(CHAT_ID), any(byte[].class), eq("first-week.png"),
                    argThat((String caption) -> caption.contains("Первая неделя") && caption.contains("💎 В Premium")),
                    notNull());
        }

        @Test
        void premiumUserGetsPictureWithoutOffer() {
            when(subscriptionService.hasActiveSubscription(eq(USER_ID), any())).thenReturn(true);
            when(summaryCardService.buildWeekCardOrNull(USER_ID, TODAY.minusDays(7))).thenReturn(new byte[]{1});

            reminder.send(at(10));

            verify(bot).sendPhotoMessage(eq(CHAT_ID), any(byte[].class), eq("first-week.png"),
                    argThat((String caption) -> !caption.contains("Premium")), isNull());
        }

        @Test
        void pictureFailureSendsTextOnly() {
            reminder.send(at(10));

            verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("🎉 Первая неделя"), notNull(), isNull());
        }
    }

    @Nested
    class StreakAtRisk {
        private final StreakAtRiskReminder reminder = new StreakAtRiskReminder(bot, texts, reminderService, remindersSettings);

        @Test
        void eveningWithStreakAndEmptyDayIsDue() {
            streak = new StreakDto(4, 4, false, List.of());

            assertThat(reminder.isDue(at(19))).isTrue();
            assertThat(reminder.isDue(at(18))).isFalse();
            assertThat(reminder.isDue(at(22))).isFalse();
        }

        @Test
        void waterTodayOrShortStreakIsNotDue() {
            streak = new StreakDto(4, 4, true, List.of());
            assertThat(reminder.isDue(at(20))).isFalse();

            streak = new StreakDto(1, 3, false, List.of());
            assertThat(reminder.isDue(at(20))).isFalse();
        }

        @Test
        void onceADay() {
            streak = new StreakDto(4, 4, false, List.of());
            when(reminderService.hasSent(USER_ID, ReminderType.STREAK_AT_RISK, dayAt(TODAY, 0))).thenReturn(true);

            assertThat(reminder.isDue(at(20))).isFalse();
        }

        @Test
        void text() {
            streak = new StreakDto(5, 5, false, List.of());

            reminder.send(at(20));

            verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("🔥 Серия <b>5 дней</b> под угрозой"), argThat(RetentionRemindersTest::hasMuteButton), isNull());
        }
    }

    @Nested
    class Comeback {
        private final DishService dishService = mock(DishService.class);
        private final ComebackDayReminder dayReminder = new ComebackDayReminder(bot, texts, reminderService, remindersSettings);
        private final ComebackLongReminder longReminder = new ComebackLongReminder(bot, texts, dishService, reminderService, remindersSettings);

        @Test
        void missedYesterdayIsDueAtLunch() {
            lastDish = dayAt(TODAY.minusDays(2), 20);

            assertThat(dayReminder.isDue(at(12))).isTrue();
            assertThat(dayReminder.isDue(at(15))).isFalse();
            assertThat(longReminder.isDue(at(12))).isFalse();
        }

        /** Вчера отмечено «День без еды» — упрекать пропуском нельзя. */
        @Test
        void fastingYesterdayIsNotDue() {
            fastingDays.add(TODAY.minusDays(1));
            lastDish = dayAt(TODAY.minusDays(2), 20);
            assertThat(dayReminder.isDue(at(12))).isFalse();
            lastDish = dayAt(TODAY.minusDays(4), 20);
            assertThat(longReminder.isDue(at(12))).isFalse();
        }

        /** Кнопка несёт дату: нажатие после полуночи отметит день из сообщения. */
        @Test
        void fastingButtonMarksYesterday() {
            lastDish = dayAt(TODAY.minusDays(2), 20);
            dayReminder.send(at(12));

            verify(bot).sendReturnedMessage(eq(CHAT_ID), anyString(), argThat((InlineKeyboardMarkup k) ->
                    k.getKeyboard().get(0).get(0).getCallbackData().equals("/fasting s " + TODAY.minusDays(1))), isNull());
        }

        @Test
        void loggedYesterdayIsNotDue() {
            lastDish = dayAt(TODAY.minusDays(1), 20);

            assertThat(dayReminder.isDue(at(12))).isFalse();
        }

        @Test
        void oncePerAbsence() {
            lastDish = dayAt(TODAY.minusDays(2), 20);
            when(reminderService.hasSent(USER_ID, ReminderType.COMEBACK_DAY, lastDish)).thenReturn(true);

            assertThat(dayReminder.isDue(at(12))).isFalse();
        }

        @Test
        void absentFourOrFiveDaysGetsLongComeback() {
            lastDish = dayAt(TODAY.minusDays(4), 9);
            assertThat(longReminder.isDue(at(13))).isTrue();

            lastDish = dayAt(TODAY.minusDays(5), 9);
            assertThat(longReminder.isDue(at(13))).isTrue();

            lastDish = dayAt(TODAY.minusDays(3), 9);
            assertThat(longReminder.isDue(at(13))).isFalse();

            lastDish = dayAt(TODAY.minusDays(6), 9);
            assertThat(longReminder.isDue(at(13))).isFalse();
        }

        @Test
        void longComebackMentionsDiaryAndBestStreak() {
            lastDish = dayAt(TODAY.minusDays(4), 9);
            when(dishService.findDishDays(eq(USER_ID), any()))
                    .thenReturn(List.of(TODAY.minusDays(4), TODAY.minusDays(5), TODAY.minusDays(6)));
            streak = new StreakDto(0, 3, false, List.of());

            longReminder.send(at(13));

            verify(bot).sendReturnedMessage(eq(CHAT_ID),
                    startsWith("📒 Твой дневник на месте — 3 дня с записями, рекорд — 3 дня подряд."),
                    argThat(RetentionRemindersTest::hasMuteButton), isNull());
        }

        @Test
        void longComebackWithoutStreakWorthMentioning() {
            lastDish = dayAt(TODAY.minusDays(4), 9);
            when(dishService.findDishDays(eq(USER_ID), any())).thenReturn(List.of(TODAY.minusDays(4)));
            streak = new StreakDto(0, 1, false, List.of());

            longReminder.send(at(13));

            verify(bot).sendReturnedMessage(eq(CHAT_ID), startsWith("📒 Твой дневник на месте — 1 день с записями.\n"), argThat(RetentionRemindersTest::hasMuteButton), isNull());
        }
    }
}
