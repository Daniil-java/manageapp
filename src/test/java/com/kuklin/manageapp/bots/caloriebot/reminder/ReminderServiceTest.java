package com.kuklin.manageapp.bots.caloriebot.reminder;

import com.kuklin.manageapp.bots.caloriebot.dish.DishAddedEvent;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettings;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ReminderServiceTest {

    private static final long USER_ID = 7L;
    // Понедельник, 30.11.2026, 12:00 по Москве (UTC+3)
    private static final Instant NOON = Instant.parse("2026-11-30T09:00:00Z");
    private static final Instant MOSCOW_MIDNIGHT = Instant.parse("2026-11-29T21:00:00Z");

    private final ReminderLogRepository repository = mock(ReminderLogRepository.class);
    private final DishService dishService = mock(DishService.class);
    private final ReminderService service = new ReminderService(repository, dishService);

    private static UserSettings user(Instant joined) {
        return new UserSettings().setUserId(USER_ID).setTimezoneId("Europe/Moscow").setCreatedAt(joined);
    }

    private void sentSince(Instant from, long count) {
        when(repository.countByAppUserIdAndTypeInAndSentAtGreaterThanEqual(USER_ID, ReminderService.RETENTION_TYPES, from)).thenReturn(count);
    }

    @Test
    void quietHoursByUserTime() {
        UserSettings settings = user(NOON.minus(Duration.ofDays(30)));

        // 08:59 и 23:00 по Москве — тихо, 09:00 — можно
        assertThat(service.isAllowed(settings, Instant.parse("2026-11-30T05:59:00Z"))).isFalse();
        assertThat(service.isAllowed(settings, Instant.parse("2026-11-30T20:00:00Z"))).isFalse();
        assertThat(service.isAllowed(settings, Instant.parse("2026-11-30T06:00:00Z"))).isTrue();
    }

    @Test
    void newbieGetsOneReminderPerLocalDay() {
        UserSettings settings = user(NOON.minus(Duration.ofDays(2)));
        sentSince(MOSCOW_MIDNIGHT, 1);

        assertThat(service.isAllowed(settings, NOON)).isFalse();
    }

    @Test
    void yesterdaysReminderDoesNotBlockNewbieToday() {
        UserSettings settings = user(NOON.minus(Duration.ofDays(2)));
        sentSince(MOSCOW_MIDNIGHT, 0);

        assertThat(service.isAllowed(settings, NOON)).isTrue();
    }

    @Test
    void oldUserIsNotLimitedPerDay() {
        UserSettings settings = user(NOON.minus(ReminderService.NEWBIE_PERIOD).minusSeconds(1));
        sentSince(MOSCOW_MIDNIGHT, 2);
        when(dishService.getLastDishTimeOrNull(USER_ID)).thenReturn(NOON.minus(Duration.ofHours(5)));

        assertThat(service.isAllowed(settings, NOON)).isTrue();
    }

    @Test
    void threeRemindersAfterLastDishKeepQuiet() {
        UserSettings settings = user(NOON.minus(Duration.ofDays(30)));
        Instant lastDish = NOON.minus(Duration.ofDays(1));
        when(dishService.getLastDishTimeOrNull(USER_ID)).thenReturn(lastDish);

        sentSince(lastDish, ReminderService.MAX_IGNORED - 1);
        assertThat(service.isAllowed(settings, NOON)).isTrue();

        sentSince(lastDish, ReminderService.MAX_IGNORED);
        assertThat(service.isAllowed(settings, NOON)).isFalse();
    }

    @Test
    void withoutDishesIgnoredCountFromJoin() {
        Instant joined = NOON.minus(Duration.ofDays(30));
        UserSettings settings = user(joined);
        sentSince(joined, ReminderService.MAX_IGNORED);

        assertThat(service.isAllowed(settings, NOON)).isFalse();
    }

    @Test
    void unknownJoinDateIsNotNewbie() {
        UserSettings settings = user(null);
        when(repository.countByAppUserIdAndTypeInAndSentAtGreaterThanEqual(eq(USER_ID), any(), eq(MOSCOW_MIDNIGHT))).thenReturn(5L);

        assertThat(service.isAllowed(settings, NOON)).isTrue();
    }

    @Test
    void dishMarksRemindersOfLastThreeHours() {
        Instant before = Instant.now();

        service.onDishAdded(new DishAddedEvent(USER_ID));

        verify(repository).markActed(eq(USER_ID),
                argThat(since -> !since.isBefore(before.minus(ReminderService.ACTED_WINDOW))
                        && !since.isAfter(Instant.now().minus(ReminderService.ACTED_WINDOW))),
                any());
    }

    @Test
    void markActedFailureDoesNotBreakDishFlow() {
        when(repository.markActed(anyLong(), any(), any())).thenThrow(new RuntimeException("DB down"));

        service.onDishAdded(new DishAddedEvent(USER_ID));
    }

    @Test
    void statsSkipUnknownTypes() {
        ReminderLogRepository.TypeStatsRow meal = row("MEAL", 10, 3);
        ReminderLogRepository.TypeStatsRow gone = row("OLD_TYPE", 4, 1);
        when(repository.findTypeStats(any(), any())).thenReturn(List.of(meal, gone));

        assertThat(service.getStats(Instant.EPOCH, NOON))
                .containsExactly(new ReminderService.TypeStats(ReminderType.MEAL, 10, 3));
    }

    private static ReminderLogRepository.TypeStatsRow row(String type, long sent, long acted) {
        ReminderLogRepository.TypeStatsRow row = mock(ReminderLogRepository.TypeStatsRow.class);
        when(row.getType()).thenReturn(type);
        when(row.getSent()).thenReturn(sent);
        when(row.getActed()).thenReturn(acted);
        return row;
    }
}
