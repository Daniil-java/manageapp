package com.kuklin.manageapp.bots.caloriebot.report;

import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService;
import com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfileService;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryPraises.DayFacts;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryPraises.Praise;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryPraises.WeekFacts;
import com.kuklin.manageapp.bots.caloriebot.report.pdf.HtmlPdfRenderer;
import com.kuklin.manageapp.bots.caloriebot.water.WaterEntryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Картинка-итог (templates/summarycard.html → PNG 1080×1350): калории и БЖУ против нормы, 1–3 похвалы
 * ({@link SummaryPraises}) и две плашки. Два вида:
 * <ul>
 *     <li>итог дня — Premium в вечерних итогах (DailySummarySchedulerProcessor), вместо сухого экрана «Сегодня»;</li>
 *     <li>итоги первой недели — всем, утром 8-го дня (FirstWeekReminder): средние по дням с записями.</li>
 * </ul>
 * Стиль и полоски — как у карточки «Поделиться днём» (DayCardService), но без реферальной ссылки: картинка личная.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SummaryCardService {
    static final String TEMPLATE_PATH = "templates/summarycard.html";
    public static final int WEEK_DAYS = 7;

    private final DishService dishService;
    private final UserNutritionProfileService userNutritionProfileService;
    private final StreakService streakService;
    private final WaterEntryService waterEntryService;
    private final FastingDayService fastingDayService;
    private final CalorieTexts texts;

    /** Что рисуется на картинке, уже на языке пользователя (кроме чисел). */
    record CardData(String title, String date, int calories, String norm, Integer caloriesNorm,
                    int proteins, int fats, int carbs, Integer proteinsNorm, Integer fatsNorm, Integer carbsNorm,
                    List<Praise> praises, String chipLeft, String chipRight) {
    }

    /** Итог дня date; null — блюд нет или не удалось отрисовать. */
    public byte[] buildDayCardOrNull(Long userId, LocalDate date) {
        List<Dish> dishes = dishService.getDishesForDate(userId, date);
        if (dishes.isEmpty()) return null;
        UserNutritionProfile profile = userNutritionProfileService.getOrCreateProfile(userId);
        AppLanguage language = texts.languageOf(userId);
        int streak = streakService.getStreakEndingAt(userId, date);
        int calories = sum(dishes, Dish::getCalories);
        int proteins = sum(dishes, Dish::getProteins);

        int water = waterEntryService.getTotalForDate(userId, date);
        DayFacts facts = new DayFacts(calories, proteins, profile.getCaloriesNormPerDay(),
                profile.getProteinsNormGramsPerDay(), dishes.size(), streak, water, profile.getWaterTargetMlPerDay());
        // Серия обычно уже в похвалах — плашка показывает воду; воды не записано — серию
        String chipLeft = water > 0
                ? "💧 " + texts.get(language, BotTextKeys.SUMMARY_DAY_WATER, String.valueOf(water))
                : "🔥 " + texts.get(language, BotTextKeys.CARD_STREAK, streak);
        boolean hasNorm = hasNorm(profile.getCaloriesNormPerDay());
        CardData data = new CardData(
                texts.get(language, BotTextKeys.SUMMARY_DAY_TITLE),
                DateTimeFormatter.ofPattern("d MMMM", language.getLocale()).format(date),
                calories,
                hasNorm ? texts.get(language, BotTextKeys.CARD_OF_NORM, profile.getCaloriesNormPerDay())
                        : texts.get(language, BotTextKeys.CARD_NO_NORM),
                profile.getCaloriesNormPerDay(),
                proteins, sum(dishes, Dish::getFats), sum(dishes, Dish::getCarbohydrates),
                profile.getProteinsNormGramsPerDay(), profile.getFatsNormGramsPerDay(), profile.getCarbsNormGramsPerDay(),
                SummaryPraises.findDayPraises(facts),
                chipLeft,
                "🍽 " + texts.get(language, BotTextKeys.CARD_DISHES, dishes.size()));
        return renderOrNull(data, language);
    }

    /**
     * Итоги недели [from, from + 6]; null — записей в эти дни нет или не удалось отрисовать.
     * Средние — по дням с записями: день без записей — «не вёл», а не «съел 0 ккал».
     * Отмеченный «День без еды» — 0 ккал в средних, но в похвалы (дни, серия) не входит: за голодание не хвалим.
     */
    public byte[] buildWeekCardOrNull(Long userId, LocalDate from) {
        List<Dish> all = new ArrayList<>();
        Set<LocalDate> loggedDays = new HashSet<>();
        for (int i = 0; i < WEEK_DAYS; i++) {
            LocalDate day = from.plusDays(i);
            List<Dish> dishes = dishService.getDishesForDate(userId, day);
            if (!dishes.isEmpty()) loggedDays.add(day);
            all.addAll(dishes);
        }
        if (loggedDays.isEmpty()) return null;
        UserNutritionProfile profile = userNutritionProfileService.getOrCreateProfile(userId);
        AppLanguage language = texts.languageOf(userId);
        int days = loggedDays.size();
        int fastingDays = (int) fastingDayService.findMarkedDays(userId, from, from.plusDays(WEEK_DAYS - 1)).stream()
                .filter(day -> !loggedDays.contains(day)).count();
        int averageDays = days + fastingDays;
        int avgCalories = sum(all, Dish::getCalories) / averageDays;
        int avgProteins = sum(all, Dish::getProteins) / averageDays;
        int bestStreak = findBestStreak(loggedDays);

        WeekFacts facts = new WeekFacts(days, WEEK_DAYS, avgCalories, avgProteins, profile.getCaloriesNormPerDay(),
                profile.getProteinsNormGramsPerDay(), bestStreak, all.size());
        DateTimeFormatter dayFormat = DateTimeFormatter.ofPattern("d MMMM", language.getLocale());
        boolean hasNorm = hasNorm(profile.getCaloriesNormPerDay());
        CardData data = new CardData(
                texts.get(language, BotTextKeys.SUMMARY_WEEK_TITLE),
                dayFormat.format(from) + " — " + dayFormat.format(from.plusDays(WEEK_DAYS - 1)),
                avgCalories,
                hasNorm ? texts.get(language, BotTextKeys.SUMMARY_WEEK_AVERAGE_NORM, String.valueOf(profile.getCaloriesNormPerDay()))
                        : texts.get(language, BotTextKeys.SUMMARY_WEEK_AVERAGE),
                profile.getCaloriesNormPerDay(),
                avgProteins, sum(all, Dish::getFats) / averageDays, sum(all, Dish::getCarbohydrates) / averageDays,
                profile.getProteinsNormGramsPerDay(), profile.getFatsNormGramsPerDay(), profile.getCarbsNormGramsPerDay(),
                SummaryPraises.findWeekPraises(facts),
                // «N из 7 дней» обычно уже в похвалах — плашка показывает лучшую серию; иначе — дни
                days >= SummaryPraises.WEEK_MIN_DAYS
                        ? "🔥 " + texts.get(language, BotTextKeys.CARD_STREAK, bestStreak)
                        : "📅 " + texts.get(language, BotTextKeys.SUMMARY_WEEK_DAYS, String.valueOf(days), String.valueOf(WEEK_DAYS)),
                "🍽 " + texts.get(language, BotTextKeys.CARD_DISHES, all.size()));
        return renderOrNull(data, language);
    }

    private byte[] renderOrNull(CardData data, AppLanguage language) {
        String html = fillTemplateOrNull(data, language);
        return html == null ? null : HtmlPdfRenderer.renderPngOrNull(html,
                getClass().getResource(DayCardService.IMAGES_BASE_URL).toString());
    }

    String fillTemplateOrNull(CardData data, AppLanguage language) {
        String template = DayCardService.getCachedResourceOrNull(TEMPLATE_PATH);
        String mascot = DayCardService.getCachedResourceOrNull(DayCardService.MASCOT_PATH);
        if (template == null || mascot == null) return null;
        String gram = texts.get(language, BotTextKeys.COMMON_UNIT_GRAM);
        String macros = DayCardService.buildMacroRow(texts.get(language, BotTextKeys.MACRO_LABEL_PROTEINS), data.proteins(), data.proteinsNorm(), gram, "p")
                + DayCardService.buildMacroRow(texts.get(language, BotTextKeys.MACRO_LABEL_FATS), data.fats(), data.fatsNorm(), gram, "f")
                + DayCardService.buildMacroRow(texts.get(language, BotTextKeys.MACRO_LABEL_CARBS), data.carbs(), data.carbsNorm(), gram, "c");
        StringBuilder praises = new StringBuilder();
        for (Praise praise : data.praises()) {
            praises.append("<div class=\"praise\">")
                    .append(esc(texts.get(language, praise.key(), praise.args().toArray())))
                    .append("</div>");
        }
        return template
                .replace("{{LANG}}", language.getCode())
                .replace("{{TITLE}}", esc(data.title()))
                .replace("{{DATE}}", esc(data.date()))
                .replace("{{MASCOT}}", mascot.replace("<svg ", "<svg width=\"120\" height=\"113\" "))
                .replace("{{KCAL}}", String.valueOf(data.calories()))
                .replace("{{KCAL_UNIT}}", esc(texts.get(language, BotTextKeys.COMMON_UNIT_KCAL)))
                .replace("{{NORM}}", esc(data.norm()))
                .replace("{{KCAL_BAR}}", hasNorm(data.caloriesNorm())
                        ? "<div class=\"track\"><div class=\"fill\" style=\"width: "
                        + DayCardService.getBarPercent(data.calories(), data.caloriesNorm()) + "%\"></div></div>"
                        : "")
                .replace("{{MACROS}}", macros)
                .replace("{{PRAISES_TITLE}}", esc(texts.get(language, BotTextKeys.SUMMARY_PRAISES_TITLE)))
                .replace("{{PRAISES}}", praises.toString())
                .replace("{{CHIP_LEFT}}", esc(data.chipLeft()))
                .replace("{{CHIP_RIGHT}}", esc(data.chipRight()))
                .replace(DayCardService.EMOJI_VARIATION, "");
    }

    /** Самая длинная серия дней подряд среди дней с записями. */
    static int findBestStreak(Set<LocalDate> days) {
        int best = 0;
        for (LocalDate day : days) {
            if (days.contains(day.minusDays(1))) continue; // не начало серии
            int run = 1;
            while (days.contains(day.plusDays(run))) run++;
            best = Math.max(best, run);
        }
        return best;
    }

    private static boolean hasNorm(Integer norm) {
        return norm != null && norm > 0;
    }

    private static int sum(List<Dish> dishes, java.util.function.Function<Dish, Integer> value) {
        return dishes.stream().map(value).filter(java.util.Objects::nonNull).mapToInt(Integer::intValue).sum();
    }

    private static String esc(String text) {
        return DayCardService.esc(text);
    }
}
