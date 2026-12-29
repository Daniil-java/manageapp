package com.kuklin.manageapp.bots.bookingbot.services;

import com.kuklin.manageapp.bots.bookingbot.entities.AvailabilityRule;
import com.kuklin.manageapp.bots.bookingbot.repositories.AvailabilityRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Время для записи строится только по правилам выбранного объекта:
 * исключение на дату важнее дня недели, выходные правила в слоты не попадают.
 */
class AvailabilityServiceTest {

    private static final long OBJECT_ID = 7L;
    private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 11);

    private AvailabilityRuleRepository repository;
    private AvailabilityService service;

    @BeforeEach
    void setUp() {
        repository = mock(AvailabilityRuleRepository.class);
        service = new AvailabilityService(repository);
    }

    private static AvailabilityRule makeRule(int startHour, int endHour, boolean working) {
        return new AvailabilityRule()
                .setBookingObjectId(OBJECT_ID)
                .setStartTime(LocalTime.of(startHour, 0))
                .setEndTime(LocalTime.of(endHour, 0))
                .setSlotDurationMinutes(60)
                .setWorking(working);
    }

    @Test
    void specificDateRuleWinsOverDayOfWeek() {
        AvailabilityRule specific = makeRule(12, 15, true);
        when(repository.findByBookingObjectIdAndSpecificDate(OBJECT_ID, FRIDAY)).thenReturn(List.of(specific));
        when(repository.findByBookingObjectIdAndDayOfWeek(OBJECT_ID, DayOfWeek.FRIDAY))
                .thenReturn(List.of(makeRule(10, 22, true)));

        assertThat(service.findWorkingRulesForDate(OBJECT_ID, FRIDAY)).containsExactly(specific);
    }

    @Test
    void fallsBackToDayOfWeekRules() {
        AvailabilityRule weekly = makeRule(10, 22, true);
        when(repository.findByBookingObjectIdAndSpecificDate(OBJECT_ID, FRIDAY)).thenReturn(List.of());
        when(repository.findByBookingObjectIdAndDayOfWeek(OBJECT_ID, DayOfWeek.FRIDAY)).thenReturn(List.of(weekly));

        assertThat(service.findWorkingRulesForDate(OBJECT_ID, FRIDAY)).containsExactly(weekly);
    }

    @Test
    void dayOffSpecificRuleGivesNoWorkingRules() {
        when(repository.findByBookingObjectIdAndSpecificDate(OBJECT_ID, FRIDAY))
                .thenReturn(List.of(makeRule(0, 0, false)));

        assertThat(service.findWorkingRulesForDate(OBJECT_ID, FRIDAY)).isEmpty();
    }
}
