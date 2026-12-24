package com.kuklin.manageapp.bots.caloriebot.report;

import com.kuklin.manageapp.bots.caloriebot.i18n.BotTextKeys;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryPraises.DayFacts;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryPraises.Praise;
import com.kuklin.manageapp.bots.caloriebot.report.SummaryPraises.WeekFacts;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SummaryPraisesTest {

    private static List<String> keys(List<Praise> praises) {
        return praises.stream().map(Praise::key).toList();
    }

    @Test
    void goodDayGetsTopThreeByImportance() {
        DayFacts facts = new DayFacts(1950, 115, 2000, 120, 4, 5, 2100, 2000);

        assertThat(keys(SummaryPraises.findDayPraises(facts))).containsExactly(
                BotTextKeys.PRAISE_DAY_CALORIES, BotTextKeys.PRAISE_DAY_STREAK, BotTextKeys.PRAISE_DAY_PROTEIN);
    }

    @Test
    void caloriesOnTargetWithinTenPercent() {
        assertThat(SummaryPraises.isOnTarget(2200, 2000)).isTrue();
        assertThat(SummaryPraises.isOnTarget(2201, 2000)).isFalse();
        assertThat(SummaryPraises.isOnTarget(1800, 2000)).isTrue();
        assertThat(SummaryPraises.isOnTarget(1799, 2000)).isFalse();
        assertThat(SummaryPraises.isOnTarget(2000, null)).isFalse();
    }

    @Test
    void withoutNormsPraisesFactsThatNeedNoNorm() {
        DayFacts facts = new DayFacts(2600, 40, null, null, 3, 1, 500, null);

        assertThat(keys(SummaryPraises.findDayPraises(facts))).containsExactly(BotTextKeys.PRAISE_DAY_FULL_DAY);
    }

    @Test
    void nothingToPraiseStillSaysDayIsLogged() {
        DayFacts facts = new DayFacts(3000, 20, 2000, 120, 1, 1, 0, 2000);

        assertThat(SummaryPraises.findDayPraises(facts))
                .containsExactly(new Praise(BotTextKeys.PRAISE_DAY_LOGGED, List.of()));
    }

    @Test
    void numbersForDeclensionAreInts() {
        DayFacts facts = new DayFacts(3000, 20, 2000, 120, 1, 4, 0, null);

        assertThat(SummaryPraises.findDayPraises(facts).get(0).args()).containsExactly(4);
    }

    @Test
    void goodWeek() {
        WeekFacts facts = new WeekFacts(6, 7, 2050, 100, 2000, 120, 4, 22);

        assertThat(keys(SummaryPraises.findWeekPraises(facts))).containsExactly(
                BotTextKeys.PRAISE_WEEK_DAYS, BotTextKeys.PRAISE_WEEK_CALORIES, BotTextKeys.PRAISE_WEEK_STREAK);
    }

    @Test
    void weakWeekGetsEncouragement() {
        WeekFacts facts = new WeekFacts(2, 7, 2900, 50, 2000, 120, 1, 4);

        assertThat(SummaryPraises.findWeekPraises(facts))
                .containsExactly(new Praise(BotTextKeys.PRAISE_WEEK_STARTED, List.of(2)));
    }
}
