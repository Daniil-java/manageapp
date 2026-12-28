package com.kuklin.manageapp.bots.channelposter.video;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/** Настройки конвейера роликов — application.yaml, блок channelposter.video. */
@Data
@Component
@ConfigurationProperties(prefix = "channelposter.video")
@Validated
public class VideoProperties {
    /** Сколько тем присылать утром. */
    @Positive
    private int topicsPerDay;
    /** Сколько из них могут быть не про главную тему (/video focus). */
    @PositiveOrZero
    private int otherTopicsPerDay;
    /** Сколько историй ИИ вспоминает сам в дополнение к лентам. 0 — только ленты. */
    @PositiveOrZero
    private int ideasPerDay;
    /** Оценка ИИ (0–10), с которой тема доходит до админа. */
    @Min(0) @Max(10)
    private int minScore;
    /** Длина ролика — под неё пишется текст диктора. */
    @Positive
    private int seconds;
    /** «Потом» — через сколько предложить тему снова. */
    @NotNull
    private Duration laterAfter;
}
