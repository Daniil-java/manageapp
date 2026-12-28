package com.kuklin.manageapp.bots.bookingbot.services;

import com.kuklin.manageapp.bots.bookingbot.repositories.BookingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Прошедшие слоты «сегодня» отсекаются по московскому времени, а не по UTC сервера:
 * в 10:00 МСК (07:00 UTC) бот не должен предлагать 8:00 и 9:00.
 */
class BookingServiceSlotsTest {

    private BookingRepository repository;

    @BeforeEach
    void setUp() {
        repository = mock(BookingRepository.class);
        when(repository.findByBookingObjectIdAndStartTimeBetween(anyLong(), any(), any())).thenReturn(List.of());
    }

    private BookingService buildService(String utcInstant) {
        Clock clock = Clock.fixed(Instant.parse(utcInstant), BookingClock.ZONE);
        return new BookingService(repository, mock(AvailabilityService.class), mock(GoogleSheetsService.class),
                new BookingClock(clock));
    }

    private static List<LocalTime> getStarts(List<LocalTime[]> slots) {
        return slots.stream().map(slot -> slot[0]).toList();
    }

    @Test
    void todaySlotsAreCutByMoscowTimeNotUtc() {
        // 07:00 UTC = 10:00 МСК
        BookingService service = buildService("2026-12-11T07:00:00Z");

        List<LocalTime[]> slots = service.getAvailableSlots(1L, LocalDate.of(2026, 12, 11),
                LocalTime.of(8, 0), LocalTime.of(14, 0), 60);

        // порог = сейчас + шаг = 11:00
        assertThat(getStarts(slots)).containsExactly(LocalTime.of(11, 0), LocalTime.of(12, 0), LocalTime.of(13, 0));
    }

    @Test
    void afterMidnightMoscowTodayIsNewDay() {
        // 22:30 UTC 11.12 = 01:30 МСК 12.12 — 11.12 уже не «сегодня», а 12.12 — «сегодня»
        BookingService service = buildService("2026-12-11T22:30:00Z");

        List<LocalTime[]> yesterday = service.getAvailableSlots(1L, LocalDate.of(2026, 12, 11),
                LocalTime.of(8, 0), LocalTime.of(10, 0), 60);
        List<LocalTime[]> today = service.getAvailableSlots(1L, LocalDate.of(2026, 12, 12),
                LocalTime.of(1, 0), LocalTime.of(4, 0), 60);

        assertThat(getStarts(yesterday)).containsExactly(LocalTime.of(8, 0), LocalTime.of(9, 0));
        assertThat(getStarts(today)).containsExactly(LocalTime.of(3, 0));
    }

    @Test
    void slotsEndingAt2359DoNotLoopPastMidnight() {
        List<LocalTime[]> slots = BookingService.buildSlots(LocalTime.of(22, 0), LocalTime.of(23, 59), 30);

        assertThat(getStarts(slots)).containsExactly(LocalTime.of(22, 0), LocalTime.of(22, 30), LocalTime.of(23, 0));
    }

    @Test
    void slotsFillWindowExactly() {
        List<LocalTime[]> slots = BookingService.buildSlots(LocalTime.of(10, 0), LocalTime.of(12, 0), 60);

        assertThat(getStarts(slots)).containsExactly(LocalTime.of(10, 0), LocalTime.of(11, 0));
        assertThat(slots.get(1)[1]).isEqualTo(LocalTime.of(12, 0));
    }

    @Test
    void thresholdPastMidnightLeavesNoSlotsToday() {
        // 20:40 UTC = 23:40 МСК, шаг 30 мин → порог 00:10 «следующего дня»
        BookingService service = buildService("2026-12-11T20:40:00Z");

        List<LocalTime[]> slots = service.getAvailableSlots(1L, LocalDate.of(2026, 12, 11),
                LocalTime.of(0, 0), LocalTime.of(23, 59), 30);

        assertThat(slots).isEmpty();
    }
}
