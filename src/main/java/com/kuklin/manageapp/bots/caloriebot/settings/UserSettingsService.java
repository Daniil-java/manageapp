package com.kuklin.manageapp.bots.caloriebot.settings;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kuklin.manageapp.common.web.error.ErrorParams;
import com.kuklin.manageapp.common.web.error.ErrorResponseException;
import com.kuklin.manageapp.bots.caloriebot.web.error.ErrorStatus;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.List;
import java.util.Optional;

/**
 * Сервис для пользовательских настроек
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserSettingsService {
    // Интервал напоминаний о еде: шедулер проверяет раз в 20 минут, чаще часа — спам, реже суток — смысла нет
    static final int MEAL_REMINDER_INTERVAL_MIN = 60;
    static final int MEAL_REMINDER_INTERVAL_MAX = 24 * 60;

    // Кеш языка: не больше стольких пользователей, лишние вытесняются (редко пишущие — первыми)
    static final int LANGUAGE_CACHE_MAX_SIZE = 10_000;
    // Кто не писал сутки — выпадает: при следующем сообщении язык просто перечитается из БД
    static final Duration LANGUAGE_CACHE_EXPIRE_AFTER_ACCESS = Duration.ofDays(1);

    private final UserSettingsRepository userSettingsRepository;
    private final PlatformTransactionManager transactionManager;
    // Язык читается на каждый текст (CalorieTexts.get) — 3–10 раз за апдейт. Пишется только в setLanguageCode,
    // там и сбрасываем. Optional.empty() — язык не выбран. Раньше был ConcurrentHashMap без лимита:
    // запись на каждого, кто хоть раз писал боту, до перезапуска
    private final Cache<Long, Optional<String>> languageCache = Caffeine.newBuilder()
            .maximumSize(LANGUAGE_CACHE_MAX_SIZE)
            .expireAfterAccess(LANGUAGE_CACHE_EXPIRE_AFTER_ACCESS)
            .build();

    // Для альтернативного варианта getOrCreate через самовызов — см. комментарий под методом.
    // Ссылка на собственный прокси — для вызова @Transactional-метода изнутри класса
//    @Autowired
//    @Lazy
//    private UserSettingsService self;

    public UserSettingsDto getSettingsDto(Long userId) {
        UserSettings settings = getOrCreate(userId);
        return UserSettingsDto.fromEntity(settings);
    }

    @Transactional
    public UserSettingsDto updateSettingsDto(Long userId, UserSettingsDto dto) {
        validateOrThrow(dto);
        UserSettings settings = getOrCreate(userId);

        // Обновляем поля сущности данными из DTO
        settings = dto.mergeToEntity(settings);
        return UserSettingsDto.fromEntity(userSettingsRepository.save(settings));
    }

    /**
     * Устанавливает таймзону пользователя с предварительной валидацией.
     */
    @Transactional
    public UserSettings setTimeZoneOrNull(Long userId, String tz) {
        // 1. Валидация
        if (!isValidTimeZone(tz)) {
            log.error("Attempt to set invalid time zone: {} for user: {}", tz, userId);
            return null;
        }

        // 2. Получение и обновление
        UserSettings settings = getOrCreate(userId);
        settings.setTimezoneId(tz);
        settings.setUpdatedAt(Instant.now());

        log.info("Timezone for user {} successfully updated to {}", userId, tz);
        return userSettingsRepository.save(settings);
    }

    /** Код языка из настроек или null, если пользователь язык не выбирал. Настройки не создаёт. */
    public String findLanguageCode(Long userId) {
        return languageCache.get(userId, id -> userSettingsRepository.findById(id)
                        .map(UserSettings::getLanguage))
                .orElse(null);
    }

    /** Сохраняет код языка; null — сбросить выбор (вернуться к языку по умолчанию). */
    @Transactional
    public void setLanguageCode(Long userId, String languageCode) {
        UserSettings settings = getOrCreate(userId);
        settings.setLanguage(languageCode);
        userSettingsRepository.save(settings);
        evictLanguageAfterCommit(userId);
        log.info("Language for user {} set to {}", userId, languageCode);
    }

    // Сбрасываем и сейчас, и после транзакции: чтение до коммита положило бы в кэш ещё старый язык
    private void evictLanguageAfterCommit(Long userId) {
        languageCache.invalidate(userId);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                languageCache.invalidate(userId);
            }
        });
    }

    /**
     * Проверяет, существует ли такая таймзона в системе.
     */
    public static boolean isValidTimeZone(String tz) {
        if (tz == null || tz.isBlank()) return false;
        try {
            ZoneId.of(tz);
            return true;
        } catch (DateTimeException e) {
            return false;
        }
    }

    /**
     * Часовой пояс пользователя. Только читает: если настроек ещё нет — пояс по умолчанию,
     * тот же, что получили бы созданные настройки. Безопасно в @Transactional(readOnly = true).
     * Сами настройки создаются при обращении к боту ({@code TelegramCalorieBotFacade}) — от строки
     * в user_settings зависят шедулеры ежедневного отчёта и напоминаний.
     */
    public ZoneId getZoneId(Long userId) {
        return userSettingsRepository.findById(userId)
                .map(UserSettings::getZoneId)
                .orElse(ZoneId.of(UserSettings.DEF_TIMEZONE));
    }

    //Получение и создание настроек пользователя
    public UserSettings getOrCreate(Long userId) {
        Optional<UserSettings> optSettings = userSettingsRepository.findById(userId);

        if (optSettings.isPresent()) {
            return optSettings.get();
        }

        // Первый заход нового пользователя: клиент шлёт несколько запросов параллельно, и каждый
        // пытается создать настройки. Создаём в отдельной транзакции — проигравший гонку ловит
        // нарушение первичного ключа, не ломая транзакцию вызывающего кода, и читает уже созданное.
        TransactionTemplate newTransaction = new TransactionTemplate(transactionManager);
        newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            newTransaction.executeWithoutResult(status ->
                    userSettingsRepository.saveAndFlush(UserSettings.createDefaultSettings(userId)));
        } catch (DataIntegrityViolationException e) {
            log.debug("Settings for user {} were created by a concurrent request", userId);
        }

        return userSettingsRepository.findById(userId).orElseThrow();
    }

    // Альтернатива TransactionTemplate — то же самое через самовызов и аннотацию.
    // Чтобы включить: раскомментировать поле self и метод ниже, а блок с TransactionTemplate
    // в getOrCreate заменить на:
    //
    //        try {
    //            // Через self, а не this — иначе вызов идёт мимо прокси и @Transactional не срабатывает
    //            self.createDefaultInNewTransaction(userId);
    //        } catch (DataIntegrityViolationException e) {
    //            log.debug("Settings for user {} were created by a concurrent request", userId);
    //        }
    //
    // Метод обязан быть public — прокси не перехватывает приватные методы.
//    @Transactional(propagation = Propagation.REQUIRES_NEW)
//    public void createDefaultInNewTransaction(Long userId) {
//        userSettingsRepository.saveAndFlush(UserSettings.createDefaultSettings(userId));
//    }

    // ---------- DAILY SUMMARY ----------

    //Включение отчета о дневных итогах
    @Transactional
    public UserSettings enableDailySummaryOrNull(Long userId) {
        UserSettings settings = getOrCreate(userId);
        settings.setDailySummaryEnabled(true);
        settings.setUpdatedAt(Instant.now());
        return userSettingsRepository.save(settings);
    }

    //Установки времени уведомления ежедневного отчета
    @Transactional
    public UserSettings setDailySummaryTimeOrNull(Long userId, int hour) {
        if (!validateHour(hour)) {
            return null;
        }
        UserSettings settings = getOrCreate(userId);
        settings.setDailySummaryHour(hour);
        settings.setUpdatedAt(Instant.now());
        return userSettingsRepository.save(settings);
    }

    //Отключение уведомления ежедневного отчета
    @Transactional
    public UserSettings disableDailySummary(Long userId) {
        UserSettings settings = getOrCreate(userId);
        settings.setDailySummaryEnabled(false);
        settings.setUpdatedAt(Instant.now());
        return userSettingsRepository.save(settings);
    }

    /**
     * Проверка: нужно ли сейчас отправить daily summary этому пользователю.
     * nowUtc – текущее время в UTC (Instant.now()).
     */
    public boolean shouldSendDailySummary(UserSettings settings, Instant nowUtc) {
        if (!settings.isRemindersEnabled() || !settings.isDailySummaryEnabled()) {
            return false;
        }

        ZoneId zoneId = settings.getZoneId();
        ZonedDateTime nowLocal = nowUtc.atZone(zoneId);

        // Проверяем только по часу (минуты = 0)
        if (nowLocal.getHour() != settings.getDailySummaryHour() || nowLocal.getMinute() != 0) {
            return false;
        }

        // Проверка, что сегодня ещё не отправляли
        Instant last = settings.getDailyLastReminder();
        if (last == null) {
            return true;
        }

        ZonedDateTime lastLocal = last.atZone(zoneId);
        return !isSameLocalDay(nowLocal, lastLocal);
    }

    // ---------- MEAL REMINDER ----------

    @Transactional
    public UserSettings enableMealReminderOrNull(Long userId) {
        UserSettings settings = getOrCreate(userId);
        settings.setMealReminderEnabled(true);
        settings.setUpdatedAt(Instant.now());
        return userSettingsRepository.save(settings);
    }

    @Transactional
    public UserSettings setMealReminderTimeOrNull(Long userId, int intervalMinutes) {
        if (!validatePositiveInterval(intervalMinutes)) {
            return null;
        }
        UserSettings settings = getOrCreate(userId);
        settings.setMealReminderIntervalMinutes(intervalMinutes);
        settings.setUpdatedAt(Instant.now());
        return userSettingsRepository.save(settings);
    }

    @Transactional
    public UserSettings disableMealReminder(Long userId) {
        UserSettings settings = getOrCreate(userId);
        settings.setMealReminderEnabled(false);
        settings.setUpdatedAt(Instant.now());
        return userSettingsRepository.save(settings);
    }

    /**
     * Проверка: можно ли отправить напоминание "ты давно не ел" (антиспам по последнему напоминанию).
     *
     * @param settings             настройки пользователя
     * @param nowUtc               текущее UTC
     * @param minutesSinceLastMeal сколько минут прошло с последнего приема пищи
     */
    public boolean shouldSendMealReminder(UserSettings settings,
                                          Instant nowUtc,
                                          long minutesSinceLastMeal) {
        if (!settings.isRemindersEnabled() || !settings.isMealReminderEnabled()) {
            return false;
        }

        int interval = settings.getMealReminderIntervalMinutes();
        if (minutesSinceLastMeal < interval) {
            return false;
        }

        Instant lastReminder = settings.getMealLastReminderUtc();
        if (lastReminder == null) {
            return true;
        }

        long sinceLastReminder = Duration.between(lastReminder, nowUtc).toMinutes();
        // не шлём чаще, чем раз в interval минут
        return sinceLastReminder >= interval;
    }

    // ---------- COMMON ----------

    /**
     * Проверка настроек из API до сохранения (null — поле не меняется).
     * Без неё таймзона «Foo/Bar» ломала getZoneId() во всех запросах пользователя и в шедулерах,
     * час 99 — ежедневный отчёт, интервал 0 — напоминания о еде.
     */
    static void validateOrThrow(UserSettingsDto dto) {
        if (dto.getTimezone() != null && !isValidTimeZone(dto.getTimezone())) {
            throw new ErrorResponseException(ErrorStatus.INVALID_TIMEZONE);
        }
        if (dto.getDailySummaryHour() != null && !validateHour(dto.getDailySummaryHour())) {
            throw new ErrorResponseException(ErrorStatus.INVALID_DAILY_SUMMARY_HOUR);
        }
        Integer interval = dto.getMealReminderIntervalMinutes();
        if (interval != null && (interval < MEAL_REMINDER_INTERVAL_MIN || interval > MEAL_REMINDER_INTERVAL_MAX)) {
            throw new ErrorResponseException(ErrorStatus.INVALID_MEAL_REMINDER_INTERVAL,
                    ErrorParams.range(MEAL_REMINDER_INTERVAL_MIN, MEAL_REMINDER_INTERVAL_MAX));
        }
    }

    private static boolean validateHour(int hour) {
        return hour >= 0 && hour <= 23;
    }

    private boolean validatePositiveInterval(int minutes) {
        return minutes > 0;
    }

    private boolean isSameLocalDay(ZonedDateTime a, ZonedDateTime b) {
        return a.getYear() == b.getYear()
                && a.getMonthValue() == b.getMonthValue()
                && a.getDayOfMonth() == b.getDayOfMonth();
    }

    public List<UserSettings> getAllUserSettingWithEnabledDailySummary(boolean isEnabled) {
        return userSettingsRepository.findActiveSettingsForEnabledDailySummary(isEnabled, BotIdentifier.CALORIE_BOT);
    }

    public List<UserSettings> getAllUserSettingWithEnabledMealReminder() {
        return userSettingsRepository.findAllUsersReadyForMealReminder(Instant.now(), BotIdentifier.CALORIE_BOT.name());
    }

    // Отметки времени пишем одним UPDATE одной колонки, а не load → set → save всей сущности:
    // save затёр бы настройки, которые пользователь поменял между загрузкой и сохранением.
    // Строки нет — нечего отмечать: шедулеры работают только по существующим настройкам.
    public void updateDailyLastReminder(Long userId) {
        userSettingsRepository.updateDailyLastReminder(userId, Instant.now());
    }

    public void updateMealLastReminder(Long userId) {
        userSettingsRepository.updateMealLastReminder(userId, Instant.now());
    }

    // --- Разовые отметки: проверка и отметка одним UPDATE, true — занято этим вызовом ---

    /** Новички без блюд, которым ещё можно напомнить (FirstDishNudgeSchedulerProcessor). */
    public List<UserSettings> findFirstDishNudgeCandidates(Instant joinedAfter, int maxCount) {
        return userSettingsRepository.findFirstDishNudgeCandidates(joinedAfter, maxCount,
                BotIdentifier.CALORIE_BOT.name());
    }

    /** Записывали блюда позже dishAfter (RetentionReminderSchedulerProcessor). */
    public List<UserSettings> findRetentionReminderCandidates(Instant dishAfter) {
        return userSettingsRepository.findRetentionReminderCandidates(dishAfter, BotIdentifier.CALORIE_BOT.name());
    }

    /** @see UserSettingsRepository#claimFirstDishNudge */
    public boolean claimFirstDishNudge(Long userId, int sentCount, int newCount) {
        return userSettingsRepository.claimFirstDishNudge(userId, sentCount, newCount) > 0;
    }

    /** Вкл/выкл мотивирующие напоминания (первые дни, серия, возврат, пинки новичку): экран настроек и кнопка 🔕. */
    public void setRetentionRemindersEnabled(Long userId, boolean enabled) {
        getOrCreate(userId);
        userSettingsRepository.updateRetentionRemindersEnabled(userId, enabled, Instant.now());
    }

    /** @see UserSettingsRepository#claimFirstDishFollowUp */
    public boolean claimFirstDishFollowUp(Long userId, Instant now) {
        return userSettingsRepository.claimFirstDishFollowUp(userId, now) > 0;
    }

    /** @see UserSettingsRepository#claimFirstDishSample */
    public boolean claimFirstDishSample(Long userId, Instant now) {
        return userSettingsRepository.claimFirstDishSample(userId, now) > 0;
    }

    /** @see UserSettingsRepository#claimFirstInvitePrompt */
    public boolean claimFirstInvitePrompt(Long userId, Instant now) {
        return userSettingsRepository.claimFirstInvitePrompt(userId, now) > 0;
    }

    /** @see UserSettingsRepository#claimInvitePrompt */
    public boolean claimInvitePrompt(Long userId, Instant now, Instant joinedBefore, Instant promptedBefore) {
        return userSettingsRepository.claimInvitePrompt(userId, now, joinedBefore, promptedBefore) > 0;
    }

    /** Пользователи калорийного бота, у которых Premium заканчивается в (now, until]. */
    public List<Long> findPremiumEndingUserIds(Instant now, Instant until) {
        return userSettingsRepository.findPremiumEndingUserIds(BotIdentifier.CALORIE_BOT, now, until);
    }

    /** @see UserSettingsRepository#claimPremiumEndingNotice */
    public boolean claimPremiumEndingNotice(Long userId, Instant endAt) {
        return userSettingsRepository.claimPremiumEndingNotice(userId, endAt) > 0;
    }

    // --- Отложенное приветствие /start (StartUpdateHandler) ---

    /**
     * Отложить приветствие /start до выбора языка. null не затирает уже отложенное.
     *
     * @see UserSettingsRepository#savePendingStart
     */
    public void savePendingStart(Long userId, String calculator, Integer trialDays, Integer bonusDays) {
        getOrCreate(userId);
        userSettingsRepository.savePendingStart(userId, calculator, trialDays, bonusDays);
    }

    /**
     * Забрать отложенное приветствие: настройки с полями pending_start_* как они были, в базе поля очищены.
     * Пусто — настроек нет.
     */
    public Optional<UserSettings> takePendingStart(Long userId) {
        Optional<UserSettings> settings = userSettingsRepository.findById(userId);
        userSettingsRepository.clearPendingStart(userId);
        return settings;
    }

}
