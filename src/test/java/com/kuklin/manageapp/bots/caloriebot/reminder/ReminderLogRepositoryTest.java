package com.kuklin.manageapp.bots.caloriebot.reminder;

import com.kuklin.manageapp.common.PostgresRepositoryTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Журнал напоминаний на настоящем Postgres: миграция 0.0.80, отметка «записал блюдо» и статистика по типам.
 * Без тестовой транзакции: markActed идёт в своей (REQUIRES_NEW) и не увидел бы незакоммиченные строки.
 * Строки остаются между тестами — у каждого теста свой пользователь.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ReminderLogRepositoryTest extends PostgresRepositoryTest {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @Autowired
    private ReminderLogRepository repository;

    private void sent(long userId, ReminderType type, Instant at) {
        repository.save(new ReminderLog().setAppUserId(userId).setType(type).setSentAt(at));
    }

    @Test
    void dishMarksOnlyRecentUnmarkedReminders() {
        long userId = 101;
        sent(userId, ReminderType.MEAL, NOW.minus(Duration.ofHours(5)));
        sent(userId, ReminderType.MEAL, NOW.minus(Duration.ofHours(1)));
        sent(102, ReminderType.MEAL, NOW.minus(Duration.ofHours(1)));

        assertThat(repository.markActed(userId, NOW.minus(ReminderService.ACTED_WINDOW), NOW)).isEqualTo(1);
        // Второе блюдо следом — уже отмеченное не перезаписывается
        assertThat(repository.markActed(userId, NOW.minus(ReminderService.ACTED_WINDOW), NOW.plusSeconds(60)))
                .isEqualTo(0);
    }

    @Test
    void countsRetentionRemindersSinceMoment() {
        long userId = 201;
        sent(userId, ReminderType.FIRST_DISH_FIRST, NOW.minus(Duration.ofDays(1)));
        sent(userId, ReminderType.FIRST_DISH_SECOND, NOW);
        sent(userId, ReminderType.MEAL, NOW);

        assertThat(repository.countByAppUserIdAndTypeInAndSentAtGreaterThanEqual(userId,
                ReminderService.RETENTION_TYPES, NOW.minus(Duration.ofHours(1)))).isEqualTo(1);
        assertThat(repository.countByAppUserIdAndTypeInAndSentAtGreaterThanEqual(userId,
                ReminderService.RETENTION_TYPES, Instant.EPOCH)).isEqualTo(2);
        assertThat(repository.existsByAppUserIdAndTypeAndSentAtGreaterThanEqual(userId,
                ReminderType.FIRST_DISH_FIRST, NOW.minus(Duration.ofHours(1)))).isFalse();
        assertThat(repository.existsByAppUserIdAndTypeAndSentAtGreaterThanEqual(userId,
                ReminderType.MEAL, NOW)).isTrue();
    }

    @Test
    void statsGroupSentAndActedByType() {
        long userId = 301;
        Instant from = NOW.plus(Duration.ofDays(10));
        sent(userId, ReminderType.MEAL, from.plusSeconds(10));
        sent(userId, ReminderType.MEAL, from.plusSeconds(20));
        sent(userId, ReminderType.FIRST_DISH_FIRST, from.plusSeconds(30));
        repository.markActed(userId, from.plusSeconds(15), from.plusSeconds(25));

        assertThat(repository.findTypeStats(from, from.plus(Duration.ofDays(1))))
                .extracting(r -> r.getType() + ":" + r.getSent() + ":" + r.getActed())
                .containsExactly("MEAL:2:1", "FIRST_DISH_FIRST:1:0");
    }
}
