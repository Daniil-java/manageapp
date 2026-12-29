package com.kuklin.manageapp.bots.caloriebot.report;

import com.kuklin.manageapp.common.TestJson;
import com.kuklin.manageapp.aiconversation.models.enums.AiMessageType;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.bots.caloriebot.weight.WeightEntryService;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfileService;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.aiconversation.providers.impl.OpenAiProviderProcessor;
import com.kuklin.manageapp.bots.caloriebot.dish.ai.AiInputLimitsProperties;
import com.kuklin.manageapp.bots.caloriebot.bot.TelegramCaloriesBotKeyComponents;
import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.I18nProperties;
import com.kuklin.manageapp.common.web.error.ErrorResponseException;
import com.kuklin.manageapp.bots.caloriebot.web.error.ErrorStatus;
import com.kuklin.manageapp.bots.caloriebot.access.model.AccessResult;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link ReportService#getAiInsightReport} — генерация ИИ-инсайтов для страницы Insights;
 * дневной отчёт бота — промпт на языке пользователя. PDF-отчёты — {@link ReportServicePdfTest}.
 */
class ReportServiceAiInsightTest {

    private static final Long USER_ID = 42L;
    private static final String AI_KEY = "test-ai-key";
    // UTC+7: 18:00 UTC — это уже следующий день у пользователя
    private static final String ZONE = "Asia/Ho_Chi_Minh";
    private static final Instant FROM = Instant.parse("2026-09-26T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-10-03T00:00:00Z");

    private DishService dishService;
    private OpenAiProviderProcessor ai;
    private ReportService service;

    @BeforeEach
    void setUp() {
        dishService = mock(DishService.class);
        ai = mock(OpenAiProviderProcessor.class);

        UserNutritionProfileService profileService = mock(UserNutritionProfileService.class);
        when(profileService.getOrCreateProfile(USER_ID)).thenReturn(new UserNutritionProfile()
                .setUserId(USER_ID)
                .setGoal(UserNutritionProfile.Goal.LOSE_WEIGHT)
                .setCaloriesNormPerDay(2000));

        UserSettingsService settingsService = mock(UserSettingsService.class);
        when(settingsService.getZoneId(USER_ID)).thenReturn(ZoneId.of(ZONE));

        WeightEntryService weightService = mock(WeightEntryService.class);
        when(weightService.getLastWeights(eq(USER_ID), anyInt())).thenReturn(List.of());

        TelegramCaloriesBotKeyComponents components = mock(TelegramCaloriesBotKeyComponents.class);
        when(components.getAiKey()).thenReturn(AI_KEY);

        AiInputLimitsProperties aiInputLimits = new AiInputLimitsProperties();
        aiInputLimits.setInsightMaxDishes(1000);

        // Язык пользователя — не язык по умолчанию (ru), чтобы видеть, что он доходит до промпта и PDF
        when(settingsService.findLanguageCode(USER_ID)).thenReturn("en");
        CalorieTexts texts = new CalorieTexts(new I18nProperties(), settingsService);

        service = new ReportService(dishService, profileService, settingsService, weightService,
                mock(ReportSourceLoader.class), mock(com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService.class), ai, components, aiInputLimits, texts, TestJson.MAPPER);
    }

    @Test
    void lessThanThreeDaysWithMealsFailsWithoutCallingAi() {
        givenDishes(
                dish("2026-10-01T03:00:00Z"),
                dish("2026-10-01T05:00:00Z"),
                dish("2026-10-02T03:00:00Z")
        );

        assertThatThrownBy(() -> service.getAiInsightReport(AiInsightType.WEEKLY_SUMMARY, FROM, TO, USER_ID, AppLanguage.EN))
                .isInstanceOf(ErrorResponseException.class)
                .extracting(e -> ((ErrorResponseException) e).getErrorCode())
                .isEqualTo(ErrorStatus.AI_INSIGHT_NOT_ENOUGH_DATA);
        verifyNoInteractions(ai);
    }

    @Test
    void daysWithMealsAreCountedInUserTimezone() {
        // В UTC это 2 дня, у пользователя (UTC+7) — 3: 1 окт 17:00, 2 окт 01:00, 3 окт 01:00
        givenDishes(
                dish("2026-10-01T10:00:00Z"),
                dish("2026-10-01T18:00:00Z"),
                dish("2026-10-02T18:00:00Z")
        );
        givenAiAnswers("{\"headline\":\"ok\",\"bullets\":[]}");

        AccessResult<String> result = service.getAiInsightReport(AiInsightType.WEEKLY_SUMMARY, FROM, TO, USER_ID, AppLanguage.EN);

        assertThat(result.data()).isEqualTo("{\"headline\":\"ok\",\"bullets\":[]}");
    }

    @Test
    void sendsCompactPayloadWithLocalMealTimeInJsonMode() {
        givenDishes(
                dish("2026-09-30T02:00:00Z"),
                dish("2026-10-01T02:00:00Z"),
                dish("2026-10-02T02:30:00Z")
        );
        givenAiAnswers("{\"patterns\":[]}");

        service.getAiInsightReport(AiInsightType.PATTERNS_WEEK, FROM, TO, USER_ID, AppLanguage.EN);

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ai).fetchJsonResponse(eq(AI_KEY), prompt.capture(), eq(BotIdentifier.CALORIE_BOT), anyString(),
                eq(AiMessageType.TEXT));

        assertThat(prompt.getValue())
                .contains("last 7 days")
                .contains("English")
                // 02:30 UTC → 09:30 у пользователя
                .contains("\"eatenAt\":\"2026-10-02T09:30")
                .contains("\"weightGrams\":250")
                .contains("\"goal\":\"LOSE_WEIGHT\"")
                // служебные поля сущностей в ИИ не уходят
                .doesNotContain("\"userId\"")
                .doesNotContain("aiConfidence")
                .doesNotContain("\"created\"");
    }

    @Test
    void monthlyTypeUsesThirtyDayLabel() {
        givenDishes(dish("2026-09-30T02:00:00Z"), dish("2026-10-01T02:00:00Z"), dish("2026-10-02T02:00:00Z"));
        givenAiAnswers("{\"headline\":\"ok\",\"bullets\":[]}");

        service.getAiInsightReport(AiInsightType.MONTHLY_SUMMARY, FROM, TO, USER_ID, AppLanguage.EN);

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ai).fetchJsonResponse(anyString(), prompt.capture(), any(), anyString(), any());
        assertThat(prompt.getValue()).contains("last 30 days");
    }

    @Test
    void invalidJsonFromAiReturnsNull() {
        givenDishes(dish("2026-09-30T02:00:00Z"), dish("2026-10-01T02:00:00Z"), dish("2026-10-02T02:00:00Z"));
        givenAiAnswers("Sorry, I can't help with that");

        AccessResult<String> result = service.getAiInsightReport(AiInsightType.WEEKLY_SUMMARY, FROM, TO, USER_ID, AppLanguage.EN);

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.data()).isNull();
    }

    @Test
    void aiExceptionReturnsNull() {
        givenDishes(dish("2026-09-30T02:00:00Z"), dish("2026-10-01T02:00:00Z"), dish("2026-10-02T02:00:00Z"));
        when(ai.fetchJsonResponse(anyString(), anyString(), any(), anyString(), any()))
                .thenThrow(new RuntimeException("Read timed out"));

        AccessResult<String> result = service.getAiInsightReport(AiInsightType.WEEKLY_SUMMARY, FROM, TO, USER_ID, AppLanguage.EN);

        assertThat(result.data()).isNull();
    }

    // ── Отчёты бота на языке пользователя ──────────────────

    @Test
    void dayReportAsksAiInUserLanguage() {
        when(dishService.getTodayDishes(USER_ID)).thenReturn(List.of(dish("2026-10-02T02:00:00Z")));
        when(ai.fetchCreativeResponse(anyString(), anyString(), any(), anyString(), any())).thenReturn("ok");

        service.getDayAiReport(USER_ID);

        // Английскому пользователю — английский промпт, язык и в начале, и в конце задания:
        // по русской инструкции модель вставляла русские слова
        assertThat(creativePrompts()).singleElement().asString()
                .contains("RESPONSE LANGUAGE: English.")
                .contains("Response language: English — from the first word to the last")
                .doesNotContain("ЯЗЫК ОТВЕТА")
                // 02:00 UTC → 09:00 у пользователя (UTC+7)
                .contains("09:00 — Oatmeal");
    }

    // ── Helpers ────────────────────────────────────────────

    /** Промпты всех творческих (высокая температура) запросов к ИИ. */
    private List<String> creativePrompts() {
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(ai, atLeast(0)).fetchCreativeResponse(anyString(), prompt.capture(), any(), anyString(), any());
        return prompt.getAllValues();
    }

    private void givenDishes(Dish... dishes) {
        when(dishService.getAllDishedByUserIdAndPeriod(USER_ID, FROM, TO)).thenReturn(List.of(dishes));
    }

    private void givenAiAnswers(String response) {
        when(ai.fetchJsonResponse(anyString(), anyString(), any(), anyString(), any())).thenReturn(response);
    }

    private static Dish dish(String createdUtc) {
        return new Dish()
                .setId(1L)
                .setUserId(USER_ID)
                .setName("Oatmeal")
                .setCategory(Dish.FoodCategory.values()[0])
                .setCalories(350)
                .setProteins(12)
                .setFats(8)
                .setCarbohydrates(55)
                .setWeight(250)
                .setAiConfidence(90)
                .setCreated(Instant.parse(createdUtc));
    }
}
