package com.kuklin.manageapp.bots.bookingbot.services;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Текущие дата и время букингбота. Брони и правила доступности хранятся в местном (московском) времени,
 * а сервер (Railway) работает в UTC — поэтому LocalDate.now() / LocalTime.now() здесь не годятся:
 * с 00:00 до 03:00 МСК «сегодня» было бы вчерашним днём, а днём бот предлагал бы уже прошедшие слоты.
 */
@Component
public class BookingClock {
    public static final ZoneId ZONE = ZoneId.of("Europe/Moscow");

    private final Clock clock;

    public BookingClock() {
        this(Clock.system(ZONE));
    }

    public BookingClock(Clock clock) {
        this.clock = clock;
    }

    public LocalDate getToday() {
        return LocalDate.now(clock);
    }

    public LocalDateTime getNow() {
        return LocalDateTime.now(clock);
    }
}
