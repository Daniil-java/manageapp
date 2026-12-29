package com.kuklin.manageapp.bots.caloriebot.report;

import com.kuklin.manageapp.aiconversation.models.enums.AiMessageType;
import com.kuklin.manageapp.bots.caloriebot.settings.UserSettingsService;
import com.kuklin.manageapp.bots.caloriebot.weight.WeightEntryService;
import com.kuklin.manageapp.bots.caloriebot.weight.WeightEntry;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfileService;
import com.kuklin.manageapp.bots.caloriebot.profile.UserNutritionProfile;
import com.kuklin.manageapp.bots.caloriebot.dish.DishService;
import com.kuklin.manageapp.bots.caloriebot.fasting.FastingDayService;
import com.kuklin.manageapp.bots.caloriebot.dish.Dish;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kuklin.manageapp.aiconversation.models.AiUsageContext;
import com.kuklin.manageapp.aiconversation.models.enums.AiOperation;
import com.kuklin.manageapp.aiconversation.providers.impl.OpenAiProviderProcessor;
import com.kuklin.manageapp.bots.caloriebot.bot.TelegramCaloriesBotKeyComponents;
import com.kuklin.manageapp.bots.caloriebot.access.model.AccessResult;
import com.kuklin.manageapp.bots.caloriebot.access.model.BotFeature;
import com.kuklin.manageapp.bots.caloriebot.access.RequiresFeature;
import com.kuklin.manageapp.bots.caloriebot.dish.ai.AiInputLimitsProperties;
import com.kuklin.manageapp.bots.caloriebot.i18n.AppLanguage;
import com.kuklin.manageapp.bots.caloriebot.i18n.CalorieTexts;
import com.kuklin.manageapp.bots.caloriebot.i18n.PdfTextKeys;
import com.kuklin.manageapp.bots.caloriebot.report.ai.ReportAiPayloadRecord;
import com.kuklin.manageapp.bots.caloriebot.report.ai.ReportAiResponse;
import com.kuklin.manageapp.bots.caloriebot.report.dto.NutrientStats;
import com.kuklin.manageapp.bots.caloriebot.report.dto.ReportKind;
import com.kuklin.manageapp.bots.caloriebot.report.dto.ReportSource;
import com.kuklin.manageapp.bots.caloriebot.report.dto.ReportStats;
import com.kuklin.manageapp.bots.caloriebot.report.pdf.PdfTexts;
import com.kuklin.manageapp.bots.caloriebot.report.ai.InsightPayloadRecord;
import com.kuklin.manageapp.common.web.error.ErrorResponseException;
import com.kuklin.manageapp.bots.caloriebot.web.error.ErrorStatus;
import com.kuklin.manageapp.bots.caloriebot.report.ai.DayReportPrompt;
import com.kuklin.manageapp.bots.caloriebot.report.ai.GoalPromptRules;
import com.kuklin.manageapp.bots.caloriebot.report.ai.ReportPrompts;
import com.kuklin.manageapp.bots.caloriebot.report.pdf.HtmlPdfRenderer;
import com.kuklin.manageapp.bots.caloriebot.report.pdf.ReportHtml;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Сервис для формирования аналитической отчетности.
 * Считает метрики по данным из БД, просит ИИ объяснить их и рендерит итоговый PDF-документ.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReportService {

    // --- Ресурсы для генерации PDF ---
    private static final String REPORT_TEMPLATE_PATH = "templates/report.html";
    private static final String MASCOT_PATH = "static/calorie/landing/zefirka.svg";
    private static final String IMAGES_BASE_URL = "/static/images";

    // --- Плейсхолдеры данных в HTML-шаблоне ---
    private static final String VAR_TITLE = "{{TITLE}}";
    private static final String VAR_MASCOT = "{{MASCOT}}";
    private static final String VAR_FOOTER_TEXT = "{{FOOTER_TEXT}}";
    private static final String VAR_COVER = "{{COVER}}";
    private static final String VAR_EMPTY = "{{EMPTY}}";
    private static final String VAR_CALENDAR = "{{CALENDAR}}";
    private static final String VAR_CALORIES = "{{CALORIES}}";
    private static final String VAR_WEIGHT = "{{WEIGHT}}";
    private static final String VAR_ENERGY = "{{ENERGY}}";
    private static final String VAR_MACROS = "{{MACROS}}";
    private static final String VAR_NUTRIENTS = "{{NUTRIENTS}}";
    private static final String VAR_RHYTHM = "{{RHYTHM}}";
    private static final String VAR_TOP = "{{TOP}}";
    private static final String VAR_PATTERNS = "{{PATTERNS}}";
    private static final String VAR_SWAPS = "{{SWAPS}}";
    private static final String VAR_CATEGORIES = "{{CATEGORIES}}";
    private static final String VAR_WATER = "{{WATER}}";
    private static final String VAR_DAILY = "{{DAILY}}";
    private static final String VAR_DISHES = "{{DISHES}}";
    private static final String VAR_QUALITY = "{{QUALITY}}";

    private static final String EMOJI_VARIATION = "️";

    // Минимум разных дней с записями еды, чтобы инсайт имел смысл
    private static final int INSIGHT_MIN_DAYS_WITH_DISHES = 3;

    private final DishService dishService;
    private final UserNutritionProfileService userNutritionProfileService;
    private final UserSettingsService userSettingsService;
    private final WeightEntryService weightEntryService;
    private final ReportSourceLoader reportSourceLoader;
    private final FastingDayService fastingDayService;
    private final OpenAiProviderProcessor openAiProviderProcessor;
    private final TelegramCaloriesBotKeyComponents components;
    private final AiInputLimitsProperties aiInputLimits;
    private final CalorieTexts calorieTexts;
    // Шаблон и маскот не меняются, пока приложение работает: читаем с диска один раз, а не на каждый PDF
    private final Map<String, String> resources = new ConcurrentHashMap<>();
    // Бин Spring: в нём уже есть java.time и даты строкой ISO (даты блюд в JSON для ИИ)
    private final ObjectMapper mapper;


    /**
     * Данные пользователя за период для ИИ-инсайтов, загруженные одним заходом.
     */
    private record InsightData(List<Dish> dishes,
                               List<WeightEntry> weights,
                               List<LocalDate> fastingDays,
                               UserNutritionProfile profile,
                               ZoneId zoneId) {
    }

    // --- ПУБЛИЧНОЕ API ---

    /**
     * PDF-отчёт за последние 7 дней: обложка с главными цифрами, графики, разбор ИИ и блюда по дням.
     */
    @RequiresFeature(value = BotFeature.REPORT_PDF_WEEK, botIdentifier = BotIdentifier.CALORIE_BOT)
    public AccessResult<byte[]> buildWeeklyPdfReportOrNull(Long userId) {
        return AccessResult.success(buildPdfReportOrNull(ReportKind.WEEK, Instant.now(), userId));
    }

    /**
     * PDF-отчёт за последние 30 дней: то же, что недельный, плюс календарь соблюдения нормы.
     */
    @RequiresFeature(value = BotFeature.REPORT_PDF_MONTH, botIdentifier = BotIdentifier.CALORIE_BOT)
    public AccessResult<byte[]> buildMonthlyPdfReportOrNull(Long userId) {
        return AccessResult.success(buildPdfReportOrNull(ReportKind.MONTH, Instant.now(), userId));
    }

    /**
     * PDF-отчёт за выбранные дни from–to, не длиннее недели. Доступ — как у недельного.
     */
    @RequiresFeature(value = BotFeature.REPORT_PDF_WEEK, botIdentifier = BotIdentifier.CALORIE_BOT)
    public AccessResult<byte[]> buildShortPeriodPdfReportOrNull(Long userId, LocalDate from, LocalDate to) {
        return AccessResult.success(buildPeriodPdfReportOrNull(from, to, Instant.now(), userId));
    }

    /**
     * PDF-отчёт за выбранные дни from–to, длиннее недели. Доступ — как у месячного.
     */
    @RequiresFeature(value = BotFeature.REPORT_PDF_MONTH, botIdentifier = BotIdentifier.CALORIE_BOT)
    public AccessResult<byte[]> buildLongPeriodPdfReportOrNull(Long userId, LocalDate from, LocalDate to) {
        return AccessResult.success(buildPeriodPdfReportOrNull(from, to, Instant.now(), userId));
    }

    /**
     * Генерирует ИИ-инсайт для страницы Insights (саммари или шаблоны поведения за период).
     * Возвращает JSON-ответ ИИ как есть (структура зависит от типа) или null, если ИИ ответил с ошибкой.
     *
     * @throws ErrorResponseException AI_INSIGHT_NOT_ENOUGH_DATA — если еду записывали меньше чем в
     *                                {@value #INSIGHT_MIN_DAYS_WITH_DISHES} разных днях. ИИ в этом случае не вызывается.
     */
    public AccessResult<String> getAiInsightReport(AiInsightType type, Instant from, Instant to, Long userId,
                                                   AppLanguage language) {
        InsightData data = loadInsightData(userId, from, to);

        long daysWithDishes = data.dishes().stream()
                .filter(d -> d.getCreated() != null)
                .map(d -> d.getCreated().atZone(data.zoneId()).toLocalDate())
                .distinct()
                .count();
        if (daysWithDishes < INSIGHT_MIN_DAYS_WITH_DISHES) {
            throw new ErrorResponseException(ErrorStatus.AI_INSIGHT_NOT_ENOUGH_DATA);
        }

        try (var ignored = AiUsageContext.open(userId, AiOperation.INSIGHT)) {
            var payload = InsightPayloadRecord.of(data.profile(), data.dishes(), data.weights(), data.fastingDays(), data.zoneId(),
                    aiInputLimits.getInsightMaxDishes());
            String jsonContext = mapper.writeValueAsString(payload);

            ReportPrompts prompts = ReportPrompts.of(language);
            String request = switch (type) {
                case WEEKLY_SUMMARY, MONTHLY_SUMMARY -> prompts.insightSummary();
                case PATTERNS_WEEK, PATTERNS_MONTH -> prompts.insightPatterns();
            };

            String prompt = prompts.persona() + String.format(request, prompts.buildPeriodLabel(type.getPeriodDays()),
                    language.getNativeName(), jsonContext, GoalPromptRules.buildRules(data.profile(), language));
            String response = openAiProviderProcessor.fetchJsonResponse(
                    components.getAiKey(),
                    prompt,
                    BotIdentifier.CALORIE_BOT,
                    "AI INSIGHT " + type,
                    AiMessageType.TEXT
            );

            // JSON-режим гарантирует JSON, но проверяем — в jsonb всё равно ляжет только валидный
            mapper.readTree(response);
            return AccessResult.success(response);
        } catch (Exception e) {
            log.error("Failed to build AI insight {} for user {}", type, userId, e);
            return AccessResult.success(null);
        }
    }

    /**
     * Формирует текстовый ИИ-анализ питания пользователя за текущие сутки.
     */
    @RequiresFeature(value = BotFeature.REPORT_DAY, botIdentifier = BotIdentifier.CALORIE_BOT)
    public AccessResult<String> getDayAiReport(Long userId) {
        List<Dish> dishes = dishService.getTodayDishes(userId);
        UserNutritionProfile profile = userNutritionProfileService.getOrCreateProfile(userId);
        ZonedDateTime userTime = ZonedDateTime.now(userSettingsService.getZoneId(userId));

        String prompt = DayReportPrompt.buildPrompt(profile, dishes, userTime,
                calorieTexts.languageOf(userId), ThreadLocalRandom.current());

        try (var ignored = AiUsageContext.open(userId, AiOperation.DAY_REPORT)) {
            return AccessResult.success(fetchCreativeAiResponse(prompt, "AI DAY REPORT"));
        }
    }

    // --- PDF-ОТЧЁТ ---

    /**
     * Собирает PDF за последние kind.getDays() дней по таймзоне пользователя, включая сегодняшний.
     * ИИ не ответил — отчёт всё равно собирается, без блоков ИИ. null — не получилось отрендерить.
     */
    byte[] buildPdfReportOrNull(ReportKind kind, Instant now, Long userId) {
        return buildPdfReportOrNull(() -> reportSourceLoader.loadLastDays(kind, now, userId), kind.getTitleKey(),
                now, userId);
    }

    /**
     * Собирает PDF за дни from–to включительно по таймзоне пользователя. До 30 дней — раскладка недельного
     * (с блюдами по дням), от 30 — месячного (с календарём). Заголовок — «Отчёт за период».
     */
    byte[] buildPeriodPdfReportOrNull(LocalDate from, LocalDate to, Instant now, Long userId) {
        return buildPdfReportOrNull(() -> reportSourceLoader.loadPeriod(from, to, userId), PdfTextKeys.TITLE_PERIOD,
                now, userId);
    }

    private byte[] buildPdfReportOrNull(Supplier<ReportSource> sourceLoader, String titleKey, Instant now, Long userId) {
        try (var ignored = AiUsageContext.open(userId, AiOperation.PDF_REPORT)) {
            ReportSource source = sourceLoader.get();
            ReportStats stats = ReportStatsCalculator.buildStats(source);
            NutrientStats nutrients = NutrientStatsCalculator.buildOrNull(source);
            PdfTexts texts = new PdfTexts(calorieTexts, calorieTexts.languageOf(userId));
            ReportAiResponse ai = stats.hasFood() ? fetchReportAiOrEmpty(stats, nutrients, source, texts) : ReportAiResponse.empty();

            String html = fillTemplateOrNull(source, stats, nutrients, ai, texts, titleKey, now);
            return html != null ? HtmlPdfRenderer.renderPdfOrNull(html, getClass().getResource(IMAGES_BASE_URL).toString()) : null;
        } catch (Exception e) {
            log.error("Failed to build {} PDF report for user {}", titleKey, userId, e);
            return null;
        }
    }

    /**
     * Просит ИИ объяснить посчитанные метрики: главная фраза, шаблоны поведения, замены.
     * Ошибка ИИ не ломает отчёт — блоки ИИ просто не показываются.
     */
    private ReportAiResponse fetchReportAiOrEmpty(ReportStats stats, NutrientStats nutrients, ReportSource source,
                                                  PdfTexts texts) {
        try {
            var payload = ReportAiPayloadRecord.of(stats, source.profile(), source.dishes(), source.zoneId(), nutrients);
            ReportPrompts prompts = ReportPrompts.of(texts.language());
            String prompt = prompts.persona() + String.format(prompts.report(),
                    stats.days().size(), texts.language().getNativeName(), mapper.writeValueAsString(payload),
                    GoalPromptRules.buildRules(source.profile(), texts.language()));
            String response = openAiProviderProcessor.fetchJsonResponse(
                    components.getAiKey(),
                    prompt,
                    BotIdentifier.CALORIE_BOT,
                    "PDF REPORT " + source.kind(),
                    AiMessageType.TEXT
            );
            ReportAiResponse ai = response != null ? mapper.readValue(response, ReportAiResponse.class) : null;
            return ai != null ? ai : ReportAiResponse.empty();
        } catch (Exception e) {
            log.error("AI part of {} PDF report failed", source.kind(), e);
            return ReportAiResponse.empty();
        }
    }

    /**
     * Наполняет HTML-шаблон: сначала тексты словаря {{pdf.…}}, потом данные — {{pdf.…}} в ответе ИИ подставляться не должны.
     */
    private String fillTemplateOrNull(ReportSource source, ReportStats stats, NutrientStats nutrients, ReportAiResponse ai,
                                      PdfTexts texts, String titleKey, Instant now) {
        String template = getCachedResourceOrNull(REPORT_TEMPLATE_PATH);
        String mascot = getCachedResourceOrNull(MASCOT_PATH);
        if (template == null || mascot == null) return null;

        boolean month = source.kind() == ReportKind.MONTH;
        String footer = texts.get(PdfTextKeys.FOOTER,
                texts.formatDate(stats.startDate(), PdfTextKeys.DATE_DAY), texts.formatDate(stats.endDate(), PdfTextKeys.DATE));

        // U+FE0F (вариант эмодзи после ⚖️, 🗓️) — у монохромного шрифта нет такого символа, остался бы пустой квадрат
        return texts.localizeTemplate(template)
                .replace(VAR_TITLE, ReportHtml.escapeHtml(texts.get(titleKey)))
                .replace(VAR_MASCOT, sizeSvg(mascot, 14, 13))
                .replace(VAR_FOOTER_TEXT, ReportHtml.escapeHtml(footer))
                .replace(VAR_COVER, ReportHtml.buildCover(stats, ai, source.profile(), texts, sizeSvg(mascot, 66, 62),
                        ZonedDateTime.ofInstant(now, source.zoneId()), titleKey))
                .replace(VAR_EMPTY, ReportHtml.buildEmpty(stats, texts))
                .replace(VAR_CALENDAR, month ? ReportHtml.buildCalendar(stats, texts) : "")
                .replace(VAR_CALORIES, ReportHtml.buildCaloriesSection(stats, texts))
                .replace(VAR_WEIGHT, ReportHtml.buildWeightSection(stats, texts))
                .replace(VAR_ENERGY, ReportHtml.buildEnergySection(stats, source.profile(), texts))
                .replace(VAR_MACROS, ReportHtml.buildMacrosSection(stats, texts))
                .replace(VAR_NUTRIENTS, ReportHtml.buildNutrientsSection(nutrients, ai, texts))
                .replace(VAR_RHYTHM, ReportHtml.buildRhythmSection(stats, texts))
                .replace(VAR_TOP, ReportHtml.buildTopSection(stats, texts))
                .replace(VAR_PATTERNS, ReportHtml.buildPatternsSection(ai, texts))
                .replace(VAR_SWAPS, ReportHtml.buildSwapsSection(ai, texts))
                .replace(VAR_CATEGORIES, ReportHtml.buildCategoriesSection(stats, texts))
                .replace(VAR_WATER, ReportHtml.buildWaterSection(stats, texts))
                .replace(VAR_DAILY, ReportHtml.buildDailySection(stats, texts))
                .replace(VAR_DISHES, month ? "" : ReportHtml.buildDishesSection(source.dishes(), source.zoneId(), texts))
                .replace(VAR_QUALITY, ReportHtml.buildQualitySection(stats, texts))
                .replace(EMOJI_VARIATION, "");
    }

    /** Размер inline-SVG маскота: у файла есть только viewBox. */
    private static String sizeSvg(String svg, int width, int height) {
        return svg.replace("<svg ", "<svg width=\"" + width + "\" height=\"" + height + "\" ");
    }


    // --- УТИЛИТЫ ---

    private InsightData loadInsightData(Long userId, Instant from, Instant to) {
        ZoneId zone = userSettingsService.getZoneId(userId);
        List<Dish> dishes = dishService.getAllDishedByUserIdAndPeriod(userId, from, to);
        Set<LocalDate> dishDays = dishes.stream()
                .filter(d -> d.getCreated() != null)
                .map(d -> d.getCreated().atZone(zone).toLocalDate())
                .collect(Collectors.toSet());
        List<LocalDate> fastingDays = fastingDayService
                .findMarkedDays(userId, LocalDate.ofInstant(from, zone), LocalDate.ofInstant(to, zone)).stream()
                .filter(day -> !dishDays.contains(day))
                .sorted()
                .toList();
        return new InsightData(
                dishes,
                weightEntryService.getLastWeights(userId, InsightPayloadRecord.WEIGHTS_LIMIT),
                fastingDays,
                userNutritionProfileService.getOrCreateProfile(userId),
                zone
        );
    }

    /**
     * Обертка для запросов к OpenAiProviderProcessor.
     */
    private String fetchCreativeAiResponse(String prompt, String loggingContext) {
        return openAiProviderProcessor.fetchCreativeResponse(
                components.getAiKey(),
                prompt,
                BotIdentifier.CALORIE_BOT,
                loggingContext,
                AiMessageType.TEXT
        );
    }

    /** Текстовый файл из ресурсов, прочитанный один раз. Не прочитался — null, в кэш не кладём, попробуем снова. */
    private String getCachedResourceOrNull(String path) {
        return resources.computeIfAbsent(path, this::loadResourceOrNull);
    }

    /**
     * Загружает текстовый файл из ресурсов.
     */
    private String loadResourceOrNull(String path) {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(path)) {
            return is != null ? new String(is.readAllBytes(), StandardCharsets.UTF_8) : null;
        } catch (Exception e) {
            log.error("Resource loading failed: {}", path, e);
            return null;
        }
    }
}
