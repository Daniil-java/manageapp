package com.kuklin.manageapp.bots.caloriebot.report.telegram;

import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.i18n.AbstractBotTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.report.StreakService;
import com.kuklin.manageapp.bots.caloriebot.report.dto.StreakDto;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Серия дней подряд в обычном боте (в мини-аппе — огонёк на главном экране). Две строки:
 * <ul>
 *     <li>на экране «Сегодня» — текущая серия и рекорд; сегодня ещё пусто — «запиши, чтобы не прервать»;</li>
 *     <li>под карточкой первого блюда дня — похвала: серия выросла (или началась), на круглых числах — отдельная.</li>
 * </ul>
 * Без похвалы под остальными блюдами дня: серия за день растёт один раз, повтор под каждым блюдом — шум.
 */
@Component
public class StreakTexts extends AbstractBotTexts {
    /** Дни, на которых похвала другая — «это уже привычка». */
    static final Set<Integer> MILESTONES = Set.of(3, 7, 14, 21, 30, 50, 100, 200, 365);

    private final StreakService streakService;
    private final DishService dishService;

    public StreakTexts(CalorieTexts texts, StreakService streakService, DishService dishService) {
        super(texts);
        this.streakService = streakService;
        this.dishService = dishService;
    }

    /** Строка для экрана «Сегодня»; null — серии нет (ни сегодня, ни вчера записей не было). */
    public String buildTodayLineOrNull(Long userId) {
        return buildTodayLineOrNull(streakService.getStreak(userId), languageOf(userId));
    }

    String buildTodayLineOrNull(StreakDto streak, AppLanguage language) {
        int current = streak.current();
        if (current == 0) return null;
        if (!streak.todayLogged()) {
            return texts.get(language, BotTextKeys.STREAK_TODAY_AT_RISK, current);
        }
        if (streak.best() > current) {
            return texts.get(language, BotTextKeys.STREAK_TODAY_WITH_BEST, current, streak.best());
        }
        return texts.get(language, BotTextKeys.STREAK_TODAY, current);
    }

    /**
     * Похвала под карточкой только что записанных блюд; null — это не первая запись дня.
     *
     * @param addedCount сколько блюд записано сейчас (одно фото — несколько блюд)
     */
    public String buildNewDishLineOrNull(Long userId, int addedCount) {
        // Первая запись дня — среди сегодняшних блюд только что добавленные
        if (dishService.getTodayDishes(userId).size() > addedCount) return null;
        return buildNewDishLine(streakService.getCurrentStreak(userId), languageOf(userId));
    }

    String buildNewDishLine(int current, AppLanguage language) {
        if (current <= 1) {
            return texts.get(language, BotTextKeys.STREAK_STARTED);
        }
        String key = MILESTONES.contains(current) ? BotTextKeys.STREAK_MILESTONE : BotTextKeys.STREAK_GROWN;
        return texts.get(language, key, current);
    }
}
