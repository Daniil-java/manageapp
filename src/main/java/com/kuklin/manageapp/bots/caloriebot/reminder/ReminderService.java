package com.kuklin.manageapp.bots.caloriebot.reminder;

import com.kuklin.manageapp.bots.caloriebot.dish.DishAddedEvent;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Общие правила для всех напоминаний калорийного бота и их журнал. Каждый шедулер решает сам, «пора ли»
 * (интервал, обед, первый день), а «можно ли сейчас писать этому человеку» спрашивает здесь:
 * <ul>
 *     <li>тихие часы {@link #QUIET_FROM}–{@link #QUIET_TO} по времени пользователя;</li>
 *     <li>новичку (первые {@link #NEWBIE_PERIOD}) — не больше одного напоминания за календарный день;</li>
 *     <li>{@link #MAX_IGNORED} напоминания подряд без записанного после них блюда — молчим, пока не запишет.</li>
 * </ul>
 * Последние два правила считают только напоминания, зовущие вернуться ({@link ReminderType#isRetention()}):
 * «давно не ел» внутри дня с записями ограничено своим интервалом и не должно глушить «вернись» назавтра.
 * Ушедшее напоминание записывается в журнал ({@link #recordSent}); блюдо в течение {@link #ACTED_WINDOW}
 * после него отмечает его сработавшим — отсюда строка «после напоминаний записали» в /utmstats.
 * Итоги дня сюда не входят: это отчёт по уже записанному дню, а не просьба вернуться.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReminderService {
    static final int QUIET_FROM = 23;
    static final int QUIET_TO = 9;
    static final Duration NEWBIE_PERIOD = Duration.ofDays(14);
    static final int MAX_IGNORED = 3;
    public static final Duration ACTED_WINDOW = Duration.ofHours(3);
    static final Set<ReminderType> RETENTION_TYPES = Arrays.stream(ReminderType.values())
            .filter(ReminderType::isRetention)
            .collect(Collectors.toUnmodifiableSet());

    private final ReminderLogRepository reminderLogRepository;
    private final DishService dishService;

    /** Сколько ушло напоминаний типа и после скольких записали блюдо. */
    public record TypeStats(ReminderType type, long sent, long acted) {
    }

    /** Можно ли сейчас отправить пользователю напоминание — правила в описании класса. */
    public boolean isAllowed(UserSettings settings, Instant now) {
        ZoneId zone = settings.getZoneId();
        ZonedDateTime local = now.atZone(zone);
        int hour = local.getHour();
        if (hour >= QUIET_FROM || hour < QUIET_TO) {
            return false;
        }
        Long userId = settings.getUserId();
        if (isNewbie(settings, now)) {
            Instant startOfDay = local.toLocalDate().atStartOfDay(zone).toInstant();
            if (countRetentionSince(userId, startOfDay) > 0) {
                return false;
            }
        }
        // Без ответа — те, что ушли после последнего блюда; блюд не было — с прихода
        Instant lastDish = dishService.getLastDishTimeOrNull(userId);
        Instant since = lastDish != null ? lastDish
                : settings.getCreatedAt() != null ? settings.getCreatedAt() : Instant.EPOCH;
        long ignored = countRetentionSince(userId, since);
        if (ignored >= MAX_IGNORED) {
            log.debug("[Reminder] userId={} ignored {} reminders, keeping quiet", userId, ignored);
            return false;
        }
        return true;
    }

    /** Уходило ли пользователю напоминание типа начиная с since — «одно за пропуск», «одно за всё время». */
    public boolean hasSent(Long appUserId, ReminderType type, Instant since) {
        return reminderLogRepository.existsByAppUserIdAndTypeAndSentAtGreaterThanEqual(appUserId, type, since);
    }

    /** Новичок — пришёл меньше {@link #NEWBIE_PERIOD} назад. Дата прихода неизвестна — не новичок. */
    public static boolean isNewbie(UserSettings settings, Instant now) {
        return settings.getCreatedAt() != null && settings.getCreatedAt().isAfter(now.minus(NEWBIE_PERIOD));
    }

    private long countRetentionSince(Long userId, Instant since) {
        return reminderLogRepository.countByAppUserIdAndTypeInAndSentAtGreaterThanEqual(userId, RETENTION_TYPES, since);
    }

    /** Напоминание ушло — в журнал. */
    public void recordSent(Long appUserId, ReminderType type, Instant now) {
        reminderLogRepository.save(new ReminderLog().setAppUserId(appUserId).setType(type).setSentAt(now));
    }

    /**
     * Блюдо записано — напоминания за последние {@link #ACTED_WINDOW} сработали. После коммита блюда;
     * запрос — в своей транзакции (REQUIRES_NEW в репозитории): транзакция блюда уже завершена.
     * Ошибка только в лог — сохранение блюда и ответ пользователю она не трогает.
     */
    @TransactionalEventListener(fallbackExecution = true)
    public void onDishAdded(DishAddedEvent event) {
        try {
            Instant now = Instant.now();
            reminderLogRepository.markActed(event.appUserId(), now.minus(ACTED_WINDOW), now);
        } catch (Exception e) {
            log.error("[Reminder] Can't mark reminders acted for userId={}", event.appUserId(), e);
        }
    }

    /** Статистика за [from, to) по типам; неизвестные типы (переименованные константы) пропускаются. */
    @Transactional(readOnly = true)
    public List<TypeStats> getStats(Instant from, Instant to) {
        List<TypeStats> stats = new ArrayList<>();
        for (ReminderLogRepository.TypeStatsRow row : reminderLogRepository.findTypeStats(from, to)) {
            try {
                stats.add(new TypeStats(ReminderType.valueOf(row.getType()), row.getSent(), row.getActed()));
            } catch (IllegalArgumentException e) {
                log.warn("[Reminder] Unknown reminder type in log: {}", row.getType());
            }
        }
        return stats;
    }

}
