package com.kuklin.manageapp.bots.caloriebot.fasting;

import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService.MarkResult;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class FastingDayServiceTest {
    private static final Long USER_ID = 7L;

    private final FastingDayRepository repository = mock(FastingDayRepository.class);
    private final DishService dishService = mock(DishService.class);
    private final UserSettingsService settingsService = mock(UserSettingsService.class);
    private final FastingDayService service = new FastingDayService(repository, dishService, settingsService);
    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);

    @BeforeEach
    void setUp() {
        when(settingsService.getZoneId(USER_ID)).thenReturn(ZoneOffset.UTC);
    }

    @Test
    void marksEmptyDay() {
        assertThat(service.markDay(USER_ID, today)).isEqualTo(MarkResult.MARKED);
        verify(repository).insertIfAbsent(USER_ID, today);
    }

    @Test
    void dayWithDishesIsNotMarked() {
        when(dishService.getDishesForDate(USER_ID, today)).thenReturn(List.of(new Dish()));

        assertThat(service.markDay(USER_ID, today)).isEqualTo(MarkResult.HAS_DISHES);
        verify(repository, never()).insertIfAbsent(any(), any());
    }

    /** Без сегодня, без дней до первого блюда, без дней с блюдами и отметками. */
    @Test
    void emptyDaysAreOnlyRealGaps() {
        when(dishService.findDishDays(USER_ID, ZoneOffset.UTC)).thenReturn(List.of(today.minusDays(5), today.minusDays(3)));
        when(repository.findAllByUserIdAndDayBetween(USER_ID, today.minusDays(6), today))
                .thenReturn(List.of(new FastingDay().setDay(today.minusDays(2))));

        assertThat(service.findEmptyDays(USER_ID, today.minusDays(6), today))
                .containsExactly(today.minusDays(4), today.minusDays(1));
    }

    @Test
    void noDishesAtAllMeansNoGaps() {
        assertThat(service.findEmptyDays(USER_ID, today.minusDays(6), today)).isEmpty();
    }

    @Test
    void futureAndTooOldDaysAreRejected() {
        assertThat(service.markDay(USER_ID, today.plusDays(2))).isEqualTo(MarkResult.OUT_OF_RANGE);
        assertThat(service.markDay(USER_ID, today.minusDays(FastingDayService.MAX_DAYS_BACK + 2))).isEqualTo(MarkResult.OUT_OF_RANGE);
        verify(repository, never()).insertIfAbsent(any(), any());
    }
}
