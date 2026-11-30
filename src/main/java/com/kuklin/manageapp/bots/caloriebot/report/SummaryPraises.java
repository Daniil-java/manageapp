package com.kuklin.manageapp.bots.caloriebot.report;

import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;

import java.util.ArrayList;
import java.util.List;

/**
 * Похвалы для картинки-итога: по правилам, без ИИ — бесплатно, мгновенно и без выдумок. Каждое правило — честный
 * факт о дне или неделе («белок в норме», «5 из 7 дней»). Идут по важности, на картинке — первые {@link #MAX_PRAISES};
 * не подошло ни одно — одна общая («день записан»), чтобы блок не был пустым.
 */
public final class SummaryPraises {
    static final int MAX_PRAISES = 3;
    /** «В норме» по калориям — отклонение не больше этой доли от нормы. */
    static final double CALORIES_TOLERANCE = 0.10;
    /** Белка хватило — не меньше этой доли от нормы. */
    static final double PROTEIN_ENOUGH = 0.90;
    static final int MIN_STREAK = 2;
    static final int FULL_DAY_DISHES = 3;
    static final int WEEK_MIN_DAYS = 5;
    static final int WEEK_MIN_STREAK = 3;
    static final int WEEK_MIN_DISHES = 10;

    private SummaryPraises() {
    }

    /** Похвала: ключ текста и аргументы (числа для склонения — int, остальное — строки). */
    public record Praise(String key, List<Object> args) {
        static Praise of(String key, Object... args) {
            return new Praise(key, List.of(args));
        }
    }

    /** Факты дня. Нормы — null, если профиль не заполнен. */
    public record DayFacts(int calories, int proteins, Integer caloriesNorm, Integer proteinsNorm,
                           int dishes, int streak, int waterMl, Integer waterTargetMl) {
    }

    /** Факты недели: средние — по дням с записями. */
    public record WeekFacts(int daysLogged, int daysTotal, int avgCalories, int avgProteins,
                            Integer caloriesNorm, Integer proteinsNorm, int bestStreak, int dishes) {
    }

    public static List<Praise> findDayPraises(DayFacts f) {
        List<Praise> praises = new ArrayList<>();
        if (isOnTarget(f.calories(), f.caloriesNorm())) {
            praises.add(Praise.of(BotTextKeys.PRAISE_DAY_CALORIES, String.valueOf(f.calories()), String.valueOf(f.caloriesNorm())));
        }
        if (f.streak() >= MIN_STREAK) {
            praises.add(Praise.of(BotTextKeys.PRAISE_DAY_STREAK, f.streak()));
        }
        if (isEnough(f.proteins(), f.proteinsNorm())) {
            praises.add(Praise.of(BotTextKeys.PRAISE_DAY_PROTEIN));
        }
        if (f.waterTargetMl() != null && f.waterTargetMl() > 0 && f.waterMl() >= f.waterTargetMl()) {
            praises.add(Praise.of(BotTextKeys.PRAISE_DAY_WATER));
        }
        if (f.dishes() >= FULL_DAY_DISHES) {
            praises.add(Praise.of(BotTextKeys.PRAISE_DAY_FULL_DAY, f.dishes()));
        }
        return limitOrFallback(praises, Praise.of(BotTextKeys.PRAISE_DAY_LOGGED));
    }

    public static List<Praise> findWeekPraises(WeekFacts f) {
        List<Praise> praises = new ArrayList<>();
        if (f.daysLogged() >= WEEK_MIN_DAYS) {
            praises.add(Praise.of(BotTextKeys.PRAISE_WEEK_DAYS, String.valueOf(f.daysLogged()), String.valueOf(f.daysTotal())));
        }
        if (isOnTarget(f.avgCalories(), f.caloriesNorm())) {
            praises.add(Praise.of(BotTextKeys.PRAISE_WEEK_CALORIES, String.valueOf(f.avgCalories()), String.valueOf(f.caloriesNorm())));
        }
        if (f.bestStreak() >= WEEK_MIN_STREAK) {
            praises.add(Praise.of(BotTextKeys.PRAISE_WEEK_STREAK, f.bestStreak()));
        }
        if (isEnough(f.avgProteins(), f.proteinsNorm())) {
            praises.add(Praise.of(BotTextKeys.PRAISE_WEEK_PROTEIN));
        }
        if (f.dishes() >= WEEK_MIN_DISHES) {
            praises.add(Praise.of(BotTextKeys.PRAISE_WEEK_DISHES, f.dishes()));
        }
        return limitOrFallback(praises, Praise.of(BotTextKeys.PRAISE_WEEK_STARTED, f.daysLogged()));
    }

    static boolean isOnTarget(int value, Integer norm) {
        return norm != null && norm > 0 && Math.abs(value - norm) <= norm * CALORIES_TOLERANCE;
    }

    static boolean isEnough(int value, Integer norm) {
        return norm != null && norm > 0 && value >= norm * PROTEIN_ENOUGH;
    }

    private static List<Praise> limitOrFallback(List<Praise> praises, Praise fallback) {
        if (praises.isEmpty()) return List.of(fallback);
        return List.copyOf(praises.subList(0, Math.min(MAX_PRAISES, praises.size())));
    }
}
