package com.kuklin.manageapp.bots.caloriebot.fasting;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.time.LocalDate;

/** Отметка «День без еды»: пользователь сам сказал, что в этот день не ел. */
@Entity
@Table(name = "fasting_days")
@Data
@NoArgsConstructor
@Accessors(chain = true)
public class FastingDay {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private LocalDate day;
    @CreationTimestamp
    private Instant createdAt;
}
