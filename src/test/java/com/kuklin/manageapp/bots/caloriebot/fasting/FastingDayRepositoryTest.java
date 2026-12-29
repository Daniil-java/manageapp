package com.kuklin.manageapp.bots.caloriebot.fasting;

import com.kuklin.manageapp.common.PostgresRepositoryTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Отметки «День без еды» на настоящем Postgres: миграция 0.0.84, повторная отметка и снятие. */
class FastingDayRepositoryTest extends PostgresRepositoryTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 27);

    @Autowired
    private FastingDayRepository repository;

    @Test
    void doubleMarkIsOneRowAndUnmarkRemovesOnlyThatDay() {
        repository.insertIfAbsent(1L, DAY);
        repository.insertIfAbsent(1L, DAY);
        repository.insertIfAbsent(1L, DAY.minusDays(1));
        repository.insertIfAbsent(2L, DAY);

        assertThat(repository.findAllByUserId(1L)).hasSize(2);
        assertThat(repository.findAllByUserIdAndDayBetween(1L, DAY, DAY)).extracting(FastingDay::getDay).containsExactly(DAY);

        repository.deleteByUserIdAndDay(1L, DAY);

        assertThat(repository.existsByUserIdAndDay(1L, DAY)).isFalse();
        assertThat(repository.existsByUserIdAndDay(1L, DAY.minusDays(1))).isTrue();
        assertThat(repository.existsByUserIdAndDay(2L, DAY)).isTrue();
    }
}
