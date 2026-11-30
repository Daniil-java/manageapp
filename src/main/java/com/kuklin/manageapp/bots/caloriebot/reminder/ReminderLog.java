package com.kuklin.manageapp.bots.caloriebot.reminder;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;

import java.time.Instant;

/**
 * Одно ушедшее напоминание. actedAt — когда пользователь после него записал блюдо (в течение
 * {@link ReminderService#ACTED_WINDOW}); null — не записал или ещё не успел.
 */
@Entity
@Table(name = "calorie_reminder_log")
@Getter
@Setter
@NoArgsConstructor
@Accessors(chain = true)
public class ReminderLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long appUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 50)
    private ReminderType type;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "acted_at")
    private Instant actedAt;
}
