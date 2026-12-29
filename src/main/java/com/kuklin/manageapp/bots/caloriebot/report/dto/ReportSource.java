package com.kuklin.manageapp.bots.caloriebot.report.dto;

import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfileEntry;
import com.kuklin.manageapp.bots.caloriebot.weight.WeightEntry;
import com.kuklin.manageapp.bots.caloriebot.water.WaterEntryDto;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/**
 * Данные пользователя для PDF-отчёта, загруженные из БД одним заходом.
 *
 * @param startDate      первый день отчёта (в таймзоне пользователя)
 * @param endDate        последний день отчёта, обычно сегодня
 * @param previousDishes блюда за такой же период перед отчётным — для сравнения
 * @param targets        нормы, действовавшие в период
 * @param weights        взвешивания периода и за TREND_WINDOW_DAYS до него (тренд сглаживается и по ним),
 *                       плюс внесённые в период задним числом — их показывает дашборд
 * @param fastingDays    дни с отметкой «День без еды» за отчётный и предыдущий период; есть блюда — отметка не действует
 * @param today          сегодня у пользователя: день ещё идёт, малая сумма калорий в нём — не «мало записей»
 */
public record ReportSource(ReportKind kind,
                           LocalDate startDate,
                           LocalDate endDate,
                           ZoneId zoneId,
                           List<Dish> dishes,
                           List<Dish> previousDishes,
                           List<UserNutritionProfileEntry> targets,
                           List<WeightEntry> weights,
                           List<WaterEntryDto> water,
                           UserNutritionProfile profile,
                           Set<LocalDate> fastingDays,
                           LocalDate today) {
}
