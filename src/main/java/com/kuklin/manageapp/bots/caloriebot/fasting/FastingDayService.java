package com.kuklin.manageapp.bots.caloriebot.fasting;

import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Дни без еды, которые отметил сам пользователь. Бот не отличит «не ел» от «забыл записать», поэтому:
 * день без записей в средние отчётов не входит, отмеченный — входит как 0 ккал.
 * Еда важнее отметки: есть блюда за день — день считается по ним, отметка не действует.
 */
@Service
@RequiredArgsConstructor
public class FastingDayService {
    /** Сколько дней назад можно отметить — столько же листает экран «Сегодня». */
    public static final int MAX_DAYS_BACK = 30;

    private final FastingDayRepository fastingDayRepository;
    private final DishService dishService;
    private final UserSettingsService userSettingsService;

    public enum MarkResult {
        MARKED,
        /** За этот день записана еда */
        HAS_DISHES,
        /** Будущее или раньше, чем MAX_DAYS_BACK дней назад */
        OUT_OF_RANGE
    }

    @Transactional
    public MarkResult markDay(Long userId, LocalDate day) {
        LocalDate today = getUserToday(userId);
        if (day.isAfter(today) || day.isBefore(today.minusDays(MAX_DAYS_BACK))) return MarkResult.OUT_OF_RANGE;
        if (!dishService.getDishesForDate(userId, day).isEmpty()) return MarkResult.HAS_DISHES;
        fastingDayRepository.insertIfAbsent(userId, day);
        return MarkResult.MARKED;
    }

    @Transactional
    public void unmarkDay(Long userId, LocalDate day) {
        fastingDayRepository.deleteByUserIdAndDay(userId, day);
    }

    /** Есть ли отметка. Блюда не проверяются: у вызывающего они уже загружены. */
    @Transactional(readOnly = true)
    public boolean isMarked(Long userId, LocalDate day) {
        return fastingDayRepository.existsByUserIdAndDay(userId, day);
    }

    /** Отмеченные дни за from–to включительно. Дни, где потом записали еду, тоже здесь — их отсеивает расчёт. */
    @Transactional(readOnly = true)
    public Set<LocalDate> findMarkedDays(Long userId, LocalDate from, LocalDate to) {
        return getDays(fastingDayRepository.findAllByUserIdAndDayBetween(userId, from, to));
    }

    /** Все отмеченные дни — для серии. */
    @Transactional(readOnly = true)
    public Set<LocalDate> findAllMarkedDays(Long userId) {
        return getDays(fastingDayRepository.findAllByUserId(userId));
    }

    /**
     * Дни from–to без блюд и без отметки, которые ещё можно отметить, по порядку. Сегодня не входит — день ещё идёт;
     * дни до первого блюда — тоже: человек тогда ещё не вёл дневник.
     */
    @Transactional(readOnly = true)
    public List<LocalDate> findEmptyDays(Long userId, LocalDate from, LocalDate to) {
        Set<LocalDate> dishDays = new HashSet<>(dishService.findDishDays(userId, userSettingsService.getZoneId(userId)));
        if (dishDays.isEmpty()) return List.of();
        LocalDate firstDishDay = Collections.min(dishDays);
        LocalDate today = getUserToday(userId);
        Set<LocalDate> marked = findMarkedDays(userId, from, to);
        return from.datesUntil(to.plusDays(1))
                .filter(day -> day.isBefore(today) && !day.isBefore(today.minusDays(MAX_DAYS_BACK)))
                .filter(day -> day.isAfter(firstDishDay) && !dishDays.contains(day) && !marked.contains(day))
                .toList();
    }

    public LocalDate getUserToday(Long userId) {
        return LocalDate.now(userSettingsService.getZoneId(userId));
    }

    private static Set<LocalDate> getDays(List<FastingDay> marks) {
        return marks.stream().map(FastingDay::getDay).collect(Collectors.toSet());
    }
}
