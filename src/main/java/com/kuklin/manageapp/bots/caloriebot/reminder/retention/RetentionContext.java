package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.report.dto.StreakDto;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Что известно о пользователе в момент прогона — общее для всех напоминаний, чтобы каждое не ходило в базу
 * за одним и тем же. Дорогое (серия — вся история записей, вчерашние блюда) — лениво, при первом обращении.
 */
public class RetentionContext {
    private final UserSettings settings;
    private final Long chatId;
    private final Instant now;
    private final List<Dish> todayDishes;
    private final Instant lastDish;
    private final Supplier<List<Dish>> yesterdayDishesLoader;
    private final Supplier<StreakDto> streakLoader;
    private final Predicate<LocalDate> fastingDayChecker;
    private List<Dish> yesterdayDishes;
    private StreakDto streak;

    public RetentionContext(UserSettings settings, Long chatId, Instant now, List<Dish> todayDishes, Instant lastDish,
                            Supplier<List<Dish>> yesterdayDishesLoader, Supplier<StreakDto> streakLoader,
                            Predicate<LocalDate> fastingDayChecker) {
        this.settings = settings;
        this.chatId = chatId;
        this.now = now;
        this.todayDishes = todayDishes;
        this.lastDish = lastDish;
        this.yesterdayDishesLoader = yesterdayDishesLoader;
        this.streakLoader = streakLoader;
        this.fastingDayChecker = fastingDayChecker;
    }

    /** Вчера отмечено «День без еды»: запись есть, «вчера записей не было» писать нельзя. */
    public boolean isYesterdayFasting() {
        return fastingDayChecker.test(getToday().minusDays(1));
    }

    public UserSettings getSettings() {
        return settings;
    }

    public Long getUserId() {
        return settings.getUserId();
    }

    public Long getChatId() {
        return chatId;
    }

    public Instant getNow() {
        return now;
    }

    public ZoneId getZone() {
        return settings.getZoneId();
    }

    /** Сегодня по времени пользователя. */
    public LocalDate getToday() {
        return now.atZone(getZone()).toLocalDate();
    }

    /** Час по времени пользователя. */
    public int getHour() {
        return now.atZone(getZone()).getHour();
    }

    /** Начало сегодняшнего дня пользователя — «уже слали сегодня». */
    public Instant getStartOfToday() {
        return getToday().atStartOfDay(getZone()).toInstant();
    }

    public List<Dish> getTodayDishes() {
        return todayDishes;
    }

    /** Последнее блюдо; null — блюд нет. */
    public Instant getLastDish() {
        return lastDish;
    }

    /** День последнего блюда по времени пользователя; null — блюд нет. */
    public LocalDate getLastDishDay() {
        return lastDish == null ? null : lastDish.atZone(getZone()).toLocalDate();
    }

    /** День первого блюда (отметка user_settings.first_dish_follow_up_at); null — неизвестен. */
    public LocalDate getFirstDishDay() {
        Instant first = settings.getFirstDishFollowUpAt();
        return first == null ? null : first.atZone(getZone()).toLocalDate();
    }

    public List<Dish> getYesterdayDishes() {
        if (yesterdayDishes == null) {
            yesterdayDishes = yesterdayDishesLoader.get();
        }
        return yesterdayDishes;
    }

    public StreakDto getStreak() {
        if (streak == null) {
            streak = streakLoader.get();
        }
        return streak;
    }

    /** Час в окне [from, to). */
    public boolean isHourBetween(int from, int to) {
        int hour = getHour();
        return hour >= from && hour < to;
    }
}
