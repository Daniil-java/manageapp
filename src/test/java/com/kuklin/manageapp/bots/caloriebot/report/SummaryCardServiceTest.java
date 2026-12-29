package com.kuklin.manageapp.bots.caloriebot.report;

import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.I18nProperties;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfileService;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.bots.caloriebot.water.WaterEntryService;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SummaryCardServiceTest {

    private static final long USER_ID = 7L;
    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);

    private final DishService dishService = mock(DishService.class);
    private final UserNutritionProfileService profileService = mock(UserNutritionProfileService.class);
    private final UserSettingsService settingsService = mock(UserSettingsService.class);
    private final StreakService streakService = mock(StreakService.class);
    private final WaterEntryService waterService = mock(WaterEntryService.class);

    private SummaryCardService buildService(String language) {
        when(settingsService.findLanguageCode(USER_ID)).thenReturn(language);
        when(profileService.getOrCreateProfile(USER_ID)).thenReturn(new UserNutritionProfile()
                .setCaloriesNormPerDay(2000).setProteinsNormGramsPerDay(120)
                .setFatsNormGramsPerDay(70).setCarbsNormGramsPerDay(240).setWaterTargetMlPerDay(2000));
        return new SummaryCardService(dishService, profileService, streakService, waterService, mock(com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService.class),
                new CalorieTexts(new I18nProperties(), settingsService));
    }

    private static Dish dish(int calories, int proteins, int fats, int carbs) {
        return new Dish().setUserId(USER_ID).setName("Блюдо").setCalories(calories)
                .setProteins(proteins).setFats(fats).setCarbohydrates(carbs);
    }

    @Test
    void noDishesNoDayCard() {
        assertThat(buildService("ru").buildDayCardOrNull(USER_ID, DAY)).isNull();
    }

    @Test
    void dayCardIsRenderedWithPraises() throws IOException {
        SummaryCardService service = buildService("ru");
        when(dishService.getDishesForDate(USER_ID, DAY)).thenReturn(List.of(
                dish(520, 32, 18, 55), dish(780, 45, 30, 70), dish(650, 40, 15, 95)));
        when(streakService.getStreakEndingAt(USER_ID, DAY)).thenReturn(5);
        when(waterService.getTotalForDate(USER_ID, DAY)).thenReturn(2250);

        byte[] png = service.buildDayCardOrNull(USER_ID, DAY);

        assertSize(png);
        savePreview("summary-day-ru.png", png);
    }

    @Test
    void dayTemplateGetsPraisesAndNoPlaceholdersLeft() {
        SummaryCardService service = buildService("ru");
        SummaryCardService.CardData data = new SummaryCardService.CardData("Итог дня", "30 ноября", 1950,
                "из 2000 ккал по норме", 2000, 117, 63, 220, 120, 70, 240,
                List.of(new SummaryPraises.Praise("praise.day.calories", List.of("1950", "2000")),
                        new SummaryPraises.Praise("praise.day.streak", List.of(5))),
                "🔥 5 дней подряд", "🍽 3 блюда");

        String html = service.fillTemplateOrNull(data, com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage.RU);

        assertThat(html)
                .contains("🎯 Калории в норме: 1950 из 2000")
                .contains("5 дней подряд — так держать")
                .contains("Чем можно гордиться")
                .doesNotContain("{{", "️");
    }

    @Test
    void weekCardAveragesOverLoggedDays() throws IOException {
        SummaryCardService service = buildService("en");
        when(dishService.getDishesForDate(eq(USER_ID), any())).thenReturn(List.of());
        // Записи в 5 дней из 7, третий и шестой — пустые
        for (int i : new int[]{0, 1, 3, 4, 6}) {
            when(dishService.getDishesForDate(USER_ID, DAY.plusDays(i)))
                    .thenReturn(List.of(dish(900, 50, 30, 100), dish(1100, 60, 40, 120)));
        }

        byte[] png = service.buildWeekCardOrNull(USER_ID, DAY);

        assertSize(png);
        savePreview("summary-week-en.png", png);
    }

    @Test
    void emptyWeekNoCard() {
        SummaryCardService service = buildService("ru");
        when(dishService.getDishesForDate(eq(USER_ID), any())).thenReturn(List.of());

        assertThat(service.buildWeekCardOrNull(USER_ID, DAY)).isNull();
    }

    @Test
    void bestStreakAmongDays() {
        assertThat(SummaryCardService.findBestStreak(Set.of(DAY, DAY.plusDays(1), DAY.plusDays(3),
                DAY.plusDays(4), DAY.plusDays(5)))).isEqualTo(3);
        assertThat(SummaryCardService.findBestStreak(Set.of(DAY))).isEqualTo(1);
    }

    private static void assertSize(byte[] png) throws IOException {
        assertThat(png).isNotNull();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(1080);
        assertThat(image.getHeight()).isEqualTo(1350);
    }

    /** Не проверка, а превью: с -Dreport.preview.dir кладёт картинку в эту папку. */
    private static void savePreview(String name, byte[] png) throws IOException {
        String dir = System.getProperty("report.preview.dir");
        if (dir == null) return;
        Files.createDirectories(Path.of(dir));
        Files.write(Path.of(dir, name), png);
    }
}
