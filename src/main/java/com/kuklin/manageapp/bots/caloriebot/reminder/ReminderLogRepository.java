package com.kuklin.manageapp.bots.caloriebot.reminder;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Только через ReminderService. */
@Repository
public interface ReminderLogRepository extends JpaRepository<ReminderLog, Long> {

    /** Сколько напоминаний типов types ушло пользователю начиная с from. */
    long countByAppUserIdAndTypeInAndSentAtGreaterThanEqual(Long appUserId, Collection<ReminderType> types,
                                                           Instant from);

    /** Уходило ли пользователю напоминание типа начиная с from. */
    boolean existsByAppUserIdAndTypeAndSentAtGreaterThanEqual(Long appUserId, ReminderType type, Instant from);

    /**
     * Блюдо записано в now: отмечает напоминания, ушедшие с since и ещё не отмеченные.
     * REQUIRES_NEW: зовётся после коммита блюда, когда его транзакция уже не пишет.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(value = """
            UPDATE calorie_reminder_log SET acted_at = :now
            WHERE user_id = :userId AND acted_at IS NULL AND sent_at >= :since AND sent_at <= :now
            """, nativeQuery = true)
    int markActed(@Param("userId") Long appUserId, @Param("since") Instant since, @Param("now") Instant now);

    /** По типам за [from, to): сколько ушло и после скольких записали блюдо. */
    @Query(value = """
            SELECT type AS type, COUNT(*) AS sent, COUNT(acted_at) AS acted
            FROM calorie_reminder_log
            WHERE sent_at >= :from AND sent_at < :to
            GROUP BY type
            ORDER BY sent DESC
            """, nativeQuery = true)
    List<TypeStatsRow> findTypeStats(@Param("from") Instant from, @Param("to") Instant to);

    interface TypeStatsRow {
        String getType();

        long getSent();

        long getActed();
    }
}
