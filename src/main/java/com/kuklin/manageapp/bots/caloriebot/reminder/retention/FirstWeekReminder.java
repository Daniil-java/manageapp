package com.kuklin.manageapp.bots.caloriebot.reminder.retention;

import com.kuklin.manageapp.bots.caloriebot.bot.CalorieTelegramBot;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryCardService;
import com.kuklin.manageapp.bots.caloriebot.subscription.telegram.PremiumOfferButtons;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import com.kuklin.manageapp.payment.services.UserSubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Итоги первой недели: утро 8-го дня после первого блюда — картинка (SummaryCardService.buildWeekCardOrNull)
 * за 7 дней начиная с первого: средние, лучшая серия, похвалы. Без Premium — в подписи «в Premium такая картинка
 * каждый вечер» и кнопка Premium: человек только что увидел, что это такое, — самый честный момент предложить.
 * Если за неделю записи были меньше чем в {@link #MIN_DAYS} дня — не шлём: хвалить нечем, его зовут напоминания
 * о возврате. Один раз за всё время.
 */
@Component
@Order(3)
@RequiredArgsConstructor
public class FirstWeekReminder implements RetentionReminder {
    static final int FROM_HOUR = 9;
    static final int TO_HOUR = 12;
    static final int MIN_DAYS = 2;

    private final CalorieTelegramBot calorieTelegramBot;
    private final CalorieTexts texts;
    private final DishService dishService;
    private final SummaryCardService summaryCardService;
    private final UserSubscriptionService userSubscriptionService;
    private final PremiumOfferButtons premiumOfferButtons;
    private final ReminderService reminderService;

    @Override
    public ReminderType getType() {
        return ReminderType.FIRST_WEEK;
    }

    @Override
    public boolean isDue(RetentionContext context) {
        LocalDate firstDay = context.getFirstDishDay();
        if (firstDay == null || !context.isHourBetween(FROM_HOUR, TO_HOUR)
                || !context.getToday().minusDays(SummaryCardService.WEEK_DAYS).equals(firstDay)) {
            return false;
        }
        Instant from = firstDay.atStartOfDay(context.getZone()).toInstant();
        Instant to = context.getStartOfToday();
        return dishService.countDishDaysBetween(context.getUserId(), context.getZone(), from, to) >= MIN_DAYS
                && !reminderService.hasSent(context.getUserId(), getType(), Instant.EPOCH);
    }

    @Override
    public void send(RetentionContext context) {
        Long userId = context.getUserId();
        boolean premium = userSubscriptionService.hasActiveSubscription(userId, BotIdentifier.CALORIE_BOT);
        String caption = texts.get(userId, premium
                ? BotTextKeys.SUMMARY_WEEK_CAPTION : BotTextKeys.SUMMARY_WEEK_CAPTION_PREMIUM_OFFER);
        var keyboard = premium ? null
                : TelegramKeyboard.builder().row(premiumOfferButtons.buildPremiumButton(texts.languageOf(userId))).build();

        byte[] png = summaryCardService.buildWeekCardOrNull(userId, context.getFirstDishDay());
        if (png == null) {
            calorieTelegramBot.sendReturnedMessage(context.getChatId(), caption, keyboard, null);
            return;
        }
        calorieTelegramBot.sendPhotoMessage(context.getChatId(), png, "first-week.png", caption, keyboard);
    }
}
