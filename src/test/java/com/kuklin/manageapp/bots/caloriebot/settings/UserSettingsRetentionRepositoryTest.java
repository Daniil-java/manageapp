package com.kuklin.manageapp.bots.caloriebot.settings;

import com.kuklin.manageapp.common.PostgresRepositoryTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Миграция 0.0.81 и выключатель мотивирующих напоминаний на настоящем Postgres. Без тестовой транзакции:
 * UPDATE в репозитории — в своей транзакции. У каждого теста свой пользователь.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class UserSettingsRetentionRepositoryTest extends PostgresRepositoryTest {

    @Autowired
    private UserSettingsRepository repository;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void existingUsersGetRetentionRemindersOnByColumnDefault() {
        // Строка, вставленная без новой колонки, — как у пользователей, пришедших до миграции
        jdbc.update("INSERT INTO user_settings (user_id, timezone_id, reminders_enabled, daily_summary_enabled, "
                + "daily_summary_hour, meal_reminder_enabled, meal_reminder_interval_minutes, created_at, updated_at) "
                + "VALUES (501, 'UTC', true, true, 21, false, 180, now(), now())");

        assertThat(repository.findById(501L).orElseThrow().isRetentionRemindersEnabled()).isTrue();
    }

    @Test
    void toggleChangesOnlyItsColumn() {
        repository.saveAndFlush(UserSettings.createDefaultSettings(502L).setDailySummaryHour(19));

        assertThat(repository.updateRetentionRemindersEnabled(502L, false, Instant.now())).isEqualTo(1);

        UserSettings settings = repository.findById(502L).orElseThrow();
        assertThat(settings.isRetentionRemindersEnabled()).isFalse();
        assertThat(settings.getDailySummaryHour()).isEqualTo(19);
    }
}
