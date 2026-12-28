package com.kuklin.manageapp.bots.caloriebot.report.telegram;

import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.I18nProperties;
import com.kuklin.manageapp.bots.caloriebot.report.StreakService;
import com.kuklin.manageapp.bots.caloriebot.report.dto.StreakDto;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class StreakTextsTest {

    private static final Long USER_ID = 1L;

    private final UserSettingsService settings = mock(UserSettingsService.class);
    private final StreakService streakService = mock(StreakService.class);
    private final DishService dishService = mock(DishService.class);
    private final StreakTexts streakTexts =
            new StreakTexts(new CalorieTexts(new I18nProperties(), settings), streakService, dishService);

    private static StreakDto streak(int current, int best, boolean todayLogged) {
        return new StreakDto(current, best, todayLogged, List.of());
    }

    @Test
    void noStreakNoLine() {
        assertThat(streakTexts.buildTodayLineOrNull(streak(0, 5, false), AppLanguage.RU)).isNull();
    }

    @Test
    void todayLineWithRussianPlurals() {
        assertThat(streakTexts.buildTodayLineOrNull(streak(1, 1, true), AppLanguage.RU))
                .isEqualTo("🔥 Серия: <b>1 день</b> подряд");
        assertThat(streakTexts.buildTodayLineOrNull(streak(3, 3, true), AppLanguage.RU))
                .isEqualTo("🔥 Серия: <b>3 дня</b> подряд");
        assertThat(streakTexts.buildTodayLineOrNull(streak(5, 21, true), AppLanguage.RU))
                .isEqualTo("🔥 Серия: <b>5 дней</b> подряд · рекорд 21 день");
    }

    @Test
    void nothingTodayStreakAtRisk() {
        assertThat(streakTexts.buildTodayLineOrNull(streak(4, 4, false), AppLanguage.RU))
                .startsWith("🔥 Серия <b>4 дня</b> — запиши еду или воду сегодня");
        assertThat(streakTexts.buildTodayLineOrNull(streak(1, 1, false), AppLanguage.EN))
                .startsWith("🔥 <b>1 day</b> streak — log food or water today");
    }

    @Test
    void newDishLineStartedGrownMilestone() {
        assertThat(streakTexts.buildNewDishLine(1, AppLanguage.RU)).startsWith("🔥 Первый день серии!");
        assertThat(streakTexts.buildNewDishLine(2, AppLanguage.RU)).isEqualTo("🔥 Серия: <b>2 дня</b> подряд — так держать!");
        assertThat(streakTexts.buildNewDishLine(7, AppLanguage.RU)).isEqualTo("🎉 <b>7 дней</b> подряд! Это уже привычка 💪");
        assertThat(streakTexts.buildNewDishLine(2, AppLanguage.EN)).isEqualTo("🔥 Streak: <b>2 days</b> in a row — keep it up!");
    }

    @Test
    void onlyFirstRecordOfDayGetsPraise() {
        when(settings.findLanguageCode(USER_ID)).thenReturn("ru");
        when(streakService.getCurrentStreak(USER_ID)).thenReturn(2);

        // Одно фото — два блюда, раньше сегодня ничего: похвала
        when(dishService.getTodayDishes(USER_ID)).thenReturn(List.of(new Dish(), new Dish()));
        assertThat(streakTexts.buildNewDishLineOrNull(USER_ID, 2)).contains("2 дня");

        // Третье блюдо за день — серия сегодня уже выросла, без повтора
        when(dishService.getTodayDishes(USER_ID)).thenReturn(List.of(new Dish(), new Dish(), new Dish()));
        assertThat(streakTexts.buildNewDishLineOrNull(USER_ID, 1)).isNull();
    }
}
