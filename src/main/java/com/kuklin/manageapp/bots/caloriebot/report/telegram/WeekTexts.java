package com.kuklin.manageapp.bots.caloriebot.report.telegram;

import com.kuklin.manageapp.bots.caloriebot.i18n.AbstractBotTexts;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Недельный отчёт питания текстом (раньше собирался в ListWeekUpdateHandler).
 */
@Component
public class WeekTexts extends AbstractBotTexts {
    private final UserSettingsService userSettingsService;

    public WeekTexts(CalorieTexts texts, UserSettingsService userSettingsService) {
        super(texts);
        this.userSettingsService = userSettingsService;
    }

    /**
     * Блюда по дням, итоги дня против нормы, итоги недели и вердикт по белку.
     *
     * @param fastingDays дни с отметкой «День без еды»: в средних — 0 ккал, в «дисциплину» не входят
     */
    public String buildWeekReportText(List<Dish> dishes, Set<LocalDate> fastingDays, UserNutritionProfile profile, Long userId) {
        AppLanguage language = languageOf(userId);
        StringBuilder sb = new StringBuilder();

        // Группируем по дате
        ZoneId userZone = userSettingsService.getZoneId(userId);

        Map<LocalDate, List<Dish>> byDay = dishes.stream()
                .collect(Collectors.groupingBy(d -> d.getCreated()
                                .atZone(userZone) // Переводим Instant в ZonedDateTime пользователя
                                .toLocalDate(),
                        TreeMap::new, Collectors.toList()));
        int foodDays = byDay.size();
        // Одни отметки без блюд — отчёт пустой, как и раньше. Есть блюда за день — отметка не действует
        if (foodDays > 0) fastingDays.forEach(day -> byDay.putIfAbsent(day, List.of()));

        int normCalories = profile.getCaloriesNormPerDay() != null ? profile.getCaloriesNormPerDay() : 0;

        sb.append(texts.get(language, BotTextKeys.WEEK_TITLE)).append("\n");
        sb.append("⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯\n\n");

        int successfulDays = 0;
        int totalCalories = 0, totalP = 0, totalF = 0, totalC = 0;

        for (Map.Entry<LocalDate, List<Dish>> entry : byDay.entrySet()) {
            LocalDate day = entry.getKey();
            List<Dish> dayDishes = entry.getValue();

            int dayCals = 0, dayP = 0, dayF = 0, dayC = 0;

            sb.append("📅 <b>").append(day).append("</b>\n");
            if (dayDishes.isEmpty()) {
                sb.append(texts.get(language, BotTextKeys.FASTING_DIARY_LINE)).append("\n\n");
                continue;
            }

            for (Dish dish : dayDishes) {
                sb.append("▫️ <i>").append(dish.getName()).append("</i>\n");
                // Детализация блюда: Ккал и БЖУ без смайликов
                sb.append("  ").append(texts.get(language, BotTextKeys.WEEK_DISH_MACROS,
                        String.valueOf(dish.getCalories()), String.valueOf(dish.getProteins()),
                        String.valueOf(dish.getFats()), String.valueOf(dish.getCarbohydrates()))).append("\n");

                dayCals += dish.getCalories();
                dayP += dish.getProteins();
                dayF += dish.getFats();
                dayC += dish.getCarbohydrates();
            }

            boolean isExceeded = normCalories > 0 && dayCals > normCalories;
            String dayStatusEmoji = isExceeded ? "🔴" : "🟢";
            if (!isExceeded) successfulDays++;

            sb.append(texts.get(language, BotTextKeys.WEEK_DAY_TOTAL, dayStatusEmoji)).append("\n");
            sb.append(texts.get(language, BotTextKeys.WEEK_DAY_CALORIES,
                    String.valueOf(dayCals), String.valueOf(normCalories)));

            if (isExceeded) {
                sb.append(" ⚠️ (+").append(dayCals - normCalories).append(")");
            }

            sb.append("\n").append(texts.get(language, BotTextKeys.WEEK_DAY_MACROS,
                    String.valueOf(dayP), String.valueOf(dayF), String.valueOf(dayC))).append("\n\n");

            totalCalories += dayCals;
            totalP += dayP; totalF += dayF; totalC += dayC;
        }

        // Блок итоговой статистики за весь период
        sb.append("⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯\n");
        sb.append(texts.get(language, BotTextKeys.WEEK_SUMMARY_TITLE)).append("\n\n");

        // Число дней — числом: в английском от него зависит «day» / «days»
        sb.append(texts.get(language, BotTextKeys.WEEK_DISCIPLINE, successfulDays, foodDays)).append("\n");

        if (!byDay.isEmpty()) {
            sb.append(texts.get(language, BotTextKeys.WEEK_AVERAGE, String.valueOf(totalCalories / byDay.size())))
                    .append("\n");
        }

        sb.append("\n").append(texts.get(language, BotTextKeys.WEEK_BALANCE,
                String.valueOf(totalCalories), String.valueOf(totalP), String.valueOf(totalF), String.valueOf(totalC)))
                .append("\n\n");

        sb.append(texts.get(language, BotTextKeys.WEEK_VERDICT, getMacroVerdict(totalP, profile, byDay.size(), language)));

        return sb.toString();
    }

    private String getMacroVerdict(int proteins, UserNutritionProfile profile, int days, AppLanguage language) {
        if (days == 0 || profile.getProteinsNormGramsPerDay() == null) {
            return texts.get(language, BotTextKeys.WEEK_VERDICT_NO_DATA);
        }

        int avgP = proteins / days;
        int normP = profile.getProteinsNormGramsPerDay();

        if (avgP < normP * 0.8) return texts.get(language, BotTextKeys.WEEK_VERDICT_LOW_PROTEIN);
        if (avgP > normP * 1.2) return texts.get(language, BotTextKeys.WEEK_VERDICT_HIGH_PROTEIN);

        return texts.get(language, BotTextKeys.WEEK_VERDICT_BALANCED);
    }
}
