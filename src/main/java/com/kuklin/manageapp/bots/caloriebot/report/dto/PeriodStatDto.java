package com.kuklin.manageapp.bots.caloriebot.report.dto;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDate;

@Data
@Accessors(chain = true)
public class PeriodStatDto {
    private LocalDate date;
    /** null — записей еды нет (на графике разрыв, а не 0); 0 — отмечен «День без еды» */
    private Integer calories;
    private int proteins;
    private int fats;
    private int carbs;
}
