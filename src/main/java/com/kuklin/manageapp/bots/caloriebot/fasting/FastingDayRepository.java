package com.kuklin.manageapp.bots.caloriebot.fasting;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface FastingDayRepository extends JpaRepository<FastingDay, Long> {
    boolean existsByUserIdAndDay(Long userId, LocalDate day);

    List<FastingDay> findAllByUserId(Long userId);

    List<FastingDay> findAllByUserIdAndDayBetween(Long userId, LocalDate from, LocalDate to);

    /** Двойное нажатие кнопки — не ошибка: вторая отметка того же дня ничего не меняет. */
    @Modifying
    @Query(value = "insert into fasting_days (user_id, day) values (:userId, :day) on conflict (user_id, day) do nothing",
            nativeQuery = true)
    void insertIfAbsent(@Param("userId") Long userId, @Param("day") LocalDate day);

    void deleteByUserIdAndDay(Long userId, LocalDate day);
}
