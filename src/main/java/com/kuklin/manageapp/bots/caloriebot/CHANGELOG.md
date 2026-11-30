## 0.0.97 (30.11.2026)
[et-131] — Мотивирующие напоминания: выключатель в настройках и «🔕 Не напоминать» под ними
* Зачем: новые напоминания можно было выключить только общим выключателем — вместе с итогами дня. Раздражённый человек скорее заблокирует бота, чем пойдёт в настройки.
* user_settings.retention_reminders_enabled (миграция 0.0.81, changeset 85), DEFAULT TRUE — включено всем, в том числе пришедшим раньше: напоминания новые, выключать было нечего. Кто выключил все напоминания общим выключателем, их не получит. Новым — UserSettings.DEF_RETENTION_REMINDERS_ENABLED.
* Выключатель действует на все напоминания с ReminderType.retention: пинки новичку без блюд, вечер первого дня, второй день, итоги первой недели, серия под угрозой, возврат. Фильтр — в выборках кандидатов (findFirstDishNudgeCandidates, findRetentionReminderCandidates). Итоги дня и «давно не ел» — своими настройками, как раньше.
* Кнопка «🔕 Не напоминать» последней строкой под мотивирующими напоминаниями (кроме итогов недели — это разовый подарок): выключает их, убирает кнопки под сообщением и отвечает «Хорошо, больше не буду так напоминать. Итоги дня останутся. Включить обратно — ⚙ Настройки → ⏰ Напоминания». Callback «remind RETENTION MUTE» → CalorieRemindersSettingsHandler.
* ⚙ Настройки → ⏰ Напоминания: новая кнопка «💪 Мотивирующие напоминания» — экран с пояснением, что это за сообщения, и кнопкой вкл/выкл. Строка состояния — на экране настроек и экране напоминаний.
* Переключение — одним UPDATE одной колонки (UserSettingsRepository.updateRetentionRemindersEnabled): не затирает настройки, изменённые параллельно. В API настроек мини-аппа (UserSettingsDto) — поле retentionRemindersEnabled, чтение и PUT.
* Исправлено: нажатие «🍽 Напоминания о еде» в настройках сразу переключало их (должно только открывать экран), а текст экрана показывал старое состояние. Теперь переключает только кнопка вкл/выкл.
* Тесты: CalorieRemindersSettingsHandlerTest (кнопка, «MUTE», экран без переключения, переключение, «🍽» больше не переключается при открытии), UserSettingsRetentionRepositoryTest (Postgres: старые строки получают TRUE, переключение меняет только свою колонку), SettingsTextsTest; кнопка 🔕 — в RetentionRemindersTest и FirstDishNudgeSchedulerProcessorTest.

[et-131] — Удержание новичков, этап 3: картинка-итог дня для Premium и итоги первой недели
* Зачем: вечерний итог был сухим текстом и у Premium, и у бесплатных — Premium не видно. Картинка с похвалами — то, чего ждёшь вечером, и то, что видно, за что платишь.
* SummaryCardService + шаблон templates/summarycard.html (1080×1350, стиль карточки «Поделиться днём», без реферальной ссылки — картинка личная): калории крупно и полоска нормы, шкалы БЖУ, блок «Чем можно гордиться» с 1–3 похвалами, две плашки. Полоски, маскот и чтение шаблона — общие с DayCardService (стали package-видимыми, кэш шаблонов — статический).
* Похвалы — SummaryPraises, по правилам, без ИИ (бесплатно и без выдумок), по важности. День: калории в норме ±10%, серия от 2 дней, белок от 90% нормы, норма воды, весь день записан (от 3 блюд); ничего не подошло — «День записан — это уже половина успеха». Неделя: 5+ из 7 дней, в среднем в норме, лучшая серия от 3 дней, белка хватало, 10+ блюд; иначе — «Первая неделя позади — N дней с записями».
* Вечерние итоги (DailySummarySchedulerProcessor): у Premium вместо текстового экрана «Сегодня» — картинка «✨ Итог дня» с кнопкой «📸 Поделиться днём» (TodayUpdateHandler.buildShareDayKeyboard), следом ИИ-разбор, как раньше. Картинка не отрисовалась — экран «Сегодня» текстом. Бесплатные — без изменений.
* Итоги первой недели (FirstWeekReminder, новый RetentionReminder, приоритет 3, тип FIRST_WEEK): утро 8-го дня после первого блюда (9–12), если записи были хотя бы в 2 днях из 7. Картинка за 7 дней с первого: средние по дням с записями (день без записей — «не вёл», а не 0 ккал), лучшая серия. Без Premium — в подписи «в Premium такая картинка каждый вечер, а ИИ разбирает твой день» и кнопка Premium. Один раз за всё время. Не отрисовалась — подпись текстом.
* Плашки: на дне — вода (если записана, иначе серия) и число блюд; на неделе — лучшая серия (если 5+ дней, иначе «N из 7 дней») и число блюд — чтобы не повторять похвалы.
* Тесты: SummaryPraisesTest (порядок, границы ±10%, без нормы, запасная похвала), SummaryCardServiceTest (рендер дня и недели 1080×1350, похвалы в шаблоне, средние, лучшая серия; превью с -Dreport.preview.dir), FirstWeek в RetentionRemindersTest, Premium-ветка в CalorieRemindersInactiveUsersTest.

[et-131] — Удержание новичков, этап 2: напоминания первых дней, серии и возврата
* Зачем: дни 1–5 после первого блюда были не покрыты — пинки получали только те, кто не записал ни одного блюда. Дальше было одно общее «давно не ел» каждые 3 часа.
* Новый шедулер RetentionReminderSchedulerProcessor (раз в 20 мин, в :05/:25/:45): кандидаты — записывали блюда за последние 6 дней. Факты о пользователе собираются один раз (RetentionContext, серия и вчерашние блюда — лениво). Напоминания (RetentionReminder) идут по приоритету (@Order), за прогон уходит одно — первое подошедшее, если разрешает ReminderService. Новое напоминание — новый бин, шедулер не меняется.
* «Второй день» (SecondDayReminder), 9–12 утра после дня первого блюда, сегодня пусто: «Вчера ты записал 3 блюда, 1050 ккал. Начни с завтрака» и кнопки «🔁 Как вчера: <блюдо>» для двух первых блюд вчерашнего дня. Один раз за всё время.
* Кнопка «🔁 Как вчера» — команда /repeatdish <id> (RepeatDishCalorieUpdateHandler): DishService.repeatDishOrNull копирует своё блюдо (КБЖУ, клетчатка, микронутриенты, вес, порции), время — сейчас; суточный лимит и проверка владельца — как у избранного. Ответ — обычная карточка с кнопками порций и серией; кнопки под напоминанием убираются, чтобы второе нажатие не записало блюдо дважды.
* Вечер первого дня (FirstDayEveningReminder), 18–21, меньше 3 блюд: «Первый день в дневнике: 1 приём пищи, 450 из 2000 ккал. Запиши ужин». Норма — если профиль заполнен. Один раз.
* Серия под угрозой (StreakAtRiskReminder), 19–22: серия от 2 дней, сегодня ни еды, ни воды. Вода тоже спасает серию — так и написано. Раз в день.
* Пропустил день (ComebackDayReminder), 12–15: последнее блюдо позавчера — «ничего страшного, запиши сегодня хотя бы одно». Пропал на 4–5 дней (ComebackLongReminder), 12–15: «дневник на месте — N дней с записями, рекорд — K подряд, начнём новую серию?». По одному за пропуск (с последнего блюда), дальше тишина.
* Третий пинок новичку без блюд (FirstDishNudgeSchedulerProcessor): на 3–4 день в обед, не раньше 60 ч после прихода — «ничего не взвешивай, просто сфоткай тарелку». MAX_NUDGES 3, кандидаты — пришедшие за 5 дней (было 3).
* «Давно не ел» (MealReminderSchedulerProcessor) теперь только в день, когда уже что-то записано (было — до 7 дней без записей), и не новичкам (первые 14 дней). Отсутствующих зовут напоминания о возврате, новичков — напоминания первых дней. Иначе «давно не ел» каждые 3 часа сразу набирало бы «три без ответа» и глушило бы «вернись».
* ReminderService: правила «новичку одно в день» и «три без ответа» считают только напоминания, зовущие вернуться (ReminderType.retention, у MEAL — false). Новые типы журнала: FIRST_DISH_THIRD, FIRST_DAY_EVENING, SECOND_DAY, STREAK_AT_RISK, COMEBACK_DAY, COMEBACK_LONG — с подписями в /utmstats.
* Тесты: RetentionRemindersTest (окна часов, условия, «один раз», тексты и кнопки), RetentionReminderSchedulerProcessorTest (приоритет, одно за прогон, общие правила, ленивая серия, сбой одного пользователя), RepeatDishCalorieUpdateHandlerTest; обновлены FirstDishNudgeSchedulerProcessorTest (третий пинок), CalorieRemindersInactiveUsersTest, ReminderServiceTest, ReminderLogRepositoryTest.

[et-131] — Удержание новичков, этап 1: серия дней подряд в обычном боте
* Зачем: серия считалась (StreakService) и была видна только в мини-аппе и на карточке «Поделиться днём». В боте человек не знал, что ему есть что терять, — напоминание «серия под угрозой» (этап 2) без этого не работает.
* Экран «Сегодня» (и вечерние итоги дня — это тот же экран): внизу «🔥 Серия: 5 дней подряд · рекорд 21 день». Сегодня ещё нет записей — «🔥 Серия 4 дня — запиши еду или воду сегодня, чтобы не прервать». Серии нет — строки нет. Прошлые дни при листании — без серии.
* Карточка первого блюда дня (фото, текст, голос, из избранного): под ней похвала — «🔥 Первый день серии! Запиши что-нибудь завтра…», «🔥 Серия: 2 дня подряд — так держать!», на 3, 7, 14, 21, 30, 50, 100, 200, 365 днях — «🎉 7 дней подряд! Это уже привычка 💪». Одно фото с несколькими блюдами — под последней карточкой. Остальные блюда дня и изменение порций — без похвалы.
* StreakTexts (report/telegram) — обе строки; день засчитывается, как и раньше, по еде или воде. Тексты streak.* в bot_ru/bot_en, склонение через ICU plural.
* Тесты: StreakTextsTest (склонения, рекорд, «под угрозой», похвала только первой записи дня), обновлён TodayUpdateHandlerDaysTest.

[et-131] — Удержание новичков, этап 0: журнал напоминаний и общие правила
* Зачем: впереди 6+ новых напоминаний для первых дней (итог первого дня, «второй день», возврат, серия). Без общих правил новичок получал бы по несколько сообщений в день, без журнала не видно, какое напоминание работает.
* Журнал calorie_reminder_log (миграция 0.0.80, changeset 84): кому, тип (ReminderType), когда ушло, когда после него записал блюдо. Блюдо в течение 3 ч после напоминания отмечает его сработавшим — по DishAddedEvent после коммита блюда (ReminderService.onDishAdded, запрос в своей транзакции).
* ReminderService.isAllowed — общие правила, их спрашивает каждый шедулер перед отправкой: тихие часы 23:00–09:00 по времени пользователя; новичку (первые 14 дней) — не больше одного напоминания за календарный день; 3 напоминания подряд без записанного после них блюда — молчим, пока не запишет. Итоги дня под правила не попадают — это отчёт, а не просьба вернуться.
* Подключены оба существующих напоминания: пинки новичку без блюд (FirstDishNudgeSchedulerProcessor) и «давно не было записей о еде» (MealReminderSchedulerProcessor). У второго тихие часы теперь до 09:00, а не до 07:00; после трёх напоминаний без ответа оно замолкает до следующего блюда (раньше слало по интервалу каждый день, пока не прошло 7 дней).
* /utmstats: блок «🔔 Напоминания» — сколько ушло каждого типа и после скольких записали блюдо в течение 3 ч, с процентом и итогом.
* Тесты: ReminderServiceTest (тихие часы, лимит новичка по местному дню, молчание после трёх, отметка, статистика), ReminderLogRepositoryTest (Postgres, без Docker пропускается), обновлены FirstDishNudgeSchedulerProcessorTest, CalorieRemindersInactiveUsersTest, UtmReportServiceTest.

## 0.0.96 (25.11.2026)
[et-128] — Premium снова дешевле: 150 / 350 ⭐, без годового тарифа
* Цены как до et-106: Premium Месяц — 150 ⭐, 3 месяца — 350 ⭐ (выгода те же 22%). Меняется price_minor у тех же тарифов CALORIE_PREMIUM_V2_MONTH / _THREE_MONTH — суточный лимит ИИ у них остаётся 150 (старые коды с лимитом 300 не возвращаем). Годовой CALORIE_PREMIUM_V2_YEAR — в ARCHIVED, купленные годовые подписки работают до конца срока (миграция 0.0.78, changeset 81).
* Кнопки «💎 Premium — от … ⭐» и цены с выгодой на кнопках тарифов берутся из базы — меняются сами.
* Картинки тарифов (static/images/caloriescreens/price/tarif_ru/en.png): 150 / 350 ⭐, плашки «12 месяцев — 1990 ⭐» больше нет.

## 0.0.95 (16.11.2026)
[et-127] — Клетчатка всем, витамины и минералы для Premium, блок «мало / норма / перебор» в PDF-отчёте
* Зачем: просили считать клетчатку, омега-3, ПНЖК и прочее. Клетчатка по блюду оценивается почти так же надёжно, как углеводы, — её всем. Витамины и минералы по фото — грубая оценка, поэтому только Premium и в отчёте как вывод, а не точная цифра.
* Блюдо (Dish): fiber — клетчатка на порцию, г; micronutrients — jsonb на порцию: saturatedFatG, addedSugarG, omega3G, pufaG, sodiumMg, potassiumMg, calciumMg, ironMg, magnesiumMg, vitaminCMg, vitaminDMcg, vitaminB12Mcg (enum Micronutrient, единица — в ключе). Хранятся итогом на порцию, как КБЖУ, и пересчитываются вместе с ней: ±10%, порции ➖➕, PATCH из мини-аппа с новым весом (Dish.scaleFiberAndMicronutrients). Старые блюда и ручной ввод — null. Избранное хранит их копию (user_favorite_dishes), добавленное из избранного их не теряет. DishDto отдаёт оба поля мини-аппу; PATCH их не задаёт — только пересчитывает за весом.
* Распознавание (фото, текст, голос): в схеме ответа ИИ — fiberPer100g для всех. Для Premium (активная подписка, пробный период тоже) — схема dishes_premium с micronutrientsPer100g и дописанные в конец инструкции про каждое вещество (DishCalorieBotPrompts.PHOTO_/TEXT_INSTRUCTIONS_PREMIUM): начало инструкций общее, кэш OpenAI работает для обоих. Ответ Premium длиннее примерно на 100 токенов на блюдо (~$0.001). Распознавание для канала — без микронутриентов.
* PDF-отчёт: блок «🌿 Клетчатка, витамины и минералы» после БЖУ — среднее в день против нормы, полоска и вывод «мало / норма / перебор», группы «Жиры и сахар» и «Витамины и минералы», подпись «примерная оценка ИИ». Без микронутриентов — только строка клетчатки и заголовок «Клетчатка»; нет и клетчатки — блока нет. Если микронутриенты есть не во все дни — «посчитаны по N из M дн.». Среднее — за дни, где у блюд есть эти данные (NutrientStatsCalculator). Нормы — по полу и возрасту из профиля (Micronutrient.getDailyNorm: железо 18/8 мг, кальций 1000/1200 мг, витамин D 15/20 мкг…), насыщенные жиры и добавленный сахар — не больше 10% нормы калорий, ПНЖК — от 6%, клетчатка 30/25 г. «Мало» — меньше 70% нормы, «перебор» — больше верхнего предела (натрий 2000 мг, насыщенные, сахар).
* ИИ отчёта получает nutrients (средние, нормы, статусы — ReportAiPayloadRecord.Nutrients) и пишет nutrientsTip — 1–2 предложения, что подтянуть или урезать и какими продуктами; совет — внизу блока. Может сделать один из паттернов про клетчатку или витамины.
* Экран «Сегодня» (и листание прошлых дней): в «ИТОГО» строка «🌿 Клетчатка: 6 / 25 г», если ИИ оценил её хотя бы у одного блюда дня (DishTexts.buildDiaryText, macro.label.fiber). Норма — по полу из профиля.
* Дневной ИИ-отчёт: в «Итогах дня» — «клетчатка 10 из 25 г», если ИИ оценил её хотя бы у одного сегодняшнего блюда (DayReportPrompt.buildTotalsText). Без «осталось / перебор» — больше нормы клетчатки не перебор; в промпте — упоминать её, только если заметно не хватает или это хорошая новость.
* Миграция 0.0.77, changeset 80: dishes.fiber, dishes.micronutrients, user_favorite_dishes.fiber, user_favorite_dishes.micronutrients.
* Тесты: NutrientStatsCalculatorTest, DayReportPromptTest.fiberIsAddedWhenEstimated, DishTextsTest.todayDiaryShowsFiberWhenEstimated, AiDishResponseTest (Premium-схема strict, итоги на порцию), ReportServicePdfTest.nutrientsSectionShowsStatusesAndAiTip (с -Dreport.preview.dir сохраняет превью).

## 0.0.94 (16.11.2026)
[et-126] — PDF-отчёт за выбранные даты
* Зачем: отзыв — «хотела отчёт за неделю с 09 по 15, опоздала на 7 минут и вышло с 10 по 16». Недельный и месячный отчёты считаются от сегодня, выбрать дни было нельзя.
* В меню аналитики — кнопка «📅 Свой период» (перед отчётом по весу). Дальше: «Прошлая неделя · 9–15 ноября» (пн–вс), «Прошлый месяц · октябрь» и «🗓 Выбрать даты» — календарь: сначала первый день, потом последний (можно тот же — отчёт за день). До 31 дня подряд, будущие дни и дни за пределом недоступны («·»), выбранный первый день — в скобках, листание месяцев ‹ ›. Всё состояние в callbackData («📄АНАЛИТИКА CAL 202611 20261109», «… RANGE 20261109 20261115»), в базу ничего не пишется (ReportPeriodKeyboards).
* PDF за период (ReportService.buildShortPeriodPdfReportOrNull / buildLongPeriodPdfReportOrNull): до 7 дней — доступ как у недельного, длиннее — как у месячного. Данные — ReportSourceLoader.loadPeriod (тот же, что у мини-аппа): до 30 дней — раскладка недельного с блюдами по дням, от 30 — месячного с календарём. Заголовок «Отчёт за период», подпись «ОТЧЁТ ЗА 9–15 НОЯБРЯ», файл report-2026-11-09_2026-11-15.pdf. Лимит запросов к ИИ — как у остальных отчётов.
* Старая кнопка нажата позже (период уже в будущем по поясу, длиннее 31 дня) — «Этот период уже не подходит…» с кнопкой «Свой период».
* ИИ в PDF получает настоящее число дней отчёта (было kind.getDays() — 7 или 30).
* Тесты: ReportPeriodKeyboardsTest, ReportServicePdfTest.periodReportCoversChosenDays.

## 0.0.93 (16.11.2026)
[et-125] — Реферальная ссылка для «Поделиться» в мини-аппе
* GET /calorie/referral/link (ReferralController) → { url }: https://t.me/<бот>?start=ref<appUserId> — та же ссылка, что у кнопки «🚀 Переслать другу» в боте (InviteLinks.getReferralUrl, запись в utm_links создаётся при первом запросе). Мини-апп (zef-fe et-16) кладёт её в сообщение, которое открывает выбор чата Telegram, — пришедший по ней засчитывается приглашением.
* Тест: ReferralControllerTest.

## 0.0.92 (16.11.2026)
[et-124] — Лендинг на телефоне: карточки не вылезают за край, в демо понятно, куда нажать
* Зачем: на мобиле карточки калькулятора вылезали за правый край, у страницы была горизонтальная прокрутка; пользователь написал, что в демо непонятно, что нужно сделать — подсказка «выбери слева 👈» на телефоне указывала мимо, блоки там идут столбцом.
* Калькулятор и демо (calorielanding.html): колонкам сетки `.calc` и `.demo` — `min-width: 0`, слайдеры и кнопки больше не раздвигают карточки шире экрана (было 368px при экране 360–375).
* Таблица тарифов до 560px — без `min-width: 520px` и прокрутки внутри карточки: отступы ячеек меньше, значения по центру.
* Демо: подсказка зависит от ширины — «…слева 👈» на ПК, «…выше 👆» на телефоне (landing.demo.waiting-hint, новый waiting-hint-mobile); в пустой карточке кнопка «Показать на примере» (landing.demo.try-example) — выбирает первое блюдо. Блюда выглядят как кнопки (рамка, тень), первое мягко пульсирует, пока ничего не выбрано. Карточки блюд одной высоты (grid-auto-rows: 1fr) — раньше ряд с названием в две строки был выше остальных. Карточка результата справа забирает остаток высоты колонки (.result flex: 1), правая часть вровень с левой, содержимое по центру. Обработчик кнопок карточки блюда пропускает кнопки без data-a — раньше клик по новой кнопке ронял его.
* Дневник демо-дня считает от нормы из калькулятора, а не от постоянных 1900 ккал: ползунки и переключатели калькулятора пересчитывают норму в заголовке, «Осталось / Перебор» и кольцо (setDemoTarget из recalc, renderDay). При загрузке — норма для значений калькулятора по умолчанию. Демо стоит выше калькулятора, поэтому после первого касания калькулятора заголовок становится «Твой дневник · норма N ккал» (landing.js.day-title / day-title-yours), а цифра нормы коротко подсвечивается при каждом изменении.
* Чат Telegram на лендинге — клавиатура под карточкой как в боте с et-105 (DishKeyboards.buildPortionKeyboard): «−10% · 138 г · +10%», «➖ · 1 порция · ➕» (при одной порции на месте «➖» — «·»), «🗑 Удалить» (красная) и «⭐ В избранное». Было старое: «Вес порции:» / «Порций:» подписями, «Сохранить блюдо» и «Удалить из дневника» отдельными рядами. «В избранное» меняется на «✅ В избранном», «Удалить» — на «НЕ УЧИТЫВАЕТСЯ» и через пару секунд возвращает клавиатуру. Число порций склоняется (landing.js.tg-portions-*, Intl.PluralRules). Процент блюда в строке прогресса — жирный, как в карточке бота.

## 0.0.91 (12.11.2026)
[et-123] — Новичок: язык без вопроса, приветствие двумя сообщениями, живой пример записи, напоминания точнее
* Зачем: первые дни Telegram Ads (10–12.11) — из 8 новичков блюдо записал один. Двое ушли на вопросе о языке, четверо выбрали язык, прочитали «запиши первое блюдо», получили напоминание и не написали боту ни слова — ошибок ИИ не было, люди просто не пробовали. Теперь первый шаг можно сделать одним нажатием и увидеть, что получится.
* Приветствие (StartUpdateHandler.sendWelcome) — два сообщения: первое с нижней клавиатурой меню — что умеет бот (start.welcome), пробный период, бонус партнёра, условия; второе, последним, — призыв записать первое блюдо (start.first-dish-call) с кнопками «👀 Посмотреть пример» и «📋 Что ещё умею». Нижнюю клавиатуру нельзя повесить на сообщение с кнопками под текстом, поэтому так. С лендинга с калькулятором предложение сохранить профиль — между ними, призыв остаётся внизу. Строка «Все возможности бота — /help» (start.help-hint) убрана: её заменила кнопка.
* «👀 Посмотреть пример» (SampleDishCalorieUpdateHandler, Command.CALORIE_SAMPLE_DISH «/sampledish») — живая карточка «Овсянка с бананом и кофе» в том же виде, что настоящая (DishTexts.buildSampleCardText): шкала за день по условной норме 2000 ккал (до блюда «съедены» завтрак и перекус — 760 ккал), те же кнопки (DishKeyboards.buildPortionKeyboard с PortionCallbacks — раскладка общая с настоящей карточкой). Кнопки работают на самом примере: ±10% и ➖➕ пересчитывают карточку на месте (вес порции и число порций — в callbackData «/sampledish <вес> <порций> <действие>», КБЖУ — от исходной порции), «Удалить» и «В избранное» — всплывающей подсказкой, что они делают в настоящей записи. Следом — «понажимай кнопки… шкала по условной норме», без профиля — «Заполни профиль — посчитаю твою норму…» с кнопкой «Заполнить профиль», и «теперь твоя очередь» (start.sample.*). ИИ не вызывается, в базу ничего не пишется, лимиты не тратятся. Первое нажатие — в user_settings.first_dish_sample_at (UserSettingsRepository.claimFirstDishSample).
* Подсказки на кнопках: CalorieTelegramBot.answerCallbackQuery(query, text). На нажатия «/sampledish» бот больше не отвечает сразу пустым ответом (isAnsweredByHandler) — отвечает обработчик, с подсказкой или без.
* Язык из Telegram без вопроса (StartUpdateHandler.handle): если language_code Telegram — один из наших языков (ru, en, en-GB…), он сохраняется сразу и приходит приветствие на нём, со строкой «🌐 Язык: Русский — сменить: /lang» (start.language-auto). Вопрос о языке — только для остальных языков (es, uk, kk…), как раньше с отложенным /start. Повторный /start с уже выбранным языком — без этой строки.
* «📋 Что ещё умею» — /intro новым сообщением (callback «/intro new», IntroCalorieUpdateHandler.NEW_MESSAGE_DATA), призыв записать блюдо остаётся на месте.
* Напоминания новичку (FirstDishNudgeSchedulerProcessor): кто ещё не смотрел пример — под напоминанием кнопка «Посмотреть пример». Второе — не раньше чем через 16 часов после прихода (было 22): пришедший после ~14:00 ждал его до послезавтра, теперь — до ~20:00 получает завтра в обед. Кто так и не выбрал язык — вместо напоминания на русском снова вопрос о языке (StartUpdateHandler.sendLanguageQuestion), ответ продолжает отложенный /start.
* Миграция 0.0.76, changeset 79: user_settings.first_dish_sample_at.
* Тесты: SampleDishCalorieUpdateHandlerTest (карточка со шкалой, пересчёт по кнопкам, подсказки, пределы, профиль), StartUpdateHandlerTest (два сообщения, кнопки), FirstDishNudgeSchedulerProcessorTest (кнопка, вопрос о языке, вечерний приход).

## 0.0.90 (10.11.2026)
[et-122] — Отложенное приветствие /start — в базе, а не в памяти
* Зачем: пока новичок выбирает язык, приветствие лежало в памяти (StartUpdateHandler.pendingStarts). Деплой между /start и выбором языка терял строки пробного периода и бонуса партнёра, а данные калькулятора с лендинга — совсем: профиль не предлагался. Повторный /start до выбора языка затирал отложенное пустым — то же самое без всякого деплоя.
* Отложенное — в user_settings.pending_start_* (калькулятор строкой Calculator.encode, дни пробного периода и бонуса). Пишется через UserSettingsService.savePendingStart: пустые значения не затирают уже отложенное, поэтому повторный /start ничего не теряет. После выбора языка continueStart забирает его (takePendingStart — прочитать и очистить).
* Дни пробного периода считаются сразу в /start (раньше — из подписки при показе приветствия).
* Миграция 0.0.75, changeset 78: user_settings.pending_start_calculator, pending_start_trial_days, pending_start_bonus_days.

## 0.0.89 (09.11.2026)
[et-121] — Сообщения о подписке: понятный статус, цены на кнопках, предупреждение до конца Premium
* Зачем: сообщения о подписке выглядели как служебная выгрузка («Подписка / 📌 Статус / ⏳ Период» с часами и минутами, «Успешная оплата!», «Обратитесь к администратору!»), цен на кнопках не было, а о конце Premium человек узнавал, только когда он уже закончился. Теперь бот говорит, что у человека сейчас, сколько стоит продолжить и как получить Premium бесплатно.
* Статус человеческим языком (SubscriptionTexts, переписан): «💎 Сейчас у тебя Premium до 13 ноября · ещё 7 дней» или «🆓 бесплатный план». Подписки идут цепочкой (пробный → бонусы → купленные), Premium — до конца последней. Несколько подписок — ниже «Из чего сложился срок: • Пробный период — 3 дня…». Даты — без часов, в часовом поясе пользователя, другой год — с годом. Тексты premium.status.*, premium.left.*.
* Тарифы (PaymentPlanListCalorieUpdateHandler): в подписи к картинке — статус и коротко, что даёт Premium (payment.plans.caption), вместо длинного сравнения со слоганами; подпись уходит с HTML-разметкой (TelegramBot.sendHtmlPhotoMessage — sendPhotoMessage шлёт подпись простым текстом, теги приходили как есть). Кнопки тарифов — со сроком, ценой и выгодой к самому короткому: «1 месяц — 299 ⭐», «3 месяца — 699 ⭐ · выгода 22%» (PremiumOfferButtons, цена и выгода — CalorieLandingService.formatPrice / savingPercent, как на лендинге). Новая кнопка «🎁 Бесплатно — позвать друга» (экран приглашений). Кнопки «Статус подписки» больше нет — статус в подписи; старые кнопки и показ после оплаты (SubscriptionStatusCalorieUpdateHandler) — тот же статус с кнопкой «💎 Premium — от 299 ⭐».
* Предупреждение до конца Premium (PremiumEndingSchedulerProcessor, раз в полчаса): «⏳ Premium закончится 10 ноября в 09:00 … продли или получи бесплатно за друга (+N дней)», кнопки «💎 Продлить — от 299 ⭐» и «🎁 Бесплатно — позвать друга». Когда до конца не больше 30 часов, только днём (10–21 по времени пользователя), не заблокировавшим бота. Про один конец — один раз; продлил и снова подходит к концу — предупредим снова. Кандидаты — UserSettingsRepository.findPremiumEndingUserIds, отметка — claimPremiumEndingNotice.
* «Premium закончился» (payment.premium-expired): одно сообщение вместо двух (общее «Срок действия подписки истек!» калорийный бот больше не шлёт, CalorieTelegramBot.sendSubExpiredMessage), с кнопками «Premium — от …» и «Бесплатно — позвать друга». Закончилась одна подписка, а следующая уже на очереди (пробный → бонус) — молчим: раньше приходило «закончился» и тут же «началась».
* «Подписка началась»: «💎 Началась подписка «Premium Месяц» — Premium до 13 февраля» (SubscriptionTexts.buildStartedText). Оплата — «🎉 Оплата прошла — спасибо…», ошибки оплаты — с «напиши в /paysupport — разберёмся».
* Лимиты (FeatureLimitNotifier): кнопки «💎 Premium — от …» и «🎁 Бесплатно — позвать друга», текст на «ты».
* Раздел «Premium» в /intro: статус сверху, ниже — что даёт Premium по сравнению с бесплатным планом (payment.plans без слоганов).
* Миграция 0.0.74, changeset 77: user_settings.premium_ending_notified_end_at — про какой конец Premium уже предупредили.
* Удалены тексты subscription.none / title / entry / unknown-plan / no-period и payment.button.status.
* Тесты: SubscriptionTextsTest, PremiumOfferButtonsTest, PremiumEndingSchedulerProcessorTest, PaymentPlanListCalorieUpdateHandlerTest.

## 0.0.88 (06.11.2026)
[et-120] — Новичок до первого блюда: короткий старт, напоминания, /intro
* Зачем: старт-флоу переработан целиком. Большинство новичков знакомились с ботом и уходили, так и не записав ни одного приёма пищи: за 07.10–06.11 язык выбрали 8 из 8 новых, первое блюдо записали только 2. Знакомство было слишком длинным — семь сообщений до первого действия, и главный призыв «просто сфоткай еду» терялся среди условий, подписки и рекламы канала. А тем, кто так и не начал, бот больше не напоминал о себе: напоминание о еде считается от последнего блюда, которого у новичка нет. Теперь путь до первой записи — одно сообщение, а всё остальное знакомство приходит тогда, когда человек уже почувствовал пользу.
* Напоминания новичку без блюд (FirstDishNudgeSchedulerProcessor, раз в 20 мин): первое — через 3 часа после прихода, второе — на следующий день в обед (12–15 по времени пользователя). Не больше двух, не ночью (23–9), только пришедшим за последние 3 дня, только с включёнными напоминаниями и не заблокировавшим бота; первое блюдо их останавливает. Пропустил первое (пришёл поздно, ночь, наступил следующий день) — сразу второе. Тексты reminder.first-dish.first / second: фото, текст или голос.
* Короткий /start (StartUpdateHandler.sendWelcome): после выбора языка — одно сообщение с клавиатурой меню (вместо «Клавиатура обновлена», длинного приветствия с «Далее» / «Закрыть» и карточки пробной подписки): как записать первое блюдо — фото, текст, голос (start.welcome), строка пробного периода (start.welcome.trial, дни — из подписки), бонус партнёра, подсказка «Все возможности бота — /help» (start.help-hint), условия (start.legal). С лендинга с калькулятором — по-прежнему предложение сохранить профиль.
* После первого блюда (FirstDishFollowUpSender, слушатель DishAddedEvent после коммита, @Async, отправка через 3 с — после карточки блюда): что дают приглашения (InvitePromptSender.sendStartFlowInvite, один раз), затем «Первое блюдо в дневнике», канал (start.channel) и, если профиль не заполнен, «Заполнить профиль» с кнопкой. Один раз за всё время.
* /intro (IntroCalorieUpdateHandler, Command.CALORIE_INTRO) — знакомство одним сообщением-меню вместо пачки сообщений: разделы открываются на его месте (callback «/intro <раздел>»), «← К разделам» возвращает меню. Разделы: как записывать еду (фото, текст, голос, правка карточки, избранное) с кнопкой «Сегодня»; профиль и цель — в меню с ⚠️, если не заполнен, кнопка «Заполнить профиль» или «Профиль»; напоминания и итоги дня с кнопкой «Настройки»; аналитика; Premium — что входит (payment.plans) и статус подписки, кнопка «Подписка»; награды за друзей (InvitePromptSender.buildInviteRewardsText) с кнопками «переслать» / «подробнее»; канал с кнопкой-ссылкой; «📖 Инструкция» — miniApp. Тексты intro.*; старые start.flow.intro и start.flow.fill-profile удалены. В меню «/» и в /help — третьим, после /help (command.intro); в /help — кнопка «👋 Знакомство с ботом», открывает меню на месте сообщения. «Далее» под старыми приветствиями (StartFlowCalorieUpdateHandler) присылает это меню.
* Миграция 0.0.73, changeset 76: user_settings.first_dish_nudge_count (сколько напоминаний ушло) и first_dish_follow_up_at (когда ушли сообщения после первого блюда; у тех, кто уже записывал еду, проставлено при миграции). Пишутся только запросами UserSettingsRepository.claimFirstDishNudge / claimFirstDishFollowUp, проверка и отметка — одним UPDATE. Выборка новичков — findFirstDishNudgeCandidates.
* Из StartUpdateHandler убраны неиспользуемые зависимости и закомментированный запрос профиля; канал вынесен из start.welcome в start.channel.
* Тесты: FirstDishNudgeSchedulerProcessorTest, FirstDishFollowUpSenderTest, IntroCalorieUpdateHandlerTest; CalorieBotCommandsPublisherTest — /intro в списке команд.

## 0.0.87 (06.11.2026)
[et-119] — Команда /help
* /help (HelpCalorieUpdateHandler): как записывать еду (фото, текст, голос), список команд и кнопка «📖 Инструкция в miniApp». Список команд — тот же, что в меню «/» (CalorieBotCommandsPublisher.PUBLIC_COMMANDS) с описаниями command.*: новая публичная команда попадает в /help сама. Тексты — help.text в bot_ru/en. Раньше /help уходил в распознавание еды.
* /help — в списке команд «/» вторым, после /menu (command.help).
* В знакомстве после /start (start.flow.intro) — строка про /help.

## 0.0.86 (05.11.2026)
[et-118] — Один адрес у лендинга: zefir.fit
* zefir.fit/calorie и zefir.fit/calorie/ → 301 на zefir.fit/ (DomainUrlFilter), ?lang= и ?utm= сохраняются. Лендинг живёт в корне (WebController пересылает "/" на /calorie), прямой /calorie был дублем адреса. Остальные страницы (/calorie/privacy, /calorie/terms) не трогаем.
* Старая ссылка kuklin.dev/calorie ведёт сразу в корень zefir.fit, без второго редиректа.
* В лендинге `<link rel="canonical">` — https://zefir.fit/?lang=<язык>: адреса с ?utm= поисковики считают той же страницей.
* FAQ (zefir.fit/calorie/instruction) снова показывает скриншоты: DomainUrlFilter пускает на zefir.fit /images/caloriescreens/**. С переезда страницы на zefir.fit (et-87) картинки отдавали 404. Остальной /images/** на zefir.fit по-прежнему закрыт.

## 0.0.85 (05.11.2026)
[et-116] — Распознавание еды: новые промпты и ответ по JSON-схеме
* Фото, текст и голос: ИИ отвечает по JSON-схеме (Structured Outputs, strict) — AiDishResponse.RESPONSE_FORMAT, корень {"dishes": [...]}. Формат гарантирует OpenAI: из промптов убраны требования «только JSON», NOT NULL, а из DishService — снятие ```json-обёртки. Категория — enum, вместо null — UNKNOWN. userId и isDish у ИИ больше не спрашиваем.
* Порядок полей: estimation (ход оценки веса: эталоны, объём, плотность) → weightGrams, portions → пищевая ценность. Раньше промпт просил вывести обоснование и одновременно запрещал любой текст кроме JSON — рассуждение пропадало.
* Пищевая ценность приходит на 100 г, итог на порцию считает AiDishResponse.AiDish.toDishDto по весу: калории всегда сходятся с весом.
* Инструкции — отдельным developer-сообщением (OpenAiProviderProcessor.fetchStructuredResponse), подпись, описание и язык пользователя — в user-сообщении (PHOTO_USER_MESSAGE, TEXT_USER_MESSAGE). Инструкции без подстановок, поэтому OpenAI кэширует их; подпись пользователя не смешивается с правилами. В метрики пишется только сообщение пользователя.
* Текстовый промпт: стандартные порции, если вес не указан; бытовые меры (ложка, стакан, штуки) в граммы; крупы и макароны — в готовом виде, если не сказано «сухой». Убрано противоречие «вес — null, если не указан» против «NOT NULL, ≥ 1».
* Фото-промпт: одинаковые штуки — один элемент с portions; убраны LaTeX и сбитая нумерация.
* Фото-промпт: видимый способ приготовления или соус (жареное, в кляре, под майонезом) — в названии и в пищевой ценности на 100 г («Курица жареная»), масло отдельно не добавляется — табличные значения готового блюда его уже включают, иначе двойной учёт. Соус в отдельной посуде — отдельное блюдо (SAUCE_DIP).

## 0.0.84 (02.11.2026)
[et-114] — Учёт ИИ-вызовов переехал в aiconversation
* Только перенос классов, логика и таблицы не менялись.
* aiconversation/usage — сущности MetricsAiLog, MetricsAiInteractionRecord, их репозитории, MetricsAiLogService, MetricsAiInteractionRecordService, модель AiUsageByUser (были в bots/metrics). aiconversation больше не зависит от бота метрик; bots/metrics (отчёты, AiQuotaAlertService) читает учёт из aiconversation.
* AiMessageType — отдельный enum в aiconversation/models/enums (был вложенным в MetricsAiInteractionRecord).
* README.md: почему Command остаётся общим на все боты.

[et-114] — Общая модель ошибок: common/auth больше не зависит от калорийного бота
* API не менялся: errorCode, тексты и HTTP-статусы прежние.
* common/web/error — ErrorCode (интерфейс кода ошибки: name, HTTP-статус, ключ текста), ErrorResponseException, ErrorResponse, ErrorParams (были в caloriebot/web/error), ErrorTextResolver (текст ошибки для API), CommonErrorStatus (USER_NOT_FOUND, REQUEST_TOO_LARGE).
* common/auth/AuthErrorStatus — EMAIL_ALREADY_BUSY, SITE_ACCESS_DENIED, AUTH_RATE_LIMIT, EMAIL_AUTH_DISABLED (были в калорийном ErrorStatus). Калорийный ErrorStatus реализует ErrorCode, в нём остались только ошибки бота.
* ErrorResponseException.getErrorStatus() → getErrorCode(); CalorieTexts.errorForApi → getApiMessage (реализует ErrorTextResolver). Тексты всех кодов по-прежнему в i18n/calorie/errors_*; TextBundlesConsistencyTest проверяет и CommonErrorStatus, AuthErrorStatus.
* Фильтры: DomainUrlFilter и RequestSizeLimitFilter → common/web/security, TelegramAuthFilter → common/auth/security. Лимит тела запроса — security.request-max-size (было calorie.ai-input.request-max-size), текст 413 — через ErrorTextResolver.
* TelegramAuthService остался в калорийном боте (подпись проверяется его токенами) и реализует common/auth/security/TelegramAuthVerifier — через него с ним работают AuthService и TelegramAuthFilter.

## 0.0.83 (02.11.2026)
[et-113] — Пакеты: этап 1, common
* Только перенос классов, логика не менялась (кроме TelegramService).
* common/telegram — ядро Telegram для всех ботов: TelegramBot, TelegramBotClient, TelegramFacade, UpdateHandler, TelegramBotRegistry (был в common/components), BotIdentifier, Command, TelegramBotFile. Подпакеты: keyboard (TelegramKeyboard, ButtonStyle, StyledInlineKeyboardButton), payment (RefundedPayment, RefundedPaymentCapture, CreateInvoiceLinkWithTelegramSubscription), config (TelegramBotConfiguration, TelegramBotsStarter, EnabledBots, BotUpdateExecutorConfig — были в common/configurations). Было: common/library/tgmodels и tgutils.
* common/scheduler — BotScheduler, BotSchedulerAspect, ScheduleProcessor (были в common/configurations и common/library).
* common/util — FilesUtils, ThreadUtil.
* aiconversation/models — TranscriptionResponse и ByteArrayMultipartFile (были в common/library/models). Старый неиспользуемый aiconversation/models/TranscriptionResponse (без usage) удалён — его заменил актуальный из common.
* TelegramService.convertVoiceToTextOrNull: бот для учёта расшифровки в метриках — из переданного telegramBot.getBotIdentifier(), а не CalorieTelegramBot.BOT_IDENTIFIER. common больше не импортирует калорийного бота отсюда; результат тот же — вызывает только калорийный бот.
* Тесты переехали вслед за классами (common/telegram, keyboard, config, scheduler). RefundedPaymentCaptureTest — в common/telegram: проверяет и TelegramBot.isPaymentUpdate (protected).
* Этап 2, калорийный бот — общие части (только перенос):
  * bot — CalorieTelegramBot, TelegramCalorieBotFacade, CalorieMenuButtons, CalorieBotCommandsPublisher, KeyboardCalorieUpdateHandler, CalorieBotUpdateHandler, MenuCalorieUpdateHandler, CalorieCloseButtonCallbackUpdateHandler, AdminMessageSenderUpdateHandler (были в telegram и telegram/handlers/common).
  * i18n — AbstractBotTexts (был в texts).
  * web — GlobalExceptionHandler, TelegramWebAppController, CalorieTelegramUsersController, CalorieSiteLinks, OpenApiConfig; web/security — DomainUrlFilter, RequestSizeLimitFilter, TelegramAuthFilter, TelegramAuthService; web/error — ErrorStatus, ErrorResponse, ErrorResponseException, ErrorParams (были в models/exceptions).
  * access — FeatureAccessAspect, @RequiresFeature, CalorieAccessService, PlanFeatureService, UserFeatureUsageService, AiRateLimiter, AiRateLimitProperties, MissingFeatureException, сущности PlanFeature, UserFeatureUsage, CalorieAiRequest и их репозитории; access/model — AccessResult, BotFeature, EmptyResultCharge, FeatureLimitDto, FeatureLimitPeriod, QuotaCharge (были в models/feature); access/telegram — FeatureLimitNotifier.
  * scheduler — CalorieSchedulerService, DailySummarySchedulerProcessor, MealReminderSchedulerProcessor (были в components/services/scheduler).
  * NoHardcodedTextsTest: проверяет и bot, access/telegram — туда переехал код, который пишет пользователю.
* Этап 3, калорийный бот — фичи (только перенос). В каждой: сущности, репозитории, сервисы, контроллер, DTO в корне фичи; обработчики Telegram и сборка их текстов — в подпакете telegram.
  * bot — + TelegramCaloriesBotKeyComponents (был в configurations).
  * dish — Dish, DishChoiceChatModel, DishService, DishChoiceChatModelService, DishController, DishLimitsProperties, репозитории; dish/dto — FoodImage/FoodText/FoodVoice/ManualDish Request, DishDto; dish/ai — AiInputValidator, AiInputLimitsProperties, DishCalorieBotPrompts; dish/telegram — обработчики блюд и порций, DishKeyboards, DishTexts.
  * favorite — UserFavoriteDish, сервис, контроллер, репозиторий, DTO; favorite/telegram — обработчики избранного.
  * profile — UserNutritionProfile и история (UserNutritionProfileEntry), сервисы, ProfileController, репозитории, DTO; profile/exception — ошибки профиля и валидации; profile/telegram — диалог, калькулятор, NutritionProfileTexts; profile/telegram/editbuttons (+ enumfield, numericfield — без промежуточного impl).
  * water, weight — сущность, сервис, контроллер, репозиторий, DTO; telegram — обработчик и WaterTexts / WeightTexts.
  * NoHardcodedTextsTest проверяет пакет bot, texts и любой пакет telegram (dish/telegram, profile/telegram…) — новые фичи попадают в проверку сами.
* Этап 4, калорийный бот — остальные фичи (только перенос). Старых пакетов components, models, entities, telegram, texts, utils, configurations больше нет.
  * report — ReportService, ReportSourceLoader, CalorieAiInsightService, AnalyticsService (шкалы «Сегодня»), UiAnalyticsService (дашборд), StreakService, DayCardService, ReportController, StreakController, CalorieAiInsight(+Refresh) и репозитории, AiInsightType, ReportStatsCalculator, DailySummarySchedulerProcessor; report/dto — модели отчёта и дашборда; report/ai — промпты (Report*Prompts, DayReportPrompt, GoalPromptRules) и ответы ИИ (InsightPayloadRecord, ReportAiPayloadRecord, ReportAiResponse); report/pdf — HtmlPdfRenderer, ReportHtml, ReportCharts, ReportPalette, PdfTexts; report/telegram — «Сегодня», неделя, аналитика, карточка дня, WeekTexts. Отдельного пакета analytics нет — оба сервиса аналитики про отчёты.
  * subscription — CaloriePaymentService, CaloriePaymentController; subscription/dto — PaymentPlanDto, SubscriptionStatusDto, PaymentResponse, PricingPlanDto; subscription/telegram — тарифы, статус подписки, PlanTexts, SubscriptionTexts, PaymentModuleTexts.
  * referral — UtmService, UtmReportService, ReferralRewardService, UtmController, UtmLink/UtmClick/UtmAttribution и репозитории; referral/telegram — InviteLinks, InvitePromptSender, ReferralRewardNotifier, /utm, /utmstats.
  * settings — UserSettings, сервис, контроллер, репозиторий, DTO, MealReminderSchedulerProcessor; settings/telegram — ⚙ Настройки, часовой пояс, напоминания, язык (CalorieLanguageSwitcher, /lang), SettingsTexts.
  * onboarding — CalculatorStartParam; onboarding/telegram — /start, знакомство, выбор языка при старте, FAQ, /privacy, /terms.
  * landing — CalorieLandingService, LandingTexts.
  * support — + SupportProperties, SupportTicket, SupportMessage и репозитории; support/telegram — /support и приём сообщений в заявку.
  * dish — + DishAddedEvent; web — + TelegramUserDto.
  * scheduler — остался только CalorieSchedulerService со всеми @Scheduled; процессоры — в своих фичах (report, settings).
  * Импорты со звёздочкой на исчезнувшие пакеты (entities.*, models.report.*) заменены явными.
  * NoHardcodedTextsTest: вместо пакета texts проверяет классы *Texts в любом пакете (PdfTexts, LandingTexts).
* common/auth не трогали: вход и SecurityConfig общие для всего приложения (правила для /nicotine, hh, календаря). Его зависимость от ошибок калорийного бота (ErrorResponseException, ErrorStatus) и фильтров — отдельная задача.

## 0.0.82 (02.11.2026)
[et-112] — Заявки в поддержку через бота
* /support: выбор темы — 💳 Оплата и возврат, 🐞 Ошибка в боте, ❓ Вопрос, 💡 Предложение, ✉️ Другое — и описание одним сообщением (текст или фото с подписью; голосовые и файлы не принимаем). /paysupport — сразу тема «Оплата». Ответ: «✅ Заявка №N принята — ответ придёт сюда, в этот чат» (срок ответа не обещаем). Под выбором темы — «✍️ Дописать в заявку №N» для открытых заявок (до 3).
* Описание ждём calorie.support.input-timeout (30 мин) после кнопки темы; команда или кнопка меню ожидание сбрасывают — сообщение снова еда (SupportInputUpdateHandler, его спрашивает TelegramCalorieBotFacade до выбора обработчика).
* Группа поддержки — форум (calorie.support.chat-id, CALORIE_SUPPORT_CHAT_ID): заявка — своя тема «#N 💳 Имя @username». Первое сообщение темы — карточка (SupportTicketCardBuilder). Сверху то, что читаем: тема и номер; имя, @username и флаг языка; тариф и сколько дней осталось («💎 Premium Месяц — ещё 12 дн. (до 14.11.26)» или «Без подписки»); последние 3 платежа одной строкой («299 ⭐ 01.11.26 ✓ · 150 ⭐ 03.10.26 ↩ возврат»); вызовы ИИ за сутки и сбои; прошлые заявки (до 5: ✅/⏳, оценка, номер со ссылкой на тему, дата, начало первого сообщения). Внизу свёрнутая цитата (blockquote expandable) с тем, что копируем: tg id и appUserId, charge id платежей, готовая команда «/refund &lt;charge_id&gt;» для последнего оплаченного в звёздах. Дальше — копии сообщений пользователя.
* Ответ в теме бот пересылает пользователю (SupportGroupService): текст — с заголовком «💬 Поддержка · заявка №N», фото/файл/стикер — копией, с кнопкой «✍️ Ответить». Ответить можно и через reply на сообщение поддержки. Сообщение с «!» в начале — заметка, пользователю не уходит. Не доставлено (бот заблокирован) — предупреждение в теме.
* Закрыть — кнопка «✅ Закрыть заявку» в карточке или /close в теме: тема закрывается с ✅ в названии, пользователю — «Заявка №N закрыта. Мы помогли?» 👍/👎, оценка приходит в тему. Сообщение поддержки в закрытую тему открывает заявку снова.
* Без ответа дольше calorie.support.remind-after (12 ч) — напоминание в теме, одно на каждое новое сообщение пользователя (CalorieSchedulerService.supportReminderScheduler, раз в 30 мин).
* Апдейты из группы CalorieTelegramBot обрабатывает сразу и по порядку, мимо фасада и замка «предыдущее сообщение обрабатывается».
* Бот отвечает только в личке: сообщения и кнопки из любых других групп (и из группы поддержки при неверном chat-id) CalorieTelegramBot пропускает с log.warn — раньше они распознавались бы как еда, с ответом в группу и клавиатурой меню.
* Группа не настроена — /support, как раньше, ссылка на аккаунт поддержки.
* Про поддержку пишем только там, где она к месту: знакомство после /start, меню команд, «оплата получена, но не активировалась» (error.PAYMENT_NOT_ACTIVATED). Из общего ответа на ошибку (error.UNEXPECTED_ERROR) «Если повторяется — напишите в /support» убрано: «⚠️ Что-то пошло не так, попробуйте позже».
* Таблицы support_ticket и support_message — миграция 0.0.72, changeset 75.
* Тесты: SupportInputUpdateHandlerTest — когда сообщение уходит в заявку, а когда остаётся едой; голосовое; reply в закрытую заявку. SupportGroupServiceTest — первая заявка создаёт тему с карточкой, ответ поддержки с заголовком, заметка, /close с оценкой, напоминание. SupportTicketCardBuilderTest — первое обращение, прошлые заявки, платёж в звёздах. TextBundlesConsistencyTest — тексты тем заявки. CalorieTelegramBotGroupTest — апдейт из группы не уходит в фасад.

## 0.0.81 (02.11.2026)
[et-111] — Ответ пользователю при любой ошибке бота
* Fix: исключение из обработчика, кроме AiUnavailableException, уходило в пул обработки апдейтов и только логировалось — пользователь ждал впустую. Теперь TelegramCalorieBotFacade.handleOrNotifyError ловит любое RuntimeException:
  * AiUnavailableException — как раньше, error.AI_UNAVAILABLE;
  * ErrorResponseException из сервиса — его текст из errors_* (log.warn, без алерта);
  * всё прочее (БД, баг) — новый error.UNEXPECTED_ERROR «⚠️ Что-то пошло не так, попробуйте позже. Если повторяется — напишите в /support» с клавиатурой; log.error — алерт в метрикс-бот как раньше.
* Оплата — свои ответы: упал pre-checkout — сразу AnswerPreCheckoutQuery ok=false, а не ожидание до таймаута; упала обработка успешной оплаты — error.PAYMENT_NOT_ACTIVATED «Оплата получена, но при активации что-то пошло не так. Напишите в /support»; возврат — только алерт.
* Fix: отчёт за день при сбое ИИ отвечал «Ошибка данных!» — общий catch в CalorieReportUpdateHandler перехватывал AiUnavailableException. Теперь её и ErrorResponseException отправляет фасад.
* DishUpdateHandler: свой перехват DISH_SAVE_FAILED убран — тот же текст отправляет фасад.
* Экран «Сегодня», ошибка карточки блюда: голое «ОШИБКА» (common.error, ключ удалён) → error.UNEXPECTED_ERROR.
* Тесты: TelegramCalorieBotFacadeErrorsTest — общий ответ, текст ErrorResponseException, ИИ не отвечает, упавшая успешная оплата, отказ на pre-checkout.

[et-111] — Упавшие вызовы ИИ в метриках
* metrics_ai_interaction_record: колонки error_code (HTTP-код провайдера, 0 — ответа не было: таймаут, сеть, пустой ответ) и error (ответ провайдера об ошибке, до 1000 символов). Миграция 0.0.71, changeset 74. У успешных вызовов — null.
* OpenAiProviderProcessor: упавший чат (текст, фото) и расшифровка голоса пишутся через MetricsAiInteractionRecordService.saveFailedInteractionRecord — без токенов и стоимости, с пользователем и операцией из AiUsageContext. Сбой записи метрики только логируется и исходную ошибку не подменяет.
* Статистика метрикс-бота (buildStatistics): COUNT — только успешные, новая колонка ERR — упавшие.
* AiQuotaAlertService (findUsageByUserSince): по-прежнему только успешные вызовы — иначе при пустом счёте подозрительными выглядели бы все, кто повторял попытки.
* Не покрыто: Claude / DeepSeek / Gemini и генерация картинок OpenAI (канал) — ошибки там не превращаются в AiUnavailableException и в метрики не пишутся.
* Тесты: OpenAiProviderProcessorErrorsTest — упавший чат пишется с кодом 500 и текстом ошибки, пустая расшифровка — с кодом 0.

## 0.0.80 (26.10.2026)
[et-110] — «Поделиться днём» за прошлые дни
* Fix: кнопка «📸 Поделиться днём» в старом сообщении «Сегодня» (или в предложении после вечернего отчёта) делилась днём, когда её нажали, а не днём сообщения. Теперь день — в callback_data: «daycard 2026-10-21» (DayCardCalorieUpdateHandler.buildCallbackData). Старые кнопки без даты, испорченная дата или дата из будущего — сегодня.
* Листание по дням в «Сегодня»: на прошлом дне — кнопка «📸 Поделиться днём» этим днём, над «← Меню».
* DayCardService.buildCard — за указанный день (DishService.getDishesForDate); серия на карточке — на конец этого дня (StreakService.getStreakEndingAt), а не текущая.
* Пустой день (card.empty): «Сегодня ещё нет блюд…» → «За этот день нет блюд — пока нечем поделиться 📸» — подходит и для прошлых дней.
* Fix: кнопка «Поделиться днём» молча игнорировала нажатия 15 секунд после любого предыдущего — даже после «нет блюд». Теперь (DayCardCalorieUpdateHandler): пока карточка рисуется — статус «отправляет фото…» (TelegramBot.sendChatAction), повторное нажатие его продлевает и второй рендер не запускает. Кулдаун 15 секунд — только на ту же карточку того же дня, и на нажатие отвечаем «Карточка этого дня уже выше 👆» (card.already-sent). Пустой день и ошибка рендера кулдаун не включают.
* Тесты: TodayUpdateHandlerDaysTest — дата в кнопке сегодня и прошлого дня, разбор даты из callback; InvitePromptSenderTest — дата в кнопке карточки; DayCardServiceTest — карточка за день.

## 0.0.79 (23.10.2026)
[et-107] — Алерт админам: кончились кредиты ИИ
* OpenAiProviderProcessor: 429 с кодом insufficient_quota или billing_hard_limit_reached — событие AiQuotaExhaustedEvent. Обычный 429 (частота запросов) — как раньше. Для исчерпанной квоты log.warn вместо log.error: общий алерт об ошибке заменяет отдельный.
* AiQuotaAlertService (metrics): админам метрикс-бота (METRICS_ADMIN_IDS) — «💸 OPENAI: кончились кредиты», ответ провайдера и статистика по metrics_ai_interaction_record. За час — вызовы, токены, $, число пользователей и топ-5 по вызовам. За 24 часа — то же и топ-5 по расходам. Пользователь — #appUserId и @username (или tg id) из калорийного бота.
* Подозрительно: больше 30 вызовов за час от одного пользователя или больше 50% всех вызовов за час (если их набралось от 20). Иначе — «✅ Подозрительных расходов не видно».
* Пока счёт пуст, падает каждый вызов — алерт не чаще раза в 30 минут. Статистика только по успешным вызовам: упавшие не пишутся.
* Репозиторий: findUsageByUserSince — агрегат по app_user_id (AiUsageByUser).
* Fix: вес из профиля (CurrentWeightProfileEditFieldHandler) писался в журнал до валидации профиля — подделанный callback мог записать недопустимый вес. Теперь, как в logWeight, сначала профиль.
* Тесты: OpenAiProviderProcessorErrorsTest — insufficient_quota публикует событие, rate_limit_exceeded — нет. AiQuotaAlertServiceTest — подозрительные по числу и доле, топ за сутки по расходам, кулдаун. CurrentWeightProfileEditFieldHandlerTest — недопустимый вес не попадает в журнал.

## 0.0.78 (23.10.2026)
[et-106] — Условия и политика под оплату в Stars, /paysupport
* Команда /paysupport (обязательна по правилам Telegram для ботов с оплатой) — тот же ответ, что /support. В меню команд не публикуется: SupportCalorieUpdateHandler регистрирует себя второй раз под Command.CALORIE_PAY_SUPPORT.
* Условия (calorieterms_ru/en): оплата только в Stars, ЮKassa убрана. Возврат — если подписка не предоставлена, иначе на усмотрение владельца; отмена платежа через Telegram/Apple/Google аннулирует подписку. Premium «расширяет», а не «снимает» лимиты. Новые разделы: противопоказания (РПП, беременность, лечебная диета) и 18+, права на присылаемый контент, ограничение ответственности («как есть», сбои сторонних сервисов, не больше суммы текущей подписки). От новостей можно отказаться через поддержку.
* Политика (calorieprivacy_ru/en): ЮKassa и данные карт убраны — платежи в Stars (ID транзакции и сумма). Убран раздел про обучение моделей на фото — противоречил «фото не храним». Добавлены передача данных за пределы страны и удаление аккаунта в течение 30 дней.
* Подпись к тарифам (payment.plans): бесплатный «Текст и голос — без лимитов» → «до 50 запросов в сутки» (calorie.ai-rate-limit.per-day).

[et-106] — ИИ не ответил — говорим пользователю
* Fix: при ошибке OpenAI (401 — ключ, 429 — лимиты или баланс, 5xx, таймаут) бот молчал: FeignException уходил в пул обработки апдейтов и только логировался. В API — голый 500 без текста.
* OpenAiProviderProcessor: ошибка провайдера, обрыв сети и ответ без текста (чат и расшифровка голоса) — AiUnavailableException с HTTP-кодом (0 — ответа не было). Другие боты на OpenAI получают её вместо FeignException — тоже RuntimeException.
* Бот (TelegramCalorieBotFacade): AiUnavailableException из любого обработчика — фото, текст, голос, отчёт за день — сообщение error.AI_UNAVAILABLE «⚠️ ИИ сейчас не отвечает — сбой на нашей стороне. Попробуйте ещё раз через пару минут» с клавиатурой. Попытку фото по тарифу уже возвращает FeatureAccessAspect.
* API (GlobalExceptionHandler): 503 AI_UNAVAILABLE с тем же текстом. Инсайты — как раньше AI_INSIGHT_FAILED, PDF — собирается без блоков ИИ, вечерняя сводка — день помечается отправленным.
* Тесты: OpenAiProviderProcessorErrorsTest — 401 / 429 / 500 / пустой ответ / ошибка расшифровки.

[et-106] — Новые тарифы и лимит ИИ для Premium
* Тарифы: Premium Месяц — 299 ⭐ (30 дней), 3 месяца — 699 ⭐ (90, выгода 22%), Год — 1990 ⭐ (365, выгода 45%). Коды CALORIE_PREMIUM_V2_MONTH / _THREE_MONTH / _YEAR, доступ к функциям — копия CALORIE_PREMIUM_MONTH (миграция 0.0.69, changeset 72).
* Все тарифы бота, что были в продаже (AVAILABLE), — в ARCHIVED: месяц 150 ⭐, 3 месяца 350 ⭐, 9 месяцев, тестовый за 1 ⭐. Купленные подписки на них работают до конца срока. Пробный период и бонусы не тронуты.
* Суточный лимит обращений к ИИ с подпиской — 150 вместо 300 (calorie.ai-rate-limit.per-day-premium). У подписок на старые тарифы — прежние 300 (per-day-by-plan), пока у пользователя есть неистёкшая подписка на такой тариф (идущая или в очереди): берётся наибольший лимит по его подпискам (AiRateLimiter.getPremiumDailyLimit). Без подписки — 50 вместо 100 (per-day).
* Описания тарифов (plans_ru/en): пункт «ℹ️ До 150 обращений к ИИ в сутки. Условия — на zefir.fit». Подпись к тарифам в боте (payment.plans) и «Premium закончился» (payment.premium-expired): «без ограничений / безлимит / без стопов» заменены, добавлена строка про лимит. Условия (calorieterms_ru/en): лимит 150 в сутки и прежние условия для подписок, купленных до 23.10.2026. Лендинг показывает лимит из конфига сам.
* Тексты ошибок оплаты: PLAN_NOT_FOUND — «тариф больше не продаётся», PRE_CHECKOUT_ERROR — «счёт больше не действует», оба отправляют в «💳 Подписка».
* Картинки тарифов (static/images/caloriescreens/price/tarif_ru/en.png): 299 / 699 ⭐, «Фото еды каждый день» вместо «без лимита», плашка «12 месяцев — 1990 ⭐ · выгода 45%», мелкая строка про лимит 150 и zefir.fit.
* Лендинг: 365 дней — «12 месяцев» (CalorieLandingService.describeDuration).
* Тесты: AiRateLimiterTest — старый тариф сохраняет свой лимит, пока подписка не истекла (даже в очереди за бонусом); без списка подписок — лимит по умолчанию. CalorieLandingServiceTest — 365 дней.

[et-106] — Расходы на ИИ по пользователям
* metrics_ai_interaction_record: новые колонки model, app_user_id, operation, cached_input_tokens, cost_usd (миграция 0.0.68, changeset 71) и индекс (app_user_id, created). Старые записи — без пользователя и стоимости.
* Кто вызвал ИИ и зачем — AiUsageContext (ThreadLocal, try-with-resources вокруг вызова). Операции AiOperation: DISH_PHOTO, DISH_TEXT, DISH_VOICE (расшифровка и разбор пишутся как голос — внешний контекст главнее вложенного), DAY_REPORT, PDF_REPORT, INSIGHT, CHANNEL_PHOTO (без пользователя).
* Стоимость — по прайсу AiModelPrice в момент вызова ($ за 1 млн токенов: gpt-5.1 / gpt-5 — 1.25 / 0.125 кэш / 10, gpt-4o, gpt-4o-mini-transcribe). Модели нет в прайсе — cost_usd пустой. Поменялся прайс — обновить enum, старые записи не пересчитываются.
* OpenAI: из usage читаются cached_tokens (prompt_tokens_details) — они в 10 раз дешевле. Расшифровка голоса больше не пишет 0 токенов: TranscriptionResponse разбирает usage (input_tokens / output_tokens).
* Метрики за день (MetricsLogUpdateHandler): у каждого провайдера — сумма в долларах.
* Тесты: AiUsageAccountingTest — цена с кэшем, контекст и вложенность, разбор usage чата и расшифровки.

## 0.0.77 (22.10.2026)
[et-105] — Учёт токенов ИИ: в metrics_ai_interaction_record больше не нули
* OpenAI и DeepSeek: Usage (models/openai) не разбирал prompt_tokens / completion_tokens из ответа — поля оставались null, saveInteractionRecord писал 0. Добавлен @JsonNaming(SnakeCaseStrategy).
* Gemini: input писался как null, а в output шёл totalTokenCount. Теперь promptTokenCount и candidatesTokenCount.

[et-105] — Переработка интерфейса бота
* Нижняя клавиатура — 3 ряда вместо 5: «Сегодня» / «Вода | Избранное» / «Аналитика | Меню». Новая кнопка ☰МЕНЮ (button.menu, ru/en) открывает /menu со всеми разделами. Раскладки клавиатуры и /menu разделены (KEYBOARD_LAYOUT, INLINE_MENU_LAYOUT в CalorieMenuButtons); Настройки, Профиль, FAQ, Подписка, Пригласить остались в /menu, а их подписи по-прежнему распознаются — старые клавиатуры в чатах работают.
* Единый стиль подписей меню (bot_ru/en, button.*): эмодзи, пробел, слово с заглавной — «📊 Сегодня», «💧 Вода», «⭐ Избранное», «⚙️ Настройки», «👤 Профиль», «📄 Аналитика», «📖 FAQ», «💳 Подписка», «💎 Пригласить», «☰ Меню». Тексты команд (Command) не менялись: они префиксы в callbackData через пробел, по ним фасад ищет обработчик. Старые подписи из клавиатур в чатах распознаются: русские совпадают с текстами команд, английские — LEGACY_LABELS в CalorieMenuButtons.
* Упоминания кнопок в текстах: «💎 Пригласить» в referral, на лендинге «💳 Подписка» — «в меню бота» вместо «на клавиатуре бота».
* Тесты: CalorieMenuButtonsTest — новая раскладка, кнопка меню, старые подписи, состав /menu.

[et-105] — Навигация по меню без состояния
* У экранов разделов внизу «← Меню» вместо «Закрыть» (common.button.to-menu, callback «/menu back»): Сегодня, Вода, Избранное (и режим удаления), Настройки, Профиль (раньше без выхода), Аналитика, FAQ, Подписка, Пригласить. «← Меню» превращает это сообщение в меню — и в меню, и на экране, открытом с нижней клавиатуры. «Закрыть» — у самого меню (последний ряд /menu).
* MenuCalorieUpdateHandler: «← Меню» показывает меню в том же сообщении; сообщение с картинкой (тарифы) удаляется, меню приходит новым. Кнопка «Меню» под другими сообщениями (старт-флоу) — как раньше.
* Избранное и Пригласить, открытые из меню, встают на его место (раньше — новым сообщением). Подписка из меню: тарифы с картинкой приходят новым сообщением, меню удаляется. Сообщение с меню узнаём по его клавиатуре (CalorieMenuButtons.isMenuKeyboard) — ничего не запоминаем. У админа «Пригласить» — по-прежнему новым сообщением с формой создания ссылки.
* Пустое избранное — с «← Меню», раньше экран оставался без кнопок.
* Тесты: CalorieMenuButtonsTest — «Закрыть» в меню, «← Меню», распознавание клавиатуры меню.

[et-105] — Подсказки для новичка: поле ввода и список команд
* Подсказка в пустом поле ввода (inputFieldPlaceholder нижней клавиатуры, keyboard.placeholder): «Напиши, что съел, или пришли фото 🍽» / «Type what you ate or send a photo 🍽» — видно, что бот понимает текст и фото, а не только кнопки.
* Список команд «/» выставляется ботом при старте (CalorieBotCommandsPublisher, setMyCommands) вместо ручной настройки в BotFather: /menu, /keyboard, /lang, /support, /terms, /privacy, описания — command.* в словарях. Отдельный список на каждый язык бота (language_code ru/en) и список без языка — на языке по умолчанию. Выключенный бот (BOTS_DISABLED) список не трогает, сбой Telegram старт не ломает.
* Тесты: CalorieBotCommandsPublisherTest, CalorieMenuButtonsTest — подсказка в поле ввода.

[et-105] — Кнопки карточки блюда
* DishKeyboards: «[ −10% ] [ 150 г ] [ +10% ]», «[ ➖ ] [ 2 порции ] [ ➕ ]», «[ 🗑 Удалить ] [ ⭐ В избранное ]». Текущие вес порции и число порций — в средней кнопке, рядом с кнопками, которые их меняют; кнопки-подписи «Вес порции:» / «Порций:» убраны. При одной порции на месте «➖» заглушка «·» — ряд не сдвигается. «Удалить» слева, подальше от большого пальца правой руки; «✅ В избранном» — на месте «В избранное». Карточка на ряд короче.
* Тексты: dish.button.weight-value, dish.button.portions-value (plural) вместо dish.button.portion-weight / portions; «⭐ В избранное», «🗑 Удалить» (ru/en). callbackData кнопок прежние — старые карточки в чатах работают.
* Тесты: DishKeyboardsTest.

[et-105] — «Сегодня»: листание прошлых дней
* Экран «Сегодня»: над шкалами ряд «[ ◀ ] [ Сегодня ] [ ▶ ]» — одинаковый на всех днях, какой день открыт — в заголовке дневника. На сегодня вместо «▶», на самом раннем дне (30 дней назад, TodayUpdateHandler.MAX_DAYS_BACK) вместо «◀» — заглушка «·»; накануне сегодня «▶» ведёт на сегодня. Прошлый день — дневник, итоги и шкалы за тот день и «← Меню», только просмотр. Дата старше 30 дней или из будущего приводится к границе.
* «🗑 Удалить» (today.button.go-to-remove, раньше «Перейти к удалению») и «📸 Поделиться днём» — в одном ряду.
* Дата — в callbackData: «📊СЕГОДНЯ d 2026-10-21». Норма прошлого дня — текущая из профиля (истории норм нет).
* Методы за дату: DishService.getDishesForDate, WaterEntryService.getTotalForDate, AnalyticsService.buildDayBars, DishTexts.buildDayDiaryText; сегодняшние — их частный случай. Тексты: today.button.today (ru/en).
* Тесты: TodayUpdateHandlerDaysTest.

[et-105] — Редактор профиля: счётчики и выбор из списка
* Счётчики (KeyboardTemplates.buildNumericKeyboard / buildDecimalKeyboard): по три шага в каждую сторону — «[ −10 ] [ −5 ] [ −1 ]» / «[ +1 ] [ +5 ] [ +10 ]», внизу «[ ← Назад ] [ ✅ Сохранить ]». Шаги: вес 0.1 / 1 / 5 (70.0 → 84.3 за 9 нажатий вместо 23), рост и возраст 1 / 5 / 10, нормы калорий и воды 50 / 100 / 500.
* Шаг за границу ставит границу (при весе 31.0 «−5» даёт 30.0), на самой границе шаги в её сторону ничего не делают — кнопки не пропадают, ряды не сдвигаются. Нормы без верхней границы (Integer.MAX_VALUE) — без переполнения.
* «← Назад» — выход без сохранения: в редакторе к списку полей, в пошаговом заполнении профиля к экрану профиля (KeyboardTemplates.getBackData). Доп. ряд («↺ По формуле» у воды) — над «Назад / Сохранить».
* Выбор из списка (пол, цель, активность, диета): ✅ у текущего значения (getCurrentValue в обработчиках полей) и «← Назад».
* Строка со значением шлёт NO_ACTION_CALLBACK вместо «noop» — фасад больше не пишет в лог «Unknown callback data: noop» на каждое нажатие.
* Тесты: KeyboardTemplatesTest.

[et-105] — Цветные кнопки
* Цвет кнопки (поле style, Bot API 9.4) на telegrambots 6.9.7.1 без обновления библиотеки: StyledInlineKeyboardButton (подкласс InlineKeyboardButton с @JsonProperty("style")) и ButtonStyle — PRIMARY синий, SUCCESS зелёный, DANGER красный (других цветов в Telegram нет). TelegramKeyboard.button(text, data, style) и withStyle(button, style) — для кнопок с url / webApp. Ответы Telegram со style библиотека читает: неизвестные поля игнорируются (@JsonIgnoreProperties у BotApiObject). Старые клиенты показывают серую кнопку.
* Раскраска. 🔴 удаление и отмена: «🗑 Удалить» в карточке блюда и на «Сегодня», «🗑 Перейти в режим удаления» и блюда в режиме удаления избранного, «Да» в подтверждении удаления, «↩️ Отменить N мл» у воды. 🟢 подтверждение и оплата: «✅ Сохранить» в счётчиках профиля, «Да, пересчитать» нормы, «✅ Обновить» из калькулятора, кнопки тарифов. 🔵 главный призыв: «Заполнить профиль» и «Далее» в старт-флоу, «✏️ Изменить профиль» / «🔄 Заполнить профиль» (пустой профиль), инструкция в FAQ, «Написать в поддержку», «📸 Поделиться днём», «🚀 Переслать другу», «💳 Подписка» в меню, в сообщении о лимите и «Premium закончился». Навигация, кнопки-значения, выбор из списка и остальное — без цвета.
* Тесты: StyledInlineKeyboardButtonTest (style в JSON запроса, чтение апдейта со style, withStyle сохраняет url / webApp), цвет в DishKeyboardsTest, KeyboardTemplatesTest, CalorieMenuButtonsTest.

[et-105] — Кнопки собираются в одном месте
* TelegramKeyboard (common/library/tgutils): urlButton, webAppButton (с цветом и без), noActionButton (подпись, callback NO_ACTION), placeholderButton («·»). NO_ACTION = "temp" переехал из фасада в TelegramKeyboard (TelegramCalorieBotFacade.NO_ACTION_CALLBACK ссылается на него), локальные NO_ACTION / DUMMY_CALLBACK / PLACEHOLDER_TEXT убраны. Пустой ряд в билдер не добавляется.
* Калорийный бот собирает кнопки только через TelegramKeyboard и TelegramKeyboard.builder(): без new InlineKeyboardButton / InlineKeyboardMarkup и new TelegramKeyboardBuilder (меню, поддержка, юридические ссылки, «Переслать другу», приглашение, FAQ, старт-флоу, карточка блюда, «Сегодня»). Поведение и callbackData прежние.
* Навигация — в CalorieMenuButtons: buildCloseButton (меню, старт-флоу, выбор языка, «Premium закончился» — без «❌») и buildBackButton.
* Подписи «назад» — «← Куда»: «← Назад» (common.button.back, к списку напоминаний, к списку блюд, в счётчиках профиля), «← Настройки» вместо «🔙 Вернуться к настройкам», «← Избранное» вместо «🔁 Вернуться к добавлению», «← Профиль» (profile.button.back) вместо «Вернуться» в редакторе профиля; ключ common.button.return убран.
* Тесты: TelegramKeyboardTest.

## 0.0.76 (20.10.2026)
[et-104] — Виральность и партнёры: бонус по ссылке партнёра, метка кампании на лендинге, приглашения без спама, карточка «мой день»
* Бонус по партнёрской ссылке (миграция 0.0.67, changeset 70): utm_links.bonus_days — сколько дней Premium получает новичок, пришедший по ссылке (кроме реферальных), поверх пробного периода. В форме создания ссылки — поле «Бонус новым» (0–30, по умолчанию 7), в сообщении админу о созданной ссылке — бонус. Тариф CALORIE_PARTNER_BONUS (SYSTEM_BONUS, лимиты — копия премиума, названия в plans_ru/en), срок выдачи — bonus_days ссылки. UtmService.processClick сообщает, сколько дней положено (только при первой записи источника — повтор /start бонус не повторит), выдаёт ReferralRewardService.grantPartnerBonusOrZero из StartUpdateHandler, новичку — сообщение start.partner-bonus после пробного периода. Выдача не в UtmService: зависимость от подписок замкнула бы круг бинов (подписки → реестр ботов → бот канала → UtmService) — контекст не поднимался.
* Метка кампании на лендинге: zefir.fit/?utm=код — кнопки «Открыть в Telegram» и калькулятор ведут по этому коду, а не по calorie.landing.start-code. Код проверяется (UtmService.findLandingCodeOrNull: формат и существующая UTM-ссылка, неизвестный игнорируется, автосоздания нет) и запоминается в cookie zefir_utm на 30 дней. CalorieLandingService.getLandingPage(language, campaignCode).
* Приглашение в старт-флоу (InvitePromptSender.sendStartFlowInvite): после инструкции, перед шагом профиля — что дают приглашения (+3 другу, +7 и +30 тебе) и кнопки «Переслать другу» и «Подробнее о наградах». Один раз за всё время: «Далее» есть в каждом /start, отметка — user_settings.invite_prompt_last_at (claimFirstInvitePrompt).
* Приглашение после вечернего отчёта (InvitePromptSender.sendAfterDailyReportIfDue, DailySummarySchedulerProcessor): «день записан — поделись днём или позови друга» с кнопками карточки и «Переслать другу». Не раньше 3 дней после прихода и не чаще раза в 7 дней, считая и старт-флоу; проверка и отметка — одним UPDATE (UserSettingsRepository.claimInvitePrompt). Сбой не мешает отчёту.
* «Переслать другу» — url-кнопка t.me/share/url (InviteLinks): Telegram открывает выбор чата с текстом и реферальной ссылкой. Раньше была switch_inline_query, а inline-режима у бота нет — в чат вставлялось «@бот текст». referral.share-text — без ссылки, Telegram добавляет её сам. InviteLinks — общие ссылки на бота и кнопки приглашения (экран «💎Пригласить», предложения, карточка).
* Карточка «мой день» (DayCardService, DayCardCalorieUpdateHandler, templates/daycard.html, Command.CALORIE_DAY_CARD): кнопка «📸 Поделиться днём» на экране «Сегодня» и в предложении после вечернего отчёта. Картинка 1080×1350: калории и БЖУ за сегодня против нормы, серия дней, число блюд, маскот, внизу — реферальная ссылка автора и бонус по ней. Подпись к фото — со ссылкой: при пересылке она уходит вместе с картинкой. Нет блюд за сегодня — card.empty. Повторное нажатие раньше 15 секунд игнорируется (рендер тяжёлый).
* HtmlPdfRenderer (utils): XHTML → PDF и PNG первой страницы — шрифты, протокол classpath:, Batik вынесены из ReportService, PDF-отчёты рендерятся через него же.
* Тексты: start.partner-bonus, invite.start-flow, invite.prompt, invite.button.details, card.* (ru/en), admin.utm.created — {5} бонус новым.
* Тесты: DayCardServiceTest (с -Dreport.preview.dir сохраняет карточки PNG), InvitePromptSenderTest; UtmServiceTest — бонус партнёра и код с лендинга, ReferralRewardServiceTest — выдача бонуса партнёра, CalorieLandingServiceTest — код кампании; CalorieRemindersInactiveUsersTest — новый параметр конструктора.

## 0.0.75 (20.10.2026)
[et-103] — Отчёт по источникам: откуда приходят пользователи, кто ведёт дневник и платит
* /utmstats (UtmStatsCalorieUpdateHandler, Command.CALORIE_UTM_STATS) — только calorie.utm.admin-telegram-ids, остальным бот не отвечает (раньше такой текст ушёл бы в распознавание еды). /utmstats — сводка за 30 дней, /utmstats 7 — за 7, /utmstats blogger_oleg [дни] — воронка одного источника; ref и zch — вся группа друзей / постов канала. Дни — 1–365, аргументы в любом порядке.
* Сводка (UtmReportService.buildReport): новых всего, по ссылкам и сами; оплаты за период (все пользователи); таблица источников — переходы, новые, выбрали язык, первое блюдо, блюда в 3 разных дня за первую неделю, оплатили, ⭐; рефералка — приглашённые и что с ними, выданные бонусные дни по видам наград (кроме отменённых), топ-5 пригласивших. Реферальные коды ref<id> собраны в строку «ref*», посты канала zch<id> — в «zch*», пришедшие без ссылки — «—».
* Воронка — по когорте: пришедшие за период и что они сделали к сегодняшнему дню (оплаты — за всё время). Новый пользователь — тот, кому выдан пробный период (тариф SYSTEM_FREE / ARCHIVED_SYSTEM_FREE): так считаются и пришедшие сами. «3 дня» в отчёте считаются по датам UTC, награда пригласившему — по таймзоне друга, поэтому на границе суток числа могут расходиться на единицы.
* Запросы — UtmReportRepository (нативные, только чтение, проекции): findSourceFunnels, findClicks, findPayments, findBonusGrants, findTopReferrers. Новых таблиц и миграций нет: отчёт строится из utm_attributions, utm_clicks, dishes, payments, user_subscription, user_settings.
* Вечерний отчёт метрик (MetricsLogUpdateHandler, 23:50): строка «📈 Калорийный бот: новых N (по ссылкам M, сами K) · оплат P · S ⭐» за день (UtmReportService.buildDailyLine). Сбой строки только логируется — остальные метрики уходят. Локальная переменная MetricsAiLog переименована в aiLog: заслоняла логгер.
* Тексты отчёта — по-русски в UtmReportService (только для админов, как отчёт канала), а не в словарях бота.
* ReferralRewardService.getActivationWindowDays — окно «первой недели» для отчёта.
* Тесты: UtmReportServiceTest, UtmStatsCalorieUpdateHandlerTest.

## 0.0.74 (19.10.2026)
[et-102] — Награды за приглашение: другу за первое блюдо, пригласившему за активного и оплатившего друга
* Три награды за приглашение (ReferralRewardService), каждая выдаётся один раз:
  * приглашённому (пришёл по ссылке ref<id>, et-101) — +3 дня Premium за первое блюдо;
  * пригласившему — +7 дней, когда друг вёл дневник 3 разных дня (в таймзоне друга) за первые 7 дней после прихода. Не за первое блюдо: одно фото с фейкового аккаунта награду не принесёт. За активных друзей — не больше 14 дней за последние 30 дней: до лимита меньше 7 — выдаётся остаток, лимит набран — дни не выдаются, но друг отмечается, чтобы следующее блюдо не повторило попытку. Через 7 дней без нужных дней награда уже не выдаётся;
  * пригласившему — +30 дней за первую оплату подписки другом, без лимита: эта награда сама себя окупает. Если за этот платёж вернули деньги, награда отменяется: бонусная подписка пригласившего отменяется (остаток сгорает, следующие подписки сдвигаются раньше), отметка снимается — следующая настоящая оплата снова её принесёт; пригласившему приходит referral.reward.friend-paid-revoked. Платёж и бонусная подписка запоминаются в referrer_paid_payment_id / referrer_paid_subscription_id.
  * Конфиг calorie.referral: activation-days (3), activation-window-days (7), inviter-limit-days (14). Сроки наград — у тарифов.
* Бонусные тарифы CALORIE_REFERRAL_INVITED (3 дня), CALORIE_REFERRAL_INVITER (7) и CALORIE_REFERRAL_FRIEND_PAID (30) со статусом SYSTEM_BONUS, лимиты — копия CALORIE_PREMIUM_MONTH, названия в plans_ru/en (миграция 0.0.66, changeset 69). Бонус встаёт в очередь за текущей подпиской: у приглашённого — после пробного периода.
* utm_attributions: invited_rewarded_at, referrer_rewarded_at + referrer_bonus_days (0 — лимит), referrer_paid_rewarded_at + referrer_paid_bonus_days. Строка приглашённого берётся под блокировкой (findDishRewardPendingForUpdate, findPaymentRewardPendingForUpdate): блюда или платежи, пришедшие одновременно, не выдадут награду дважды. Строки тех, кому ничего не положено (не приглашённые, всё получившие, прошла первая неделя), не блокируются.
* Дни с блюдами — StreakService.countDishDaysBetween (DishRepository.countDishDaysByUserIdBetween): та же разбивка по дням в таймзоне пользователя, что и у серии; подстановка зоны в SQL вынесена в getSqlZoneName / getSqlOffsetSeconds.
* Слушатели наград — @Async (общий пул Spring), а не в потоке апдейта: после коммита поток ещё держит соединение транзакции блюда, а награда открывает свою (REQUIRES_NEW) — два соединения на каждое блюдо, и 16 потоков апдейтов против 10 соединений пула могли зависнуть, ожидая друг друга. Заодно ответ на блюдо не ждёт выдачи наград и сообщений другу.
* Срабатывание: DishService публикует DishAddedEvent из единой точки добавления блюда (markDishAdded — ИИ, вручную, из избранного; бот и миниаппка), платёжный модуль — SubscriptionPurchasedEvent. ReferralRewardNotifier слушает оба после коммита (@TransactionalEventListener), выдаёт награды в своей транзакции (REQUIRES_NEW) и пишет получателю на его языке (referral.reward.invited / inviter / inviter-limit / friend-paid). Сбой награды или отправки только логируется — блюдо и платёж уже сохранены. Заблокировавшим бота не пишем.
* Экран «💎Пригласить»: три награды с условиями (дни — из тарифов и конфига) и счётчики — пришли по ссылке, ведут дневник, оформили Premium, получено дней (ReferralRewardService.getStats). Текст для пересылки другу — с бонусом «+3 дня Premium».
* Тесты: ReferralRewardServiceTest, ReferralRewardNotifierTest (в т. ч. отмена награды при возврате); DishServiceOwnershipTest, DishServiceAiResponseTest — новый параметр конструктора.

## 0.0.73 (19.10.2026)
[et-101] — Атрибуция по UTM-ссылкам: откуда пришёл пользователь
* Таблица utm_attributions (миграция 0.0.65, changeset 68; UtmAttribution, UtmAttributionRepository): у нового пользователя запоминается первая UTM-ссылка, по которой он запустил бота, а по реферальной (ref<id>) — и кто пригласил (referrer_app_user_id). Одна строка на пользователя, пишется один раз (INSERT ... ON CONFLICT DO NOTHING). Старые пользователи, перешедшие по ссылке позже, попадают только в utm_clicks. Основа для наград за приглашение и отчёта по источникам.
* Новый пользователь — тот, кому /start только что выдал пробный период (выдаётся один раз). Раньше utm_clicks.is_new_user означал «первый переход по любой UTM-ссылке», и старый пользователь, впервые перешедший по ссылке, считался новым. StartUpdateHandler теперь выдаёт пробный период до учёта перехода.
* Переход по своей реферальной ссылке не учитывается. Реферальной считается только ссылка ref<appUserId> типа «Пользователь»: ссылки этого типа из админской формы (например, блогера) никого не делают пригласившим.
* Форма UTM-ссылки (/calorie/utm-form): свой код ссылки (blogger_oleg) — 3–32 символа, латиница, цифры, «_» и «-», приводится к нижнему регистру. Коды на ref, zch и p_ заняты ботом, занятый код не перезаписывается — админ получает сообщение, ссылка не создаётся (admin.utm.code-invalid / code-reserved / code-taken). Пусто — как раньше, partner_<8 символов>.
* UtmService.saveLink берёт тип владельца из формы (раньше всегда «ТГ-канал»), в описание пишет только описание (раньше — склейку типа, названия, источника и описания).
* Админы UTM-ссылок — в конфиге calorie.utm.admin-telegram-ids (CALORIE_UTM_ADMIN_IDS), а не в коде.
* Индекс utm_clicks (utm_link_id) для отчётов по ссылкам.
* Тесты: UtmServiceTest.

## 0.0.72 (16.10.2026)
[et-99] — Библиотека Telegram 6.9.7.1, распознавание фото и UTM для канала
* telegrambots-spring-boot-starter и telegrambots-abilities 6.9.0 → 6.9.7.1 (Bot API 7.0): нужны реакции на посты канала. Общее для всех ботов: CallbackQuery.getMessage() теперь MaybeInaccessibleMessage — для удалённых и старых сообщений Telegram присылает только чат и id. TelegramBot.getCallbackMessage отдаёт Message, как раньше делала библиотека (у недоступного — с чатом и id). Переведены 8 мест: обработчики редактирования профиля питания (CalorieNutritionProfileEditCallbackUpdateHandler, CalorieNutritionProfileRecalculate, Abstract{Enum,Decimal,Numeric}ProfileEditFieldHandler), CalorieRemindersSettingsHandler, CalorieFavoriteDishAddCallbackUpdateHandler и PomidoroTelegramFacade помидоро-таймера. Остальные места берут у сообщения только чат и id — они есть у обоих типов.
* DishService.recognizePhotoForChannelOrNull — распознавание еды на фото по ссылке для канала («Угадай калорийность»): тот же промпт, названия по-русски, без пользователя, лимитов и записи в дневник; метрики ИИ — на бота канала.
* UtmService: коды zch<id поста> для ссылок на бота из постов канала (getOrCreateChannelPostCode, владелец TG_CHANNEL) и подсчёт переходов по ним за период (countChannelClicksSince; UtmClickRepository.countByCodePrefixSince / countNewByCodePrefixSince).
* Проверено, что обновление больше ничего не меняет: запросы (sendMessage, editMessageText) уходят тем же JSON, что с 6.9.0, включая устаревшие в Bot API 7.0 disable_web_page_preview и reply_to_message_id; новые проверки validate() и поле формы reply_parameters срабатывают только для новых полей, которые проект не заполняет; приём апдейтов (DefaultBotSession, TelegramLongPollingBot) и Spring-стартер не изменились. Из транзитивных зависимостей поменялись только guava, mapdb и eclipse-collections — их тянет неиспользуемый telegrambots-abilities — и httpmime 4.5.13 → 4.5.14. Известный баг 6.9.7.1: в Chat поля customEmojiStickerSetName и profileAccentColorId объявлены Boolean — сломается только разбор ответа getChat, проект его не вызывает.
* Тесты: TelegramBotCallbackMessageTest; TelegramLibraryCompatibilityTest — что проект ждёт от библиотеки (JSON запросов, разбор кнопок под недоступными сообщениями, оплаты, реакций).

## 0.0.71 (15.10.2026)
[et-98] — Серия и отчёты без всей истории
* Серия дней: дни с блюдами считаются в БД — distinct дата в таймзоне пользователя (DishRepository.findDishEpochDaysByUserId), строка на день, а не время каждого блюда. Лучшая серия по-прежнему за всю историю. Фиксированное смещение (+03:00, GMT+3) передаётся числом поверх UTC: такую строку Postgres в AT TIME ZONE читает с обратным знаком.
* Отчёты (PDF, Insights, дашборд мини-приложения — ReportSourceLoader) грузят нормы, действовавшие в период (UserNutritionProfileEntryService.getAllActiveBetween), и вес за период плюс 7 дней до него для сглаживания тренда, плюс внесённые в период задним числом (WeightEntryService.getReportWeights). Раньше — вся история норм и веса. ИИ-инсайты берут последние 20 взвешиваний запросом (getLastWeights), а не всю историю.
* Тесты: ReportServicePdfTest, ReportServiceAiInsightTest — под новые методы загрузки.

## 0.0.70 (15.10.2026)
[et-97] — Нагрузка: пул апдейтов, параллельные дневные отчёты
* Апдейты всех ботов идут в свой пул (BotUpdateExecutorConfig, bots.update-executor: 16 потоков, очередь 200), а не в общий пул Spring (8 потоков, бесконечная очередь). Раньше восемь пользователей, ждущих ИИ, задерживали клики всех остальных, а при наплыве очередь росла без предела и бот отвечал через минуты.
* Очередь переполнена — пользователь сразу получает «бот перегружен, повторите через минуту» (TelegramBot.getOverloadedText, в калорийном боте — common.overloaded на его языке), замок inProcess снимается. Оплата (pre-checkout, успешный платёж) при переполнении не теряется — обрабатывается сразу в потоке приёма.
* spring.task.execution.mode: force — общий пул Spring (applicationTaskExecutor) для остальных @Async (вебхуки платежей) остаётся: в Boot 3.5 без force он не создаётся, если в контексте есть свой пул.
* Дневные отчёты (DailySummarySchedulerProcessor) готовятся параллельно — по calorie.daily-summary.parallelism (5) одновременно, а не по одному: ИИ отвечает 10–30 с, и 100 отчётов с одинаковым часом расходились 15–50 минут. Кому пора — решается до отправки быстрыми запросами к БД; шедулер ждёт, пока уйдут все, так что следующий запуск не отправит отчёт второй раз. День отмечается отправленным, как и раньше, только после успешной отправки.
* Сбой ИИ в вечернем отчёте больше не повторяет экран «Сегодня»: раньше день не отмечался отправленным, и при недоступном ИИ пользователь каждые 30 минут до полуночи снова получал «Сегодня». Теперь, если экран уже ушёл, а ИИ упал, день отмечается отправленным (ошибка — в лог, попытку отчёта аспект возвращает). Ошибка до отправки экрана (пользователь не найден, БД) по-прежнему оставляет день на повтор.
* Тесты: TelegramBotOverloadTest, BotUpdateExecutorConfigTest, CalorieRemindersInactiveUsersTest (reportsAreBuiltInParallelAndAllMarked, aiFailureStillMarksDaySoTodayIsNotResent, failureBeforeTodayScreenLeavesDayForRetry).

## 0.0.69 (15.10.2026)
[et-96] — Производительность
* Индекс dishes (user_id, created) — миграция 0.0.60. Все выборки блюд (за день, за период, count, max(created) в шедулерах напоминаний) шли полным просмотром таблицы.
* TelegramUserService.createOrGetUserByTelegram: если пользователь уже есть, привязан к AppUser и не блокировал бота, хватает одного SELECT без транзакции. Раньше на каждый апдейт, включая клики, открывалась пишущая транзакция и проверялся баланс генераций. Баланс создаётся при регистрации, а в редком пути (разблокировка, старая запись без AppUser) досоздаётся уже после привязки: раньше проверка шла до неё, с appUserId = null. Операции с балансом (GenerationBalanceOperationService.createNewBalanceOperation — оплата и возврат пакета генераций) сами создают строку, если её нет, а не падают с GenerationBalanceNotFoundException.
* Язык пользователя кэшируется в памяти (UserSettingsService.findLanguageCode). CalorieTexts.get читал его из БД на каждый текст, 3–10 одинаковых SELECT за апдейт. Кэш сбрасывается в setLanguageCode (сразу и после завершения транзакции), других мест записи языка нет.
* Шаблон PDF-отчёта и маскот читаются с диска один раз, а не на каждый отчёт (ReportService.getCachedResourceOrNull).
* Рассылка админа (AdminMessageSenderUpdateHandler) идёт в своём потоке: обработчик сразу отвечает «Broadcast queued: N» и освобождает inProcess и поток @Async, в конце админ получает итог (sent / blocked / failed). Шлём только тем, кто не блокировал бота, не быстрее 20 сообщений в секунду. 429 — ждём retry_after и повторяем, 403 — пользователь помечается заблокировавшим, 400 при HTML — повтор простым текстом. Клавиатура строится одна на язык (CalorieMenuButtons.buildKeyboard(AppLanguage)), а не на каждого получателя. Пустой текст не рассылается.
* Кнопки «Сегодня»: пять методов get*BarButton заменены одним AnalyticsService.buildTodayBars — профиль, блюда, вода и язык читаются один раз (было около 20 запросов на клавиатуру). Шкала без нормы не показывается явно, а не через catch (Exception) → "", который прятал любой NPE.
* Карточки блюд после фото (DishTexts.buildDishCardTexts): блюда и профиль за день читаются один раз на все карточки, а не на каждое распознанное блюдо. Пустые КБЖУ в сегодняшних блюдах считаются нулём, а не роняют карточку.
* Дашборд мини-приложения (UiAnalyticsService.getDashboardData) берёт блюда, вес, профиль и таймзону из одного ReportSourceLoader.loadPeriod — раньше они грузились отдельно, а затем ещё раз в loadPeriod. Вес за период — из той же истории, отфильтрованной по createdAt, как в WeightEntryService.getAllWeightByPeriod.
* Тарифы не кэшируются намеренно: plan_features правятся руками в БД и должны подхватываться без перезапуска, а активный план меняется оплатой, триалом, возвратом и шедулером — кэш показал бы FREE сразу после оплаты.
* Лимиты для мини-приложения (CalorieAccessService.getAllLimits, getRemainingLimits) читают счётчики одним запросом (UserFeatureUsageService.getUsedCounts) и ничего не пишут. Раньше на каждую фичу — getOrCreate счётчика с INSERT/сбросом при GET и отдельное чтение таймзоны. Строки нет или период сменился — использовано 0, как будет после сброса.
* Промпты ИИ-отчётов на двух языках: английскому пользователю — английский промпт целиком (ReportCalorieBotPromptsEn: дневной отчёт, саммари и паттерны Insights, PDF, персона), остальным — русский (ReportPrompts.of). Раньше весь промпт был русским с одной строкой «отвечай по-английски», и дневной отчёт иногда вставлял русские слова в английский ответ. На язык промпта переведены и правила цели и питания (GoalPromptRules), и данные дневного отчёта (DayReportPrompt: вступления, темы советов, дата, профиль, итоги, строки блюд). Строка «язык ответа» в промптах осталась; в английских добавлена просьба переводить названия блюд — их пользователь мог записать по-русски.
* Температура творческих запросов (OpenAiChatCompletionRequest.TEMPERATURE_CREATIVE) снижена с 0.9 до 0.8 — ими пользуется только дневной отчёт калорийного бота.
* Тесты: UserSettingsServiceLanguageCacheTest, TelegramUserServiceFastPathTest, AdminMessageSenderUpdateHandlerTest, AnalyticsServiceTodayBarsTest, CalorieAccessServiceLimitsTest, ReportPromptsConsistencyTest (одинаковые подстановки в RU и EN, совпадение вступлений и тем совета, ни одной русской буквы в английском промпте); ReportServiceAiInsightTest, ReportServicePdfTest, DayReportPromptTest — под английские промпты и язык в сигнатурах.

## 0.0.68 (14.10.2026)
[et-95] — Транзакции и гонки
* Счётчик ответов бота (TelegramUser.responseCount) увеличивается одним UPDATE ... SET response_count = response_count + 1 (TelegramUserRepository.incrementResponseCount). Раньше сохранялся весь TelegramUser, загруженный до запроса к ИИ: параллельные фото теряли инкременты, а устаревшая копия затирала поля, изменённые за эти секунды, — например, isBotBlocked после блокировки бота (пользователь снова попадал в рассылки).
* Первый заход нового пользователя (мини-приложение шлёт запросы параллельно) больше не даёт 500: профиль питания и строка счётчика фичи создаются через INSERT ... ON CONFLICT DO NOTHING (UserNutritionProfileRepository / UserFeatureUsageRepository.insertIfAbsent). Раньше find → save, и проигравший гонку падал на уникальном индексе.
* TelegramUserService.createOrGetUserByTelegram: кнопки обходят замок inProcess, поэтому /start и кнопка нового пользователя шли параллельно и второй апдейт падал на уникальном индексе (лишний AppUser откатывался, нажатие терялось). Теперь метод без @Transactional: попытка в своей транзакции (TransactionTemplate), при нарушении уникальности — один повтор в новой, где пользователь уже находится.
* Часовой пояс читается без создания настроек: UserSettingsService.getZoneId (нет настроек — пояс по умолчанию, как у созданных). Им пользуются 25 мест, которым нужен только пояс, — в том числе методы @Transactional(readOnly = true), где запись спрятанным getOrCreate была бы неожиданной. Настройки создаются явно в TelegramCalorieBotFacade при обращении к боту: по строке user_settings шедулеры решают, кому слать отчёт и напоминания. getOrCreate с REQUIRES_NEW остался там, где настройки меняют или показывают целиком.
* Отметки «последнее напоминание» (updateMealLastReminder, updateDailyLastReminder) — UPDATE одной колонки, а не load → save всей сущности, который мог затереть настройки, изменённые пользователем в этот момент. Нет настроек — отмечать нечего.
* UserNutritionProfileService: @Transactional снят с класса и стоит только на пишущих методах. Расчёты (calcFormulaCaloriesOrNull, checkTargetCalculateParams, previewAutoNorm) больше не открывают транзакцию и не берут соединение из пула. Удалены неиспользуемые updateCaloriesNorms, updateWaterNorms, updateWaterTarget — они сохраняли норму в обход validateProfile.
* Своя транзакция у методов, которые пишут: WeightEntryService.deleteWeightEntryById (derived deleteBy без транзакции падает), UserFavoriteDishService.addDishFromFavorite и addDishFromFavoriteDto (блюдо и lastUsedAt избранного — вместе).
* Избранное: гонка «проверили — нет дубля — вставили» (двойной тап, бот + сайт) отдаёт FAVORITE_DISH_ALREADY_EXISTS вместо 500 — нарушение uk_user_favorite_dishes_user_name перехватывается в saveFromDish, другие нарушения пробрасываются.
* Реферальная ссылка (UtmService.getOrCreateReferralLink): find, затем INSERT ... ON CONFLICT (code) DO NOTHING. UtmService.createLink удалён.
* Оплата из мини-приложения (CaloriePaymentService.createPaymentLink): если Telegram не отдал ссылку на счёт, платёж помечается FAILED (PaymentService.markFailed), а не висит в CREATED. Запись по-прежнему создаётся до запроса к Telegram и не одной транзакцией с ним — иначе соединение с БД было бы занято всё время HTTP-запроса.
* Тесты: CaloriePaymentServiceTest (отказ Telegram → FAILED, ошибка пометки не подменяет PAYMENT_FAILED); моки часового пояса в CalorieAiInsightServiceTest, ReportServiceAiInsightTest, ReportServicePdfTest, WeekTextsTest — на getZoneId.

## 0.0.67 (14.10.2026)
[et-94] — Чужие блюда, сброс дневного лимита, проверка настроек
* PATCH /calorie/dishes/{dishId}/portion: id из тела запроса больше не попадает в блюдо (DishDto.mergeToEntity). Раньше владелец проверялся по пути, а save() обновлял блюдо с id из тела — так можно было перезаписать любое блюдо и присвоить его себе. Нет блюда — 400 DISH_NOT_FOUND, чужое — DISH_NOT_BELONG_USER (раньше NPE или пустой ответ).
* Бот: кнопки блюда проверяют владельца — callback_data клиент может подделать, а id блюд идут подряд. Удаление (DishService.removeUserDish), вес порции и количество порций (changePortionWeightByPercentOrNull, saveNewPortionsCountOrNull), карточка из «Сегодня», клавиатура после «Сохранить блюдо», подтверждение удаления из избранного (UserFavoriteDishService.getUserFavoriteDishOrNull). Чужое или удалённое блюдо — сообщение об ошибке вместо NPE. Значения процента и порций не ограничены (своё блюдо — своё дело), кроме порций меньше одной.
* Вес блюда = вес порции × порции считается через Dish.scale, а не умножением int: при огромном числе порций вес упирается в максимум, а не уходит в минус (Dish.applyPortionWeightPercentDelta, DishService.saveNewPortionsCountOrNull, DishDto.checkValuesNotNull).
* Незнакомая кнопка больше не удаляет блюдо: TelegramCalorieBotFacade отправлял в CALORIE_DELETE всё, для чего не нашёл обработчик («xxx 123» удаляла блюдо 123). Теперь нажатие ничего не делает, в лог — предупреждение (кроме кнопок-подписей NO_ACTION_CALLBACK).
* Дневной лимит фич (фото, отчёт за день) сбрасывается в полночь пользователя. 18 часов защиты от смены таймзоны отсчитывались от момента сброса — первого обращения за день: после первого фото в 23:00 лимит назавтра не обнулялся до 17:00. Теперь last_reset_utc — полночь дня сброса (UserFeatureUsageService.getStartOfTodayUtc), старые строки переведены миграцией 0.0.59.
* PUT /calorie/settings проверяет значения: таймзона (INVALID_TIMEZONE), час отчёта 0–23 (INVALID_DAILY_SUMMARY_HOUR), интервал напоминаний 60–1440 минут (INVALID_MEAL_REMINDER_INTERVAL, {min} и {max} в params). Сохранённая раньше неизвестная таймзона больше не ломает запросы и шедулеры — UserSettings.getZoneId() берёт таймзону по умолчанию.
* Замок «одно сообщение пользователя за раз» (TelegramBot.inProcess, общий для всех ботов) — потокобезопасное множество (ConcurrentHashMap.newKeySet) вместо HashSet. Ставится в потоке приёма апдейтов, снимается в @Async-потоке: HashSet мог потерять снятие, и пользователь до перезапуска получал на всё «предыдущее сообщение обрабатывается».
* Тесты: DishServiceOwnershipTest, UserFeatureUsageServiceResetTest, UserSettingsServiceValidationTest, TelegramBotInProcessTest; в SettingsTextsTest — строка языка (тест не обновили в et-89).

## 0.0.66 (14.10.2026)
[et-93] — Серия дней: последние 7 дней, рекорд, вода засчитывается
* GET /calorie/streak (StreakController → StreakService, StreakDto): текущая серия, лучшая за всю историю, есть ли записи сегодня (todayLogged) и последние 7 дней по таймзоне пользователя, последний — сегодня. Раньше был только GET /calorie/dishes/streak с числом — мини-приложению нечем было рисовать дни, они были заглушкой.
* День засчитывается, если записана еда или вода (отметки за день в сумме больше нуля): в днях без еды по схеме голодания серия не рвётся. Сегодня ещё пусто — серия считается от вчера, как и раньше.
* Лучшая серия — по всем блюдам и воде, а не за последний год (DishRepository.findAllCreatedByUserId, WaterEntryRepository.findWaterDatesByUserId).
* GET /calorie/dishes/streak оставлен для старого мини-приложения (@Deprecated), считает так же; в Swagger у него было описание «Удалить блюдо». DishService.getCurrentStreak и DishRepository.findCreatedByUserIdAndCreatedBetween удалены.
* Тесты: StreakServiceTest.

[et-93] — Цель и тип питания влияют на нормы и ИИ
* Промпты были заточены под похудение: дневной отчёт советовал «закрыть кухню» при переборе даже тому, кто набирает вес, а цель модель видела только как GAIN_WEIGHT и общую фразу «учитывай цель». Теперь во все четыре промпта (дневной отчёт, саммари и шаблоны Insights, PDF) код подставляет блок «ЦЕЛЬ И ТИП ПИТАНИЯ» (utils/GoalPromptRules): что для этой цели хорошо и что плохо. При наборе недобор — главный риск, перебор до 15% — не проблема, никаких «есть меньше»; при поддержании отклонение оценивается в обе стороны.
* Тип питания: LOW_CARB — углеводы не выше 25% калорий, освободившиеся калории уходят в жиры; VEGAN — белок +10% (растительный усваивается хуже). Поправки — поля DietType (proteinsFactor, maxCarbsShare), считаются в recalcTargets. Новые нормы у пользователей появятся при следующем пересчёте профиля. В промптах: веганам — никаких продуктов животного происхождения (в т.ч. в заменах PDF), на низкоуглеводном недобор углеводов не проблема.
* Темы совета на завтра — под цель (DayReportPrompt.TipTheme): «есть медленнее», «специи без лишних калорий», «порядок блюд», «сладкое без срывов» не выпадают тем, кто набирает вес; для них три новые темы. В профиле для дневного отчёта цель и тип питания словами, а не enum.
* PDF: при поддержании вес в пределах ±0,5 кг — зелёная плашка, заметный уход — жёлтая (раньше всегда нейтральная). Карточка «будни и выходные» при наборе: «выходные съедают дефицит» не показывается (weekendShare = null — и в дашборде), вместо неё — свои тексты pdf.split.gain_more / gain_less. В заменах при наборе saving — прибавка, а не экономия.
* Персона: вместо «съел торт — план спасения» — «не ругает за еду и подсказывает, как довести день до цели, какой бы она ни была».
* Goal.fatsPerKg удалено — не использовалось (жиры всегда 25% калорий).
* Тесты: UserNutritionProfileServiceNormModeTest (низкоуглеводная и веганская нормы), ReportStatsCalculatorTest (при наборе нет доли дефицита), DayReportPromptTest (правила и темы при наборе, темы по целям).

[et-93] — Дневной ИИ-отчёт разнообразнее и точнее
* Отчёты начинались с одной и той же «новости»: температура 0.1 и просьба о «реальной новости», которой у модели нет. Теперь формат вступления (прогноз погоды для желудка, спортивный комментатор, биржевая сводка, гороскоп, голос натуралиста… — 18 штук) и тема совета на завтра (14 штук) выбираются в коде случайно (utils/DayReportPrompt), запрос — с температурой 0.9 (OpenAiProviderProcessor.fetchCreativeResponse, OpenAiChatCompletionRequest.makeCreativeRequest). Остальные запросы к ИИ — по-прежнему 0.1.
* Промпт AI_REQUEST_TODAY_ANALYSIS: вместо жёстких 5 частей с заголовками — вступление и 2–3 абзаца, до 700 символов, одна-две шутки, цифры не пересказываются (их уже показал экран «Сегодня»), вымысел не выдаётся за реальные новости. Совет на завтра — с короткой причиной: зачем и какая разница.
* Итоги дня (съедено / норма / осталось или перебор по КБЖУ) считает код — модель путалась в сложении. Время блюд — местное («08:30 — Овсянка, 250 г: …»), раньше уходило в UTC и сбивало оценку поздних приёмов. В модель идёт дата с днём недели; из профиля — только то, что нужно для совета (без userId и служебных полей). Dish.toStringList удалён.
* Тесты: DayReportPromptTest (итоги, местное время, профиль, ротация вступлений), ReportServiceAiInsightTest — дневной отчёт через творческий запрос.

## 0.0.65 (14.10.2026)
[et-92] — Лимиты ИИ хранятся в БД, а не в памяти процесса
* Раньше счётчики жили в памяти: после деплоя обнулялись (можно было заново потратить суточный лимит), а при нескольких экземплярах бэка у каждого были бы свои — лимит × число экземпляров.
* AiRateLimiter: каждое разрешённое обращение к ИИ — строка в новой таблице calorie_ai_request (миграция 0.0.58). Лимиты за минуту и за сутки — count по ней; параллельные запросы одного пользователя выстраиваются в очередь через pg_advisory_xact_lock, разные пользователи друг друга не ждут. Своя транзакция (REQUIRES_NEW) — обращение засчитывается сразу и не откатывается вместе с вызывающим кодом. Интерфейс (tryAcquire / acquireOrThrow / Decision) не изменился. Обращения хранятся 30 дней (deleteOldRequests раз в сутки) — заодно видно расход ИИ по пользователям.
* CalorieAiInsightService: защита от двойного нажатия и пауза в минуту между обновлениями инсайта — в таблице calorie_ai_insight_refresh (started_at, ai_called_at; одна строка на пользователя и тип). Проверка и отметка начала — один INSERT … ON CONFLICT DO UPDATE … WHERE, из двух параллельных нажатий проходит одно. Генерация, начатая больше 5 минут назад, считается зависшей (перезапуск посреди ответа ИИ) и не мешает новой.
* Тесты: AiRateLimiterTest и CalorieAiInsightServiceTest — на фейковых репозиториях поверх списка/карты; новые — блокировка до подсчёта, отказ не записывается, удаление старше 30 дней, генерация снимает отметку при ошибке ИИ, зависшую можно перезапустить.

## 0.0.64 (13.10.2026)
[et-91] — Картинка тарифов на языке пользователя
* Сообщение со списком тарифов (PaymentPlanListCalorieUpdateHandler) берёт картинку static/images/caloriescreens/price/tarif_<код языка>.png; tarif.png переименована в tarif_ru.png. Нет картинки на языке пользователя — показывается русская (в лог — warn). Новый язык — просто положить tarif_<код>.png.

[et-91] — PDF-отчёты недели и месяца в стиле мини-приложения
* Один шаблон templates/report.html на неделю и месяц (weeklyreport.html удалён): цвета светлой темы zef-fe, карточки со скруглением, маскот Zefir на обложке и в подвале вместо старого calory.png, «стр. N из M». Вёрстка без flex/grid — openhtmltopdf их не умеет.
* Шрифты: Nunito (как в мини-приложении), Noto Emoji — монохромные эмодзи (цветные рендерер не рисует), DejaVu Sans — запасной для стрелок. Лицензии OFL лежат рядом в resources/fonts. Текст SVG-графиков Batik берёт только из @font-face — шаблон грузит Nunito по classpath:/fonts/… (протокол регистрирует ReportService).
* Графики — inline SVG (зависимость openhtmltopdf-svg-support): калории по дням с коридором ±10% и ступенькой смены нормы, вес — взвешивания, сглаженный тренд и прогноз с конусом, кольцо БЖУ, ритм питания по часам с окном питания, вода против нормы. Кольцо рисуется дугами path: stroke-dasharray на окружности Batik в PDF не выводит.
* Метрики считает код, без ИИ (utils/ReportStatsCalculator): средние калории и сравнение с прошлым периодом, дни в коридоре нормы (история норм — по UserNutritionProfileEntry), серия записей, будни против выходных и какую долю дефицита съедают выходные, тренд веса (взвешенная прямая в окне ±7 дней — без запаздывания на краях), темп по наклону взвешиваний, прогноз, реальный расход (средние калории − темп × 7 700) против формулы Миффлина × активность, белок на кг веса, первый/последний приём пищи, приёмы в день, доля калорий после 21:00, топы блюд по частоте и калориям, категории, вода, средняя уверенность распознавания.
* Обложка: период, плашки профиля, главная фраза ИИ и 6 карточек с цифрами; у месяца — календарь соблюдения нормы, у недели — блюда по дням с итогом за день. Таблица по дням — с цветной плашкой Δ.
* ИИ: один JSON-запрос вместо двух-трёх текстовых (промпт AI_REQUEST_REPORT) — получает посчитанные цифры (ReportAiPayloadRecord), возвращает главную фразу, 4 паттерна поведения и 3 замены продуктов (ReportAiResponse). ИИ не ответил — отчёт собирается без этих блоков; нет еды за период — ИИ не вызывается. Старые промпты AI_REQUEST_PREDICTION, AI_REQUEST_PATTERN_ANALYSIS, WEEK_AI_REQUEST, а с ними ReportUtils, AiPatternAnalysisResponse, MacroBalanceDTO, NutritionAnalysisPayloadRecord, ReportContext, ReportResponseRecord удалены.
* Период — последние 7 / 30 дней по таймзоне пользователя, включая сегодня. ReportService.buildWeeklyPdfReportOrNull / buildMonthlyPdfReportOrNull(userId) вместо методов с from/to; ReportType в боте больше не хранит длину периода.
* UserNutritionProfileService.calcFormulaMaintenanceCaloriesOrNull — расход по формуле без поправки на цель (для сравнения с реальным).
* Словарь pdf_ru/en переписан под новые блоки; числа и даты — по языку (1 850 / 1,850, «5 октября» / "Oct 5"), типографский минус.
* GET /calorie/reports/dashboard: новый блок analytics (InsightsAnalyticsDto) для вкладки Insights — календарь нормы по дням, вес с трендом и прогнозом, реальный расход против формулы, привычки (будни/выходные, окно питания, поздние калории, белок на кг). Считает тот же ReportStatsCalculator; данные грузит общий ReportSourceLoader (им же пользуется PDF-отчёт).
* Исправлено в дашборде: точки веса брали дату записи (createdAt), а не взвешивания (entryDate) — вес, внесённый задним числом, вставал не на свой день; блюдо без калорий или БЖУ роняло весь дашборд (NullPointerException).
* Тесты: ReportStatsCalculatorTest, ReportServicePdfTest (неделя и месяц на реалистичных данных, без еды, при ошибке ИИ; -Dreport.preview.dir=<папка> сохраняет PDF и PNG страниц), PdfTextsTest переписан под блоки, InsightsAnalyticsDtoTest (блок analytics дашборда).

## 0.0.63 (13.10.2026)
[et-90] — Лендинг на русском и английском
* Язык лендинга — как у privacy и terms: ?lang=ru|en, иначе первый наш язык из Accept-Language; нет заголовка — ru, нет нашего языка — en (TelegramWebAppController.getPageLanguage, бывший getLegalPageLanguage). Ответ с Vary: Accept-Language. zefir.fit/?lang=en работает и по корню (WebController пересылает с параметрами).
* Словарь i18n/calorie/landing_ru/en (в CalorieTexts.BUNDLES — тест сверяет ключи и подстановки между языками). texts/LandingTexts отдаёт его шаблону картой: ${t['hero.title']} в разметке, T["kcal"] в скрипте (landing.js.*). Тексты страницы — как есть, без ICU: можно HTML, {n} подставляет скрипт.
* Шаблон calorielanding.html — один на все языки: все тексты разметки и демо (блюда, ИИ-саммари, чат бота, калькулятор) из словаря; числа и даты — toLocaleString языка страницы, дни недели на графике — через Intl. <html lang>, og:locale, hreflang ru/en/x-default, переключатель языка в шапке (виден и на телефоне), ссылки на privacy/terms с ?lang=.
* CalorieLandingService.getLandingPage(language): названия и описания тарифов, лимиты («до 100 в сутки» / "up to 100 a day"), срок с правильным склонением (было «2 дней»), цена в рублях — запятая по-русски, точка по-английски. Ключи — i18n/LandingTextKeys.
* BotFeature.displayName (русские названия) убран: лендинг и GET /calorie/profile/limits/all (FeatureLimitDto.displayName) берут feature.<FEATURE> из словаря bot_* на языке страницы / пользователя.
* Канал @zephyr_ai в подвале остался и в английской версии — решение по нему отдельной задачей.
* Тесты: LandingTextsTest (все ключи шаблона есть в обоих словарях), CalorieLandingTemplateTest (шаблон рендерится на обоих языках, в английском нет кириллицы), CalorieLandingServiceTest (английские лимиты и сроки, склонения), TextBundlesConsistencyTest — LandingTextKeys.

## 0.0.62 (13.10.2026)
[et-89] — Выбор языка: в /start, в настройках бота и в миниаппке
* /start: кто ещё не выбирал язык, сначала видит вопрос «На каком языке будем общаться?» — абзац на каждом языке (bot_*: language.choose-prompt) и кнопки 🇷🇺 Русский / 🇬🇧 English; язык Telegram (language_code) — первым. После выбора вопрос превращается в «🇬🇧 English — great, let's go! 🚀», дальше обычное приветствие на выбранном языке (StartLanguageUpdateHandler, колбэк /startlang <код>).
* UTM засчитывается и пробный период создаётся сразу при /start; предложение из калькулятора лендинга и сообщение о пробном периоде — после выбора языка (в памяти StartUpdateHandler, после перезапуска теряются только эти два сообщения).
* ⚙ Настройки → 🌐 Язык (CalorieLanguageSettingsHandler, колбэк langset): список языков, текущий с ✅, «Вернуться к настройкам». На экране настроек — строка «🌐 Язык: 🇷🇺 Русский».
* CalorieLanguageSwitcher — смена языка из настроек, /lang и миниаппки: если язык бота сменился, бот присылает «✅ Язык: … Меню внизу обновлено 👇» с нижней клавиатурой на новом языке.
* /lang открыт всем — показывает тот же список языков. Разработчикам по-прежнему /lang <код> и /lang reset (сбросить выбор — /start снова спросит язык). Ключи dev.lang.current, dev.lang.current-default, dev.lang.changed убраны.
* API: GET /calorie/settings отдаёт language (выбранный код или null); PUT /calorie/settings/language?lang=ru|en — сменить язык (400 на неизвестный).
* AppLanguage: флаг и getLabel() («🇬🇧 English»).
* Тесты: CalorieLanguageSwitcherTest.

## 0.0.61 (13.10.2026)
[et-88] — Тарифы и модуль оплаты на языке пользователя
* Словарь i18n/calorie/plans_ru/en: plan.<code_for_order_id>.title / .description для FREE_TRIAL, CALORIE_SUB_30_XTR, CALORIE_PREMIUM_MONTH, _THREE_MONTH, _NINE_MONTH. Нет ключа — title / description из БД (pricing_plans), миграций нет. Как добавить тариф — ops/pricing-plans.md.
* texts/PlanTexts — название и описание тарифа на языке; CalorieTexts.findOrNull — текст или null без ошибки в лог.
* Модуль оплаты (payment/components/texts): PaymentText — сообщения пользователю с русским текстом по умолчанию; PaymentBotTexts — переводы, реализует бот; PaymentTextResolver — переводы бота или тексты по умолчанию (тестовый платёжный бот остаётся на русском). Через него: счёт в Telegram (название, описание, подпись цены — на языке плательщика), выбор тарифа и способа оплаты, ошибки оплаты, ответ на pre_checkout_query, успешная оплата, отказ в возврате, сообщения планировщика подписок.
* Калорийный бот: texts/PaymentModuleTexts (payment.text.<PaymentText>, payment.provider.<Provider> в bot_*); «Подписка началась» — со строкой подписки как в «Статусе подписки», период в часовом поясе пользователя (было UTC).
* Строка подписки вынесена из SubscriptionStatusCalorieUpdateHandler в texts/SubscriptionTexts (статус, /start, планировщик).
* Исправлено: планировщик и на начало подписки звал sendSubExpiredMessage — калорийный бот после «Действие подписки началось!» присылал «Premium закончился 👀». Теперь начало — обычное сообщение, sendSubExpiredMessage только на окончание.
* Бот: кнопки тарифов в «💳 Подписке», название в «Статусе подписки».
* Миниаппка: GET /calorie/payment/plans отдаёт PricingPlanDto (поля как у PricingPlan, которые читает фронт) вместо сущности; ?lang=ru|en, без него — язык пользователя. POST /calorie/payment/create — тоже ?lang= для счёта. GET /subscription-status: statusMessage — из словаря, а не русская подпись enum.
* Лендинг — тексты тарифов из словаря, пока ru.
* BotTextKeys.buildSubscriptionStatusKey / buildPaymentTextKey / buildPaymentProviderKey — ключи из имён enum.
* Описание в счёте Telegram — только первая строка описания тарифа (PlanTexts.getInvoiceDescription, PaymentBotTexts.getPlanInvoiceDescription): переносы строк счёт не показывает, пункты сливались в одну строку. Полное описание — в списке тарифов, миниаппке, на лендинге.
* «Предыдущее сообщение обрабатывается…» (TelegramBot.notifyAlreadyInProcess) — текст в TelegramBot.getAlreadyInProcessText, калорийный бот переопределяет: common.already-in-process на языке пользователя.
* Не переведено: CommonPaymentFacade.getBalanceSubscriptionString — только тестовый платёжный бот (в калорийном PAYMENT_BALANCE — свой обработчик).
* Тесты: PlanTextsTest (ключи, запасной текст из БД, лимиты счёта Telegram: название ≤ 32, описание ≤ 255), PaymentTextResolverTest, SubscriptionScheduleProcessorTest; TextBundlesConsistencyTest — тексты у всех PaymentText и Payment.Provider.

## 0.0.60 (12.10.2026)
[et-87] — Privacy и terms на двух языках, ссылки бота на zefir.fit
* Страницы calorieprivacy_ru/en и calorieterms_ru/en (вместо calorieprivacy / calorieterms). Язык — ?lang=ru|en, иначе первый наш язык из Accept-Language; нет заголовка — ru, нет нашего языка — en. Переключатель языка и hreflang на страницах; в en — пометка, что при расхождении действует русская версия.
* Тексты обновлены: Zefir = бот + мини-приложение + сайт; какие данные храним (фото и голос — нет, пароль — BCrypt-хеш, IP — только в памяти для лимитов), OpenAI, ЮKassa и Telegram Stars, хостинг; бесплатный план и лимиты, подписка без автопродления, правила использования. Дата — 13 октября 2026.
* /privacy и /terms в боте: короткое сообщение и кнопка-ссылка на страницу на языке пользователя (раньше — весь текст в чат). Счётчик русских строк в коде бота: 28 → 0.
* Ссылки бота — через CalorieSiteLinks на zefir.fit: privacy и terms в /start (в словаре теперь {0} и {1}), инструкция (кнопка в /welcome и знакомстве), UTM-форма. Раньше вели на kuklin.dev/calorie/..., а там DomainUrlFilter отдаёт 404 — кнопки и ссылки не открывались.
* DomainUrlFilter: GET на kuklin.dev/calorie/** перенаправляется на тот же путь на zefir.fit (старые ссылки в чатах и BotFather). Остальные методы — по-прежнему 404.
* Тесты: TelegramWebAppControllerTest (выбор языка), DomainUrlFilterTest.
* HardcodedTextsCountTest → NoHardcodedTextsTest: счётчик дошёл до 0, теперь тест требует, чтобы русского текста в коде бота не было вовсе. Проверяет telegram и texts (остальной caloriebot — Swagger, промпты ИИ, валидация DTO — нет).

[et-87] — Подписка, лимиты, избранное и вода на языке пользователя
* Лимиты (FeatureLimitNotifier): сообщения о лимите функции, название функции — BotFeature.getTextKey() → feature.* (getDisplayName остался для лендинга и API). Лимиты ИИ — те же тексты, что у ошибок API (errors_*: AI_RATE_LIMIT, AI_DAILY_LIMIT, склонения уже там); формулировки чуть другие: «Слишком много запросов к ИИ. Попробуйте через 30 секунд». sendLimitReached / sendAiRateLimited теперь принимают appUserId. Кнопка подписки — подпись из CalorieMenuButtons.
* Избранное: список и листалка, режим удаления, подтверждение «Да / Нет», «Ошибка данных!», сохранено / не сохранено.
* Вода: строка «💧 [шкала] 500 / 2000 мл» → WaterTexts (WaterEntry.getWaterStatusText удалён; неиспользуемый AnalyticsService.getWaterStatusText тоже), кнопка «↩️ Отменить +250 мл», «Закрыть». buildNumericKeyboard воды больше не static.
* Подписка: «Premium закончился», описание тарифов, «Статус подписки», статусы (subscription.status.* по имени UserSubscription.Status — сам enum в общем модуле оплаты, его подписи русские). «Premium закончился» зовёт общий планировщик только с chatId — язык берётся у пользователя, найденного по Telegram ID. Названия тарифов — из БД (pricing_plans.title), пока на одном языке.
* Лог фасада «нет подходящего обработчика» — по-английски.
* Тесты: у каждой функции и статуса подписки есть текст (TextBundlesConsistencyTest), WaterTextsTest.
* Счётчик русских строк в коде: 87 → 28 — остались только privacy и terms.

[et-87] — Пакет texts: недельный отчёт и PDF
* PdfTexts переехал из i18n в texts (это record на один отчёт, от AbstractBotTexts не наследуется); тест — тоже в texts.
* Недельный отчёт собирается в WeekTexts (было — ListWeekUpdateHandler.getWeeklyAnalytics); тест WeekTextsTest, в т. ч. «1 day / 2 days».

[et-87] — Пакет texts: сборка текстов бота отдельно от логики
* CalorieTextsService переименован в CalorieTexts (остался в i18n); тест — CalorieTextsTest. Поля calorieTextsService → calorieTexts.
* Новый пакет caloriebot/texts. AbstractBotTexts — общий родитель: доступ к словарю, getWithUnit («175 см» / «нет данных»), getDurationText («3 ч» / «2 мин» / «90 сек» — раньше две отдельные копии в DishUpdateHandler и настройках).
* NutritionProfileTexts переехал сюда. DishTexts — карточка блюда (было AnalyticsService.getInfo → buildDishCardText), дневник «Сегодня» (getTodayDiaryText → buildTodayDiaryText), «голосовое слишком длинное». WeightTexts — история веса (getWeightHistoryTextList → buildWeightHistoryText; таймзона читается один раз, а не на каждый замер). SettingsTexts — экран настроек и тексты напоминаний: раньше итоги дня и напоминания о еде собирались дважды — в CalorieSettingsUpdateHandler и CalorieRemindersSettingsHandler.
* В AnalyticsService остались подсчёты за сегодня и шкалы в кнопках «Сегодня».
* Тесты: DishTextsTest (бывший AnalyticsServiceTextsTest, + длительность голосового), SettingsTextsTest (русский экран настроек как раньше), NutritionProfileTextsTest — в пакете texts.

[et-87] — Профиль и настройки на языке пользователя
* Профиль питания: экран профиля, «Изменить профиль» / «Заполнить профиль», меню редактирования (подписи действий, «Автопересчёт» / «Без пересчёта», «Вернуться»), выбор пола / активности / цели / диеты, счётчики возраста, роста, веса, нормы калорий и воды с пояснениями, «Сохранить», «Некорректные данные!».
* Текст профиля перенесён из сущности (UserNutritionProfile.toTelegramView удалён; неиспользуемый toTelegramDiffView тоже) в NutritionProfileTexts — язык берётся у владельца профиля. Русский профиль не изменился (NutritionProfileTextsTest), кроме возраста: теперь «21 год», «23 года» вместо «21 лет».
* Пол, активность, цель, диета: русские label убраны из enum, вместо них getTextKey() → profile.sex.* / profile.activity.* / profile.goal.* / profile.diet.* в bot_*. У NormMode подпись не использовалась — убрана. ProfileEditAction: подписи и форматы «Ваш вес: %s кг» → ключи getTextKey / getValueKey / getChooseKey. KeyboardTemplates получает подписи готовыми (labelOf, valueLabel, saveLabel); getTitle() у полей-перечислений больше не нужен — заголовок по getChooseKey.
* Сервис текстов в базовых классах полей (AbstractEnum/Numeric/DecimalProfileEditFieldHandler) — @Autowired-полем, чтобы не менять конструкторы наследников. Удалён неиспользуемый AbstractProfileEditFieldHandler.
* Пересчёт норм: вопросы и строки «было → станет», кнопки. При ошибке валидации пользователю — «Некорректные данные!» вместо текста исключения (он русский и для логов).
* Калькулятор с лендинга: все сообщения, данные с сайта (возраст склоняется), норма на день, кнопки.
* Настройки: экран настроек (UserSettings.toPrettyText удалён → SettingsTexts), кнопки разделов (CalorieSettingsHandler.getLabel → getLabelKey), таймзона, напоминания (итоги дня, напоминания о еде, ВКЛ / ВЫКЛ, «⬅ Назад», «💾 Сохранить»).
* Тест: у каждого значения пола / активности / цели / диеты и каждого действия редактирования есть тексты (TextBundlesConsistencyTest).
* Счётчик русских строк в коде: 201 → 87.

[et-87] — История и аналитика на языке пользователя
* «Сегодня»: дневник питания, кнопки «Перейти к удалению» / «Назад» / «Закрыть», «ОШИБКА»; дата в заголовке на языке пользователя («12 ОКТЯБРЯ 2026» / «12 OCTOBER 2026»). Шкалы в кнопках — подписи из словаря (macro.label.*: «🔥 К» / «🔥 Cal», …).
* Дневник перенесён из сущности (Dish.getDishesString / Dish.getInfo удалены) в AnalyticsService.getTodayDiaryText — сущности не нужно знать язык. Русский дневник не изменился (тест).
* Неделя (ListWeekUpdateHandler): заголовки, строки блюд и дней, итоги, вердикт по белку; в английском «day / days» по числу. Удалены закомментированная старая версия отчёта и неиспользуемый параметр checkMacroBalance.
* Меню аналитики: «Выберите тип аналитики», кнопки отчётов (ключ подписи — в ReportType.buttonKey), «Закрыть», ошибка данных. История веса (AnalyticsService.getWeightHistoryTextList) — из словаря.
* Общие тексты: common.button.back, common.error, common.unit.kcal / gram.
* AnalyticsServiceDishCardTest переименован в AnalyticsServiceTextsTest — теперь проверяет и дневник.
* Счётчик русских строк в коде: 233 → 201.

[et-87] — Фото без подписи: название блюда на языке пользователя
* Без подписи в промпт попадало «null» как текст пользователя, а правило «если текста нет — на языке пользователя» стояло в середине длинного русского промпта — модель называла блюда по-русски даже при английском языке.
* Теперь правило языка собирает DishService: с подписью — «на языке подписи, если не понять — на языке пользователя» (PHOTO_NAME_LANGUAGE_FROM_CAPTION), без подписи — «ТОЛЬКО на языке пользователя, даже у местных блюд» (PHOTO_NAME_LANGUAGE_NO_CAPTION). Правило стоит в описании поля name и ещё раз в конце промпта. Вместо «null» — пустая строка.
* Тест: без подписи в промпте нет «("null")», правило «Подписи нет…» встречается дважды (DishServiceAiResponseTest).

[et-87] — Блюда на языке пользователя
* Карточка блюда (AnalyticsService.getInfo) из словаря: название и +ккал, Б/Ж/У (en — P/F/C), вес и число порций, строка калорий от нормы, «Итого за сегодня». Русская карточка не изменилась (AnalyticsServiceDishCardTest). Числа передаются строками — без разделителей разрядов, как раньше.
* DishKeyboards — кнопки под карточкой на языке пользователя: buildPortionKeyboard, buildFavoritePortionKeyboard («✅ В избранном»), buildNotCountedKeyboard («НЕ УЧИТЫВАЕТСЯ» после удаления). Заменили static-методы DishUpdateHandler.getPortionWeightKeyboard / getPortionKeyboardFavorite и DeleteUpdateHandler.getInlineMessage; две почти одинаковые копии клавиатуры слиты в одну, неиспользуемая getPortionKeyboard удалена. Вызовы — в DishUpdateHandler, CalorieScaleCallbackUpdateHandler, DeleteUpdateHandler, избранном (CalorieFavoriteDishUpdateHandler, CalorieFavoriteDishAddCallbackUpdateHandler) и TodayUpdateHandler.
* Сообщения распознавания: «Это не съедобно!», «сообщение не поддерживается», ошибка голосового, голосовое слишком длинное, фото без еды (засчитано / не засчитано), ошибка провайдера; ошибки изменения порции (Scale) и выбора модели (Choice).
* AiInputValidator.voiceMaxDurationText («2 мин» по-русски) заменён на getVoiceMaxDuration(): текст «2 мин» / «2 min» собирает бот из common.duration.*.
* Удалены неиспользуемые тексты DishUpdateHandler: SUB_MESSAGE, ERROR_LIMIT_MSG, PHOTO_ERROR_MESSAGE (последний был только в закомментированном коде), PORTION_WEIGHT_CMD.
* Счётчик русских строк в коде: 261 → 233.

[et-87] — Онбординг на языке пользователя
* Тексты в bot_ru|en: приветствие /start, знакомство после «Далее» и шаг «Заполни профиль» (StartFlow), FAQ, /menu, «Клавиатура обновлена», /support, реферальная программа и кнопка «Переслать другу», создание UTM-ссылки (админы). Общие подписи кнопок — common.button.close / next / instruction.
* В английском приветствии канал ЗЕФИР оставлен (с пометкой «in Russian»), «(или ссылка на канал)» убрано; что делать с каналом для en — задача в бэклоге. Ссылки на privacy и terms пока на русские страницы.
* /support: Telegram ID передаётся строкой — числом ICU напечатал бы его с разделителями разрядов. Исправлено «включите следующие информацию» → «следующую».
* Счётчик русских строк в коде: 303 → 261.

[et-87] — Кнопки меню на языке пользователя
* CalorieMenuButtons: 9 кнопок главного меню, у каждой ключ подписи в bot_* (button.*) и команда. buildKeyboard(appUserId) — нижняя клавиатура, buildInlineMenu(appUserId) — кнопки под сообщением /menu (подпись переведена, в callbackData прежний текст команды), findCommand(text) — команда по подписи на любом языке.
* Фасад сначала ищет нажатую кнопку через findCommand, дальше — прежняя логика. Command.java и UpdateHandler не менялись.
* Русские подписи = старые тексты команд, сами тексты команд тоже узнаются — клавиатуры, оставшиеся в чатах, работают. Одна подпись у двух разных кнопок — бот не стартует.
* Убраны две копии клавиатуры (KeyboardCalorieUpdateHandler.getCommandKeyboard, StartUpdateHandler.getCommandKeyboard). Клавиатура на языке пользователя в /start, /keyboard, /menu, ответах на блюдо, недельном отчёте и рассылке админа (у каждого получателя своя).
* Тесты: CalorieMenuButtonsTest; HardcodedTextsCountTest — счётчик строк кода с русским текстом в telegram/** (сейчас 303), число может только уменьшаться.

## 0.0.59 (12.10.2026)
[et-86] — PDF-отчёты и напоминания на языке пользователя
* Новый словарь i18n/calorie/pdf_ru|en, ключи — PdfTextKeys. PdfTexts — тексты одного отчёта (язык пользователя выбран один раз): get(key), category(…), форматы дат, localizeTemplate(html).
* Шаблоны templates/weeklyreport.html и report.html: все тексты — {{pdf.…}} (заголовки, подписи, дисклеймеры, «Страница N из M» в подвале), <html lang="{{LANG}}">. Тексты подставляются до данных — {{pdf.…}} в ответе ИИ не подставится. Заодно исправлены «каллорий» и «по категориями».
* ReportUtils: колонки и названия таблиц, заголовки диаграмм, категории — из словаря; даты по языку (ru 05.10.2026 / en Oct 5, 2026; неделя — «Oct 5 – Oct 11» вместо 2026-10-05). Таблица блюд сортирует копию, а не переданный список (с неизменяемым списком падала).
* AiPatternAnalysisResponse.toHtml(texts): заголовки разбора на языке пользователя; текст ИИ экранируется — «<» в ответе ломал разметку PDF.
* Категории блюд: русские названия убраны из Dish.FoodCategory, теперь getTextKey() → dish.category.<CODE> в bot_*. Без категории на диаграмме — «Прочее» / «Other».
* Бот: подпись к PDF, «Готовлю отчёт...» и «Не получилось сформировать отчёт» — из словаря (CalorieReportUpdateHandler). Кнопки меню отчётов — в следующем пункте (бот).
* Напоминание о еде (MealReminderSchedulerProcessor) — из словаря, ключ reminder.meal; по-русски без рода: «Давно не было записей о еде».
* Тесты: у каждой категории есть текст, каждый {{pdf.…}} из шаблонов есть в словаре (TextBundlesConsistencyTest); английский PDF — шаблоны, таблицы, диаграммы, разбор ИИ — без кириллицы и без {{pdf.…}}, текст ИИ экранирован (PdfTextsTest); напоминание на языке пользователя (CalorieRemindersInactiveUsersTest).

[et-86] — ИИ отвечает на языке пользователя
* Отчёт за день в боте, текст ИИ в недельном PDF, прогноз и разбор привычек в месячном PDF — на языке пользователя (CalorieTextsService.languageOf: user_settings.language → язык по умолчанию ru). В промптах строка «Язык ответа: …» (AppLanguage.nativeName); подписи и заголовки разделов ИИ тоже переводит. Сами промпты по-прежнему русские. У всех, кроме разработчиков с /lang, язык ru — ответы прежние.
* Распознавание еды (текст, голос, фото): название блюда — на языке описания или подписи; если их нет или язык не понять — на языке пользователя. Бренды не переводятся. Раньше без подписи к фото название было всегда русским. Название — с заглавной буквы и без веса («гречка 100гр» → «Гречка», 100 г — в weightGrams); объём — только у фасованного («Coca-Cola 0.5L»).
* Отчёт за день: язык ответа и в начале, и в конце задания, названия частей переводятся — раньше модель по русской инструкции писала вперемешку (заголовки по-русски, новость по-английски).
* InsightLanguage убран, вместо него AppLanguage. Инсайты миниаппки: ?lang= как раньше; без параметра или с неизвестным — язык пользователя из настроек (раньше en). Фронт параметр передаёт всегда.
* Убраны перегрузки без языка: ReportService.getAiInsightReport(…, userId), CalorieAiInsightService.refresh(userId, type).
* Аргументы String.format в промптах — по номерам (%1$s), список аргументов — в javadoc каждого промпта.
* Тесты: язык пользователя в промптах дня, недели, месяца, распознавания по тексту и по фото (ReportServiceAiInsightTest, DishServiceAiResponseTest).

[et-86] — Тексты ошибок из словарей, значения ошибок в params
* Ошибка — только код и значения: new ErrorResponseException(ErrorStatus.X, ErrorParams.max(20)). Английских фраз в коде больше нет — ни в throw, ни в ErrorStatus (там остался только HTTP-статус). Поле clientMessage и конструктор с текстом убраны; getMessage() для логов — «AI_DAILY_LIMIT {dailyLimit=100, …}».
* Словари i18n/calorie/errors_ru|en.properties — тексты всех 34 кодов, ключ error.<код> (ErrorStatus.getTextKey()). Склонения по числу: «4 096 символов», «через 1 час 2 минуты».
* ErrorParams — единственное место с именами параметров (MAX, MAX_SIZE_MB, MAX_DURATION_MINUTES, FORMATS, DAILY_LIMIT, RETRY_AFTER_SECONDS, WAIT_HOURS, WAIT_MINUTES) и методы, которые их собирают: max, maxSize, maxSizeAndDuration, formats, retryAfter, dailyLimit. Значения передаются в AiInputValidator, AiRateLimiter, DishService (DISH_DAILY_LIMIT), RequestSizeLimitFilter, AuthRateLimiter.
* API: в ответе ошибки новое поле params ({"max": 4096}) — фронт может показать точный лимит на своём языке. message — текст из errors_en одной строкой (CalorieTextsService.errorForApi, вызывают GlobalExceptionHandler и RequestSizeLimitFilter). Формулировки английских message немного поменялись («per day» вместо «per 24 hours», «1 hour 2 minutes» вместо «1 h 2 min»), у PHOTO_NOT_RECOGNIZED_* и DISH_SAVE_FAILED в начале эмодзи; errorCode прежние.
* CalorieTextsService: error(userId, exception) и error(userId, ErrorStatus) — текст ошибки на языке пользователя; get(…, Map) — именованные подстановки.
* Бот: «уже в сохранённых», «блюдо не найдено» (CalorieFavoriteDishAddCallbackUpdateHandler) и «не получилось сохранить блюдо» (DishUpdateHandler) — из словаря; по-русски тексты прежние.
* Убраны помощники английских фраз: formatWait (AiRateLimiter, AuthRateLimiter), formatSize, formatDuration (AiInputValidator), tooLargeMessage (RequestSizeLimitFilter).
* Тесты: у каждого ErrorStatus есть текст; в errors_* только подстановки из ErrorParams и все они используются; настоящие ошибки валидатора и фильтра переводятся без «{…}»; message для API — английский в одну строку. Подстановки в шаблонах ищет ICU (MessagePattern), а не регулярка. Тесты валидатора и лимитеров проверяют params вместо английских фраз.

[et-86] — Основа для нескольких языков (выбор языка пользователям пока не открыт)
* Язык пользователя — user_settings.language (миграция 0.0.57, changeset 60): код ru / en, NULL — не выбирал, действует язык по умолчанию.
* AppLanguage (RU, EN) — список языков: код, Locale, название на самом языке. Новый язык — строка в enum + словари.
* CalorieTextsService — тексты на языке пользователя: get(userId, KEY, args) / get(language, KEY, args). Язык: выбранный в настройках → calorie.i18n.default-language (ru). Нет ключа в словаре языка — из словаря по умолчанию, нет и там — сам ключ и ошибка в лог. Шаблоны — ICU MessageFormat (склонения по числу; зависимость icu4j). Свой MessageSource, не общий бин помидор-бота.
* Ключи — только константами (BotTextKeys), словари i18n/calorie/bot_ru|en.properties.
* /lang — только для разработчиков (calorie.i18n.dev-telegram-ids, CALORIE_I18N_DEV_IDS): /lang — текущий язык, /lang en — переключить, /lang reset — сбросить. Остальным бот на команду не отвечает.
* Конфиг calorie.i18n: default-language: ru, dev-telegram-ids.
* Тесты: во всех языках одинаковые ключи и подстановки, шаблоны разбираются ICU, у каждой константы ключа есть текст; выбор языка, запасной язык, склонения (CalorieTextsServiceTest, TextBundlesConsistencyTest).

## 0.0.58 (09.10.2026)
[et-84] — Отчёты и напоминания только активным пользователям
* Вечерний отчёт (DailySummarySchedulerProcessor) — только если за день отчёта записано хотя бы одно блюдо. Раньше уходил всем, кто не заблокировал бота, с вызовом ИИ даже на пустой день: 08.10 — 98 отчётов в 21:00 МСК при десятке остальных обращений к ИИ за сутки. Пустой день отмечается обработанным (dailyLastReminder), чтобы блюдо в 23:40 не дало «вечерний» отчёт в полночь.
* Напоминание о еде (MealReminderSchedulerProcessor): не шлётся, если блюдо записано за последний интервал (раньше «Ты давно не ел» приходило и сразу после еды — интервал считался только от прошлого напоминания), и тем, кто не записывал еду 7 дней.
* DishService.getLastDishTimeOrNull / DishRepository.findLastCreatedByUserId — время последнего блюда одним запросом.
* Тест: CalorieRemindersInactiveUsersTest.

## 0.0.57 (09.10.2026)
[et-83] — ИИ-инсайты на языке интерфейса миниаппки (под фронт et-12)
* POST /calorie/reports/insights/{type}/refresh?lang=ru|en — ИИ пишет инсайт на этом языке (раньше всегда English, константа INSIGHT_LANGUAGE убрана). Нет параметра или неизвестный язык — en.
* InsightLanguage (EN, RU): код для фронта/БД и название языка для промпта. Новый язык интерфейса — строка в enum.
* Миграция 0.0.55, changeset 58: calorie_ai_insight.language (VARCHAR(8)), NULL — старые инсайты на английском. AiInsightDto.language — фронт помечает инсайт на другом языке устаревшим.
* Старые сигнатуры ReportService.getAiInsightReport(…) и CalorieAiInsightService.refresh(…) без языка — английский. Тесты: язык доходит до ИИ и сохраняется, разбор кода языка.

## 0.0.56 (07.10.2026)
[et-82] — Голос: расшифровка gpt-4o-mini-transcribe с подсказкой про еду; вечерний отчёт выключается флагом
* Fix: короткие голосовые («кофе», «кофе, банан») whisper-1 расшифровывал не на том языке — «Question. Question.», «Curte a sua banana.», японский, украинский; ИИ не находил еду. Язык Whisper угадывал сам, подсказки не было.
* Расшифровка для всех ботов — gpt-4o-mini-transcribe вместо whisper-1 (OpenAiProviderProcessor.TRANSCRIPTION_MODEL): точнее на коротких фразах и с акцентом, дешевле.
* Подсказка про еду (DishCalorieBotPrompts.AI_VOICE_TRANSCRIPTION_PROMPT, примеры на русском и английском, язык не задаёт) — только калорийный бот: голос из миниаппки (/dishes/voice) и голосовые в боте. Новые перегрузки fetchAudioResponse(…, prompt, …) и TelegramService.convertVoiceToTextOrNull(…, prompt); без prompt — как раньше, другие боты (календарь) не затронуты.
* Вечерний отчёт за день (DailySummarySchedulerProcessor) выключается флагом calorie.daily-summary.enabled / CALORIE_DAILY_SUMMARY_ENABLED (по умолчанию true — на проде без изменений). Локально — false, иначе каждый вечер ИИ-отчёт уходит всем пользователям локальной базы.

[et-82] — Сбой сохранения блюд больше не выдаётся за «на фото нет еды»
* Fix: DishService.getDishListByAiResponseOrNull ловил любые исключения, включая ошибку saveDishes (БД), и возвращал null. Для фото FeatureAccessAspect считал это пустым ответом ИИ: первый раз за день прощал, дальше списывал попытку, пользователь видел «не удалось найти еду», в логах — ничего.
* Теперь null — только «ИИ не нашёл еду / ответ не разобрать» (toDishesOrNull: битый JSON, кривые данные, isDish=false). Сбой сохранения логируется и бросает 503 DISH_SAVE_FAILED — аспект возвращает попытку, API отвечает «не удалось сохранить, попытка не засчитана».
* Бот (DishUpdateHandler): на DISH_SAVE_FAILED — «Не получилось сохранить блюдо, попытка не засчитана» вместо «Это не съедобно!». Касается фото, текста и голоса.
* Если ИИ вернул только не-блюда, saveDishes больше не вызывается (раньше сохранялся пустой список и сдвигалось время последнего напоминания о еде).
* Юнит-тест DishServiceAiResponseTest.

## 0.0.55 (07.10.2026)
[et-81] — Оплата звёздами из миниаппки
* Fix: POST /calorie/payment/create выставлял счёт через CreateInvoiceLinkWithTelegramSubscription — для любого тарифа подпись «Подписка 30 дней» и задуманный период автосписания 30 дней (тариф на 90 дней списывал бы цену каждые 30). Теперь разовый счёт, как в боте (SendInvoiceBuilder): TelegramBot.buildOneTimeInvoiceLink, подпись «Оплата», сумма — Payment.starsAmount.
* /payment/create только для аккаунтов с Telegram (identity TELEGRAM или профиль в боте) — иначе 403 PAYMENT_TELEGRAM_REQUIRED. Счёт подтверждает бот по Telegram-аккаунту плательщика; аккаунт с одним email оплатить не смог бы, а звёзды списались бы не тому.
* /payment/create принимает только тарифы калорийного бота, AVAILABLE, в звёздах — иначе 400 PRICING_PLAN_NOT_AVAILABLE (раньше можно было выставить счёт по любому planId, в том числе чужого бота или отключённому).
* UserAuthIdentityService.hasTelegram.
* Решено: оплаты только разовые. Код подписки Telegram с автосписанием (CreateInvoiceLinkWithTelegramSubscription, buildCreateInvoiceLink, CommonPaymentFacade, PaymentService.processTelegramSubs, TELEGRAM_SUBSCRIPTION_URL) помечен ⚠️-комментариями: период только 30 дней, поле subscriptionPeriod не доходит до Telegram в telegrambots 6.9, продление вживую не проверено.
* Юнит-тест CaloriePaymentServiceTest.

## 0.0.54 (07.10.2026)
[et-79] — Лендинг: «Вести дневник с этой нормой» заполняет профиль в боте
* Кнопка калькулятора на лендинге ведёт в бота с данными формы: ?start=p_<пол>_<возраст>_<рост>_<вес>_<активность>_<цель>[_<utm>] (например p_F_28_168_65_M_L_partner_ab12cd34). Telegram пропускает в start до 64 символов [A-Za-z0-9_-] — коды однобуквенные, UTM-код лендинга (calorie.landing.start-code) дописывается в хвост, если влезает. Без JS кнопка ведёт просто в бота.
* CalculatorStartParam — разбор параметра /start: без префикса p_ — весь параметр UTM-код, как раньше; всё после седьмой части — UTM-код (может содержать «_»). Значения проверяются на границы UserNutritionProfile; битые данные отбрасываются, UTM из хвоста всё равно засчитывается.
* StartUpdateHandler: processUtm заменён на processStartParam — UTM-клик + данные калькулятора. Порядок сообщений: приветствие → профиль из калькулятора → пробный период.
* CalculatorProfileUpdateHandler: пустой профиль — заполняется сразу, бот показывает норму, БЖУ и воду; совпадает с калькулятором — просто норма; отличается — «Обновить профиль этими данными?» с нормой с сайта и текущей (своя норма калорий — предупреждение, что заменится расчётной), кнопки «✅ Обновить» / «Оставить как есть» (/calcapply p_… | skip, Command.CALORIE_PROFILE_FROM_CALCULATOR).
* UserNutritionProfileService.applyCalculator: параметры из калькулятора, normMode AUTO, профиль COMPLETED, пересчёт нормы; новый вес — запись в журнал веса. Режим воды не трогается.
* Юнит-тесты CalculatorStartParamTest, UserNutritionProfileServiceWeightTest (applyCalculator).

[et-79] — Онбординг бота
* Fix: «Далее» под приветствием заменял его текстом онбординга без кнопок (пропадали ссылки на политику и соглашение) и отправлял тот же текст ещё раз — два одинаковых сообщения. Теперь у приветствия снимаются только кнопки, онбординг — один раз.
* «Шаг 1. Заполни профиль» — отдельным сообщением и только если профиль не заполнен (пришедшим с лендинга с данными калькулятора не показывается). Раньше текст «нажми кнопку» был всегда, а кнопки при заполненном профиле не было.
* Кнопка «Заполнить профиль» сразу запускает анкету (/profiledialogue), а не экран «Мой профиль» с ещё одной такой же кнопкой. Анкета редактирует сообщение «Шаг 1» — инструкция выше остаётся.
* Fix: /menu по кнопке перезаписывал сообщение с кнопкой его же текстом без форматирования (пропадали жирный и ссылки, «<» в тексте ломал отправку) — теперь снимаются только кнопки.

[et-79] — Лендинг: карточки тарифов
* Описание тарифа из БД (pricing_plans.description) — пунктами по строкам: эмодзи слева, текст рядом, по левому краю (CalorieLandingService.toPoints, PlanCard.points вместо description). Раньше HTML склеивал строки, смайлики и текст съезжали. Маркеры «-», «•» в начале строки отбрасываются, строка без эмодзи — просто текст.
* Бесплатная карточка — тоже пунктами (📸 фото-разборы и ИИ-разбор дня, 📒 дневник, вода и вес).
* Юнит-тест CalorieLandingServiceTest (toPoints).

## 0.0.53 (06.10.2026)
[et-78] — Избранное: быстрый набор в миниаппке
* Блюдо из избранного можно закрепить в быстром наборе меню «+» миниаппки — до 4 (UserFavoriteDish.MAX_QUICK_ADD). Свободные места миниаппка добивает последними использованными.
* Миграция 0.0.54, changeset 57: колонка user_favorite_dishes.quick_add_position (1..4, NULL — не закреплено).
* PUT /calorie/favorites/{id}/quick-add?pinned=true|false — закрепить (встаёт последним) или открепить (остальные сдвигаются без дыр). Пятое — 409 QUICK_ADD_FULL, чужое/несуществующее — 404 FAVORITE_DISH_NOT_FOUND. Ответ — весь список избранного в новом порядке.
* GET /calorie/favorites: сначала закреплённые по месту, потом остальные по последнему использованию (как раньше). DTO отдаёт quickAddPosition.
* Юнит-тест UserFavoriteDishServiceQuickAddTest.

[et-78] — Вес блюда от ИИ, длинные названия, вес и порции при ручном вводе
* Fix: вес блюда от ИИ терялся — промпт просит поле weightGrams, а DishDto ждал weight; подставлялась 1 г. Теперь @JsonAlias("weightGrams"), а если ИИ прислал только вес порции — общий вес = portionWeight × portions (DishDto.checkValuesNotNull).
* Название блюда при ручном вводе — до 200 символов (было 100): ИИ называет блюда подробно, до ~160 символов, и такое название нельзя было сохранить после правки.
* POST /calorie/dishes (ручной ввод): необязательные weight (1–5000 г) и portions (1–20); вес порции считается из них. Без них — по-прежнему 1.

## 0.0.52 (06.10.2026)
[et-77] — Вода: отмена отметки и удаление из истории
* DELETE /calorie/water/last — отменить последнюю отметку за сегодня (по таймзоне пользователя), ответ — итог за сегодня. Вчерашние отметки так не удалить: они уже в итогах дня, их удаляют из истории. Если сегодня отметок нет — ничего не удаляется.
* DELETE /calorie/water/{id} — удалить отметку из истории (только свою).
* WaterEntryService: removeLastEntry (не использовался и удалил бы последнюю отметку даже со вчера) заменён на removeLastTodayEntryOrNull; getLastTodayEntryOrNull, deleteEntry. WaterEntryRepository: findTopByUserIdAndEntryDateOrderByCreatedAtDescIdDesc, deleteByIdAndUserId.
* Бот, экран воды: кнопка «↩️ Отменить +250 мл» — убирает последнюю отметку за сегодня, на кнопке видно, какую. Кнопки −500/−100 показывались, даже если итог уходил в минус (проверка сравнивала не то значение) — теперь только если итог останется ≥ 0.

[et-77] — Норма калорий: по формуле или своя
* Режим нормы в профиле — UserNutritionProfile.normMode (миграция 0.0.53, колонка norm_mode, по умолчанию AUTO). AUTO — калории по формуле, пересчёт при любой правке профиля и новом весе. MANUAL — калории задал пользователь, правка веса/активности/цели их не меняет.
* Миграция 0.0.53, changeset 55: у существующих профилей с посчитанной нормой — MANUAL, чтобы их норма не начала вдруг меняться от веса. Профили без нормы и новые — AUTO.
* Своя норма калорий — любое целое ≥ 0 (CALORIES_NORM_MIN = 0, MAX = Integer.MAX_VALUE); отрицательная — 400. Углеводы не уходят в минус, если белок от веса больше всей нормы.
* В MANUAL БЖУ считаются от ручных калорий по тем же правилам: белок от веса × цель, жиры 25%, углеводы — остаток; без веса/цели — белки 30% калорий. Вода от режима калорий не зависит (см. «Норма воды» ниже). Раньше ручная норма в боте оставляла БЖУ от старой нормы, а любая правка профиля молча затирала её формулой.
* recalcTargets разделён: calcFormulaCalories (формула) + расчёт БЖУ/воды от калорий. calcFormulaCaloriesOrNull — подсказка «по формуле» для ручного режима. checkTargetCalculateParams учитывает режим (MANUAL — достаточно нормы калорий).
* API: PUT /calorie/profile принимает normMode. MANUAL + caloriesNormPerDay — своя норма (отрицательная — 400 USER_NUTRITION_PROFILE_VALIDATION_EXCEPTION, InvalidCaloriesNormException); MANUAL без калорий — текущее число становится ручным; AUTO — пересчёт по формуле, присланные калории игнорируются (как раньше). GET отдаёт normMode.
* Бот: кнопка «Норма калорий» включает ручной режим и пересчитывает БЖУ от нового числа; в окне ввода — «по формуле: N ккал» и пояснение. В профиле у калорий пометка «✍️ вручную» и строка о режиме.
* Бот: вместо «Пересчитать нормы» — пара кнопок «Автопересчёт» / «Без пересчёта», текущий режим отмечен ✅ (CalorieNutritionProfileRecalculate, /recalculate AUTO | AUTO_YES | MANUAL). Включение автопересчёта при своей норме сначала спрашивает в том же сообщении: «КБЖУ будут пересчитаны по формуле», было → станет по калориям и БЖУ, «Да, пересчитать» / «Нет»; после ответа возвращается сообщение редактирования профиля. «Без пересчёта» — без вопроса, числа не меняются (switchToManualNorm). Старые сообщения с «/recalculate» без действия — как «Автопересчёт».
* Бот: кнопки шагов −500/−100 в числовых полях профиля показывались, даже если шаг уводил ниже минимума (KeyboardTemplates.buildNumericKeyboard сравнивал не то значение); сравнение в long — без переполнения у границ int.
* Бот: правка возраста и роста снова пересчитывает норму (пересчёт в AbstractNumericProfileEditFieldHandler был закомментирован — иначе «Норма калорий» затирала бы сама себя). Своя норма калорий и воды при пересчёте сохраняется — по режиму.
* Юнит-тест UserNutritionProfileServiceNormModeTest.

[et-77] — Норма воды: по формуле или своя
* Режим воды — UserNutritionProfile.waterMode, отдельно от normMode: можно свои калории и воду по весу, и наоборот. AUTO — вода = вес × мл/кг для активности (30/33/35), пересчитывается с профилем; MANUAL — своё число, пересчёт его не трогает. Раньше своя вода жила до первой правки веса/активности/цели или «Автопересчёта».
* Миграция 0.0.53, changeset 56: колонка water_mode (по умолчанию AUTO). MANUAL — тем, у кого вода не совпадает с формулой (а без веса/активности — с 2000 мл по умолчанию): значит, правили руками.
* Своя норма воды — любое целое ≥ 0 (WATER_NORM_MIN/MAX), отрицательная — 400 (InvalidWaterNormException).
* UserNutritionProfileService: calcFormulaWaterOrNull — формула воды (и для recalcTargets, и как подсказка); switchToAutoWater — вода по формуле, даже если для калорий профиль ещё не заполнен (нужны только вес и активность). updateWaterNorms/updateWaterTarget ставят MANUAL, updateCaloriesNorms — normMode MANUAL, чтобы следующий пересчёт не затёр их.
* API: PUT /calorie/profile принимает waterMode. MANUAL + waterTargetMlPerDay — своя вода; AUTO — присланная вода игнорируется, если есть вес и активность. GET отдаёт waterMode.
* Бот, экран «Норма воды»: сохранение включает свою воду; в тексте «(вручную) / (по формуле)», «По формуле: N мл» и пояснение. При своей воде под счётчиком кнопка «↺ По формуле» → то же сообщение спрашивает «Вернуть норму воды по формуле?» с «было → станет», «Да, по формуле» / «Нет» (/recalculate WATER_AUTO | WATER_AUTO_YES). «Да» — сообщение редактирования профиля, «Нет» — обратно на экран воды. В профиле у воды пометка «✍️ вручную».
* AbstractNumericProfileEditFieldHandler: вместо recalculatesNorm() — хук extraRow(profile) для доп. кнопок под счётчиком; пересчёт после сохранения поля — всегда (своя вода теперь защищена режимом).

[et-77] — Журнал веса и вес в профиле синхронизированы
* Журнал веса — источник правды, вес в профиле = последнее взвешивание. Раньше PUT /weight писал только в журнал: вес в профиле и норма КБЖУ/воды оставались старыми.
* PUT /calorie/weight — UserNutritionProfileService.logWeight: запись в журнал + текущий вес профиля + пересчёт нормы (если профиль заполнен; иначе вес просто сохраняется). Недопустимый вес (вне UserNutritionProfile.WEIGHT_MIN…MAX) — 400 USER_NUTRITION_PROFILE_VALIDATION_EXCEPTION, в журнал не пишется.
* DELETE /calorie/weight/{id} — UserNutritionProfileService.deleteWeightEntry: если удалили последнее взвешивание, вес профиля откатывается к предыдущему и норма пересчитывается. Пустой журнал профиль не трогает.
* PUT /calorie/profile с новым весом добавляет запись в журнал (как правка веса в профиле бота). Тот же вес или без веса — запись не добавляется.
* Бот: правка веса в профиле уже писала в журнал и пересчитывала норму (CurrentWeightProfileEditFieldHandler) — без изменений.
* WeightEntryRepository.findFirstByUserIdOrderByEntryDateDescCreatedAtDescIdDesc — последнее взвешивание.
* Юнит-тест UserNutritionProfileServiceWeightTest.

## 0.0.51 (05.10.2026)
[et-76] — Лендинг zefir.fit
* GET /calorie — лендинг (шаблон calorielanding.html) в стиле мини-аппа (токены и компоненты zef-fe, маскот-зефирка): живой «телефон» с кольцом калорий по приёмам пищи, демо распознавания на примерах, калькулятор нормы (та же формула, что UserNutritionProfileService.recalcTargets), бенто с компонентами мини-аппа, копия чата бота с рабочими кнопками порций, тарифы, FAQ. Без скриншотов и внешних скриптов, светлая и тёмная тема.
* Статика лендинга — static/calorie/landing/ (на zefir.fit DomainUrlFilter не пускает /images/**), путь в permitAll. На zefir.fit он же открывается по корню: WebController отдаёт forward:/calorie по Host, на kuklin.dev в корне по-прежнему личная страница. DomainUrlFilter пускает «/» на zefir.fit, /calorie — в permitAll.
* Тарифы и лимиты — из БД при рендере (CalorieLandingService): подписки в статусе AVAILABLE из pricing_plans, лимиты FREE и первого платного плана из plan_features, лимиты ИИ в сутки — из calorie.ai-rate-limit. Цены в Stars и рублях, выгода — к самому короткому плану той же валюты.
* Кнопки ведут на t.me/calorydairy_bot; если задан calorie.landing.start-code (CALORIE_LANDING_START_CODE) — с ?start=<код> для UTM-статистики (ссылку создать в /calorie/utm-form).
* Закрытый доступ: если задан calorie.landing.access-key (CALORIE_LANDING_ACCESS_KEY), лендинг открывается только по ссылке ?key=<значение> (https://zefir.fit/?key=...), дальше 30 дней по httpOnly-cookie zefir_landing; без ключа — 404, пока закрыт — X-Robots-Tag: noindex. Пусто — лендинг открыт всем.
* Добавлен юнит-тест CalorieLandingServiceTest.

## 0.0.50 (05.10.2026)
[et-75] — Вызовы ИИ вне транзакций
* Транзакция больше не открыта, пока ждём ответ ИИ (10–30 с, таймаут Feign — до 120 с): она держала соединение с БД, а квоты (REQUIRES_NEW) брали второе — 10 параллельных фото / отчётов могли выбрать пул Hikari и подвесить все запросы к БД.
* DishService: с processPhotoAndGetListDto, getDishDtoByPhoto, getDishDtoByDescriptionOrNull, getDishByDescriptionOrNull снят @Transactional; блюда после ответа ИИ сохраняет короткий @Transactional saveDishes. CalorieReportUpdateHandler: снят @Transactional с класса (транзакция шла на ИИ, рендер PDF и отправку в Telegram). Pomidoro TaskService.generateSubtasks* — то же.
* MetricsAiLogService.incrementForProvider: атомарный upsert (INSERT ... ON CONFLICT (date) DO UPDATE ... + 1) в REQUIRES_NEW. Раньше — чтение-изменение-запись в транзакции вызывающего: инкременты терялись, а в месячном отчёте блокировка общей строки за день держалась до конца отчёта и тормозила ИИ во всех ботах. getTodayLog больше не создаёт строку.
* spring.jpa.open-in-view: false — HTTP-запрос не держит соединение с БД, пока ждёт ИИ.

[et-75] — Инсайты и блюда без ИИ: потолки
* В промпт инсайтов уходят не больше 1000 последних блюд за период (calorie.ai-input.insight-max-dishes, ~50 токенов на блюдо): ручными блюдами промпт больше не раздуть. Блюда без времени отбрасываются первыми, порядок для ИИ — по времени, как раньше.
* Суточный лимит на блюда без ИИ — 1000 за последние 24 часа (calorie.dish-limits.per-day, DishLimitsProperties); считаются все блюда пользователя. API: POST /calorie/dishes и добавление из избранного — 429 DISH_DAILY_LIMIT; бот (избранное) — «Не удалось добавить блюдо». DishRepository.countByUserIdAndCreatedAfter.
* Отдельную паузу на пользователя для инсайтов не вводили: их и так ограничивает AiRateLimiter (10 в минуту, 100 в сутки), а пауза мешала бы переключать Week / Month.

[et-75] — Вход на сайт: только Telegram, лимиты на /auth/*
* Регистрация и вход по email + паролю выключены флагом auth.email-password.enabled (AUTH_EMAIL_PASSWORD_ENABLED, по умолчанию false): без подтверждения email аккаунты можно плодить скриптом, а лимиты на ИИ — пользовательские. /auth/register и /auth/login отвечают 403 EMAIL_AUTH_DISABLED. Код не удалён — включается одной переменной окружения. Подтверждение email — в бэклоге.
* AuthRateLimiter — лимиты по IP (application.yaml, auth.rate-limit): регистрация 5 в час, вход по паролю 20 за 10 минут, вход через Telegram 20 за 10 минут. Неверные пароли на один email — 10 за 15 минут с любых IP (несуществующий email считается так же, чтобы не раскрывать, есть ли он); удачный вход обнуляет счётчик. При превышении — 429 AUTH_RATE_LIMIT, в message — через сколько повторить. Окна скользящие, счётчики в памяти.
* ClientIpResolver: IP клиента из X-Real-IP (Railway перезаписывает его настоящим IP), если там адрес инфраструктуры — первый внешний из X-Forwarded-For. Заголовкам верим, только если запрос пришёл от прокси (100.x — edge Railway, а также локальные / внутренние адреса). Глобальный server.forward-headers-strategy не включали — он меняет и схему / хост запроса (DomainUrlFilter, редиректы).
* Добавлены юнит-тесты AuthRateLimiterTest, ClientIpResolverTest, AuthServiceTest.

[et-75] — Квоты фич: атомарное списание и «бесплатная промашка» для фото
* FeatureAccessAspect списывает попытку до вызова метода, а не после: CalorieAccessService.tryConsume → UPDATE ... SET used_count = used_count + 1 WHERE used_count < limit (UserFeatureUsageRepository.tryIncrementUsage). Раньше проверка (hasAccess) и списание шли раздельно, и пачка параллельных запросов проходила сверх лимита. Списание — в отдельной транзакции (REQUIRES_NEW): фиксируется сразу и не держит блокировку строки на время вызова ИИ. hasAccess удалён.
* Попытка возвращается (refundUsage), если метод бросил исключение или вернул пустой результат — для отчётов (REPORT_DAY, REPORT_PDF_WEEK, REPORT_PDF_MONTH) и избранного всё как раньше: не получил результат — не списали.
* Фото (DISH_AI_VISION, @RequiresFeature(forgiveEmptyOncePerDay = true)): пустой ответ ИИ — это «на фото нет еды», токены потрачены. Раньше такие фото квоту не тратили — мусорными фото её можно было обходить бесконечно. Теперь первый такой раз за день попытку возвращаем и предупреждаем, следующие — списываем. Технические ошибки (OpenAI недоступен) — попытку возвращаем всегда. Безлимитный тариф не затронут: счётчик не ведётся, предупреждений нет.
* Миграция 0.0.52.sql — колонка user_feature_usage.last_grace_local_date (день в таймзоне пользователя, когда промашку уже простили). Отметка ставится атомарно — из параллельных мусорных фото прощается только одно.
* AccessResult.emptyResultCharge (NONE / FORGIVEN / CHARGED) — что стало с попыткой при пустом результате.
* API POST /calorie/dishes/photo: вместо пустого списка — 422 PHOTO_NOT_RECOGNIZED_NOT_COUNTED или PHOTO_NOT_RECOGNIZED_COUNTED (на безлимите — пустой список, как раньше). Бот: сообщение «не удалось найти еду на фото» с пометкой, засчитана ли попытка; заодно при ошибке скачивания фото больше не приходит второе сообщение «Это не съедобно!».
* UserFeatureUsageService.decrementUsage (удаление из избранного) — атомарный UPDATE вместо чтения-изменения-записи.
* Добавлены юнит-тесты FeatureAccessAspectTest, CalorieAccessServiceTest.

[et-75] — Защита ИИ-токенов: лимиты размера и формата ввода
* Все лимиты — в одном месте: application.yaml, блок calorie.ai-input (AiInputLimitsProperties). Текст 4096 символов (как сообщение Telegram), подпись к фото 1024, фото 5 МБ, голос 3 МБ (≈2 мин), голос в боте ≤ 2 мин, тело любого запроса 8 МБ.
* AiInputValidator проверяет ввод до вызова ИИ: POST /calorie/dishes/text, /photo, /voice. Формат фото определяется по содержимому (jpeg, png, webp, gif), а не захардкожен как image/jpeg; HEIC отклоняется. Формат голоса — белый список (ogg, webm, mp4, m4a, mp3, wav), принимается и расширение, и MIME (audio/webm;codecs=opus).
* Голос из API теперь уходит в Whisper с реальным форматом (раньше всегда audio.ogg — webm/mp4 могли не распознаться). Новая перегрузка OpenAiProviderProcessor.fetchAudioResponse с fileName и contentType.
* Бот: голосовое длиннее лимита отклоняется до скачивания и вызова ИИ — с сообщением пользователю.
* RequestSizeLimitFilter: 413 по Content-Length сразу; тело без Content-Length (chunked) обрывается при чтении. Стоит после CorsFilter — ответ приходит с CORS-заголовками.
* AiRateLimiter — сколько раз пользователь может обращаться к ИИ: не больше 10 за 60 секунд и 100 за 24 часа (300 с подпиской). Настройки — application.yaml, calorie.ai-rate-limit. Окна скользящие, считаются попытки (неудачный вызов ИИ тоже). Одно действие — одно обращение: голос (расшифровка + анализ) считается за одно. Подписка проверяется в БД только после 100-го обращения. Счётчики в памяти (один экземпляр бэка), раз в час неактивные пользователи удаляются.
* Где считается: API — /calorie/dishes/text, /photo, /voice (после проверки ввода), POST /calorie/reports/insights/{type}/refresh; бот — текст, фото, голос (DishUpdateHandler), отчёты день / неделя / месяц (CalorieReportUpdateHandler). Ежедневная сводка от планировщика не считается.
* API при превышении — 429 AI_RATE_LIMIT (минутный) или AI_DAILY_LIMIT (суточный), в message — через сколько повторить. Бот — сообщение через FeatureLimitNotifier.sendAiRateLimited; при суточном лимите без подписки — кнопка подписки.
* Новые ErrorStatus: TEXT_TOO_LONG, PHOTO_COMMENT_TOO_LONG (400), IMAGE_TOO_LARGE, AUDIO_TOO_LARGE, REQUEST_TOO_LARGE (413), UNSUPPORTED_IMAGE_FORMAT, UNSUPPORTED_AUDIO_FORMAT (415), INVALID_FILE (400). В message — конкретный лимит (ErrorResponseException.clientMessage).

## 0.0.49 (02.10.2026)
[et-74] — ИИ-инсайты для страницы Insights: саммари и шаблоны поведения
* Добавлены эндпоинты: GET /calorie/reports/insights — последние инсайты всех типов одним запросом; GET /calorie/reports/insights/{type} — один инсайт (204, если ещё не генерировался); POST /calorie/reports/insights/{type}/refresh — сгенерировать заново через ИИ (10–30 с). GET ИИ не вызывает.
* Типы (AiInsightType): WEEKLY_SUMMARY, MONTHLY_SUMMARY, PATTERNS_WEEK, PATTERNS_MONTH — саммари и шаблоны поведения за последние 7 / 30 дней в таймзоне пользователя. Ответ (AiInsightDto) содержит период, время генерации, флаг stale (недельный устаревает со следующего дня, месячный — через 7 дней) и payload — JSON-ответ ИИ объектом.
* Миграция 0.0.51.sql — таблица calorie_ai_insight (payload в jsonb), одна запись на пользователя и тип (уникальный индекс): при обновлении запись перезаписывается.
* Новые промпты AI_REQUEST_INSIGHT_SUMMARY и AI_REQUEST_INSIGHT_PATTERNS: строгий JSON с эмодзи у каждого пункта, у шаблонов — sentiment (positive / neutral / negative). Язык ответа — English (интерфейс сайта и миниаппки).
* В ИИ уходит компактный InsightPayloadRecord: профиль и цели КБЖУ, блюда только с нужными полями и временем приёма пищи уже в таймзоне пользователя, последние 20 взвешиваний (для прогноза веса). Служебные поля сущностей (id, userId, aiConfidence) не отправляются.
* JSON-режим OpenAI: OpenAiChatCompletionRequest.makeJsonRequest (response_format: json_object) и OpenAiProviderProcessor.fetchJsonResponse. Используется только инсайтами, остальные запросы к ИИ не изменились.
* Ограничения обновления: не чаще раза в минуту на тип (учитываются и неудачные вызовы ИИ), параллельная генерация того же типа отклоняется. Если еду записывали меньше чем в 3 разных днях — ИИ не вызывается. Новые ErrorStatus: AI_INSIGHT_TOO_FREQUENT (429), AI_INSIGHT_NOT_ENOUGH_DATA (422), AI_INSIGHT_FAILED (503).
* Функция пока бесплатная — без @RequiresFeature.
* ReportService: данные отчёта (блюда, цели, вес, профиль, настройки) загружаются из БД один раз на отчёт — раньше месячный PDF грузил блюда и вес по 3 раза, настройки 4 раза. Удалён неиспользуемый buildWeeklyTable, ObjectMapper настраивается один раз.
* Исправлено в промпте AI_REQUEST_PATTERN_ANALYSIS: поле блюда называлось weightGrams, а в данных оно weight.
* Таймаут чтения Feign снижен с ~16 минут до 120 секунд — зависший запрос к ИИ больше не держит поток. Касается всех Feign-клиентов.
* DomainUrlFilter: флаг security.domain-filter.allow-localhost (DOMAIN_FILTER_ALLOW_LOCALHOST) пускает запросы на localhost / 127.0.0.1 — для локальной разработки. По умолчанию выключен; на проде не включать: Host задаёт клиент (см. et-71).
* Добавлены юнит-тесты CalorieAiInsightServiceTest, ReportServiceAiInsightTest, InsightPayloadRecordTest, OpenAiChatCompletionRequestTest.

## 0.0.48 (30.09.2026)
[et-73] — Вход на сайте через Telegram, закрытое тестирование сайта
* Добавлен эндпоинт POST /auth/telegram — меняет данные Telegram Login Widget на тот же JWT, что выдаёт /auth/login. Тело запроса — объект user из виджета как есть; подпись проверяется токеном CALORY_BOT_TOKEN.
* Первый вход через виджет создаёт только AppUser и запись в user_auth_identities (провайдер TELEGRAM). TelegramUser не создаётся — человек мог ни разу не открывать бота, и в рассылки и статистику бота он попадать не должен.
* Добавлены UserAuthIdentityService и UserAuthIdentityRepository — единое место, где telegramId сопоставляется с AppUser. Им пользуются вход на сайте, боты и фильтр мини-аппы, поэтому сайт, бот и мини-аппа работают с одним аккаунтом.
* TelegramUserService.createOrGetUserByTelegram: для человека, впервые пришедшего в бота, аккаунт ищется сначала по другим ботам, затем по identity (вход на сайте) — дубль AppUser не создаётся. Новым пользователям ботов сразу создаётся Telegram-identity. Сценарий «уже пользовался этим ботом» не изменён.
* TelegramAuthFilter ищет AppUser через identity, а не только через telegram_users — пользователь, зарегистрированный на сайте, не получает 401 в мини-аппе.
* Исправлено: не проверялся срок годности auth_date — однажды перехваченные данные Telegram действовали бессрочно. Теперь initData мини-аппы и данные виджета старше 24 часов отклоняются (401). Сроки настраиваются: telegram.auth.init-data-max-age и telegram.auth.widget-max-age.
* Добавлено закрытое тестирование сайта (SiteAccessService): /auth/login, /auth/register и /auth/telegram выдают JWT только email и telegramId из списков SITE_ALLOWED_EMAILS / SITE_ALLOWED_TELEGRAM_IDS, остальные получают 403 SITE_ACCESS_DENIED. По умолчанию доступ закрыт; SITE_ACCESS_RESTRICTED=false открывает сайт для всех. Мини-аппу не затрагивает.
* Миграция 0.0.50.sql — дозаполнение Telegram-identity для пользователей ботов, появившихся после первого наполнения таблицы.
* Добавлены юнит-тесты TelegramAuthServiceTest и SiteAccessServiceTest.
* Исправлено: API бота курения (/nicotine/**) после et-71 требовал авторизацию и отвечал 401 — путь не попал в список открытых. Снова доступен без авторизации (личный инструмент, логинов нет).
* Исправлено: при первом заходе нового пользователя параллельные запросы одновременно создавали настройки, и один из них падал с 500 (duplicate key user_settings_pkey). UserSettingsService.getOrCreate создаёт настройки в отдельной транзакции и при гонке читает уже созданные.
* Исправлено: GET /calorie/reports/dashboard падал с 500 (NullPointerException) у пользователя без рассчитанных норм БЖУ — например, зарегистрированного на сайте и не прошедшего анкету в боте. fatsTarget и carbsTarget в DailyProgressDto теперь могут быть null, как caloriesTarget и proteinsTarget.
* Удалён тестовый TestController (/calorie/test, /test), путь /calorie/test убран из открытых в SecurityConfig.

## 0.0.47 (28.09.2026)
[et-72] — Сообщения о лимитах и лимиты для миниаппки
* Добавлен FeatureLimitNotifier — единое сообщение об исчерпанном лимите бесплатного плана с кнопкой «💳ПОДПИСКА» вместо «Доступ ограничен!». Лимит и период берутся из plan_features, поэтому текст не расходится с настройками тарифа. Используется для фото блюд, ИИ-разбора дня, недельного и периодного PDF-отчётов и избранного.
* В BotFeature добавлено поле displayName — название функции для пользователя.
* Исправлено добавление в избранное из бота: при исчерпанном лимите бот писал «⭐ Добавил блюдо», хотя блюдо не сохранялось (результат AccessResult сравнивался с null). Теперь приходит сообщение о лимите, а дубль названия, удалённое блюдо и прочие ошибки дают понятный ответ вместо необработанного исключения. Клавиатура меняется только после успешного сохранения.
* Добавлен эндпоинт GET /calorie/profile/limits/all — лимит, остаток и период по всем функциям текущего тарифа одним запросом (-1 — без ограничений). Тариф пользователя определяется один раз (PlanFeatureService.getFeaturesByUserIdAndBotIdentifier).
* Добавлен эндпоинт POST /calorie/dishes — ручное добавление блюда без ИИ (ManualDishRequest). Валидация: название 1–100 символов, калории 0–5000, БЖУ 0–500 г; категория по умолчанию UNKNOWN.

## 0.0.46 (18.09.2026)
[et-71] — Авторизация на сайте, роли и синхронизация с Telegram
* Реализована регистрация и вход по email+паролю (AuthController, AuthService, JwtService) — пароли хранятся через BCrypt, выдаётся JWT-токен.
* Добавлена ролевая модель: сущность Role, таблицы roles/app_user_roles (0.0.48.sql), сервис RoleService, дев-эндпоинты выдачи/отзыва ролей (DevAuthController).
* Тестовые web-страницы (дашборд, логин, регистрация, auth-виджеты в static/auth и Thymeleaf-шаблонах) закрыты в SecurityConfig под ROLE_ADMIN вместо публичного доступа.
* TelegramAuthFilter теперь подгружает реальные роли AppUser'а из БД вместо пустого списка — доступ больше не зависит от способа входа (email или Telegram), права одинаковы для одного и того же аккаунта.
* Заложена структура под мультипровайдерную идентификацию (EMAIL/TELEGRAM/GOOGLE/APPLE) — сущность UserAuthIdentity и таблица user_auth_identities (0.0.49.sql), с преднаполнением из существующих app_users и telegram_users; сервисный слой пока не реализован.
* Исправлен DomainUrlFilter: убрана NPE (возвращён request.getServerName() вместо клиентского заголовка Host) и убраны правила localhost/127.0.0.1, открывавшие все пути в обход домена.
* Исправлена регрессия в UserFavoriteDishService.saveFromDish — при отсутствующем/чужом блюде и дубле названия снова возвращаются понятные ошибки (DISH_NOT_FOUND, FAVORITE_DISH_ALREADY_EXISTS) вместо 200 OK с пустым телом.
* Добавлены зависимости spring-boot-starter-security и jjwt в pom.xml.
    
## 0.0.45 (26.06.2026)
[et-70] — Миграция на app_user_id и развитие отчетности
* Осуществлен полный переход с использования telegram_id на внутренний app_user_id для идентификации пользователей во всех сервисах.
* Перенос выполнен для платежной части приложение и common-части и caloriebot
* Применены миграционные SQL-скрипты 0.0.44–0.0.47.sql для перестроения связей в базе данных.

## 0.0.20 (06.05.2026)
[et-69] — REST API, инфраструктура безопасности
* Реализована система аутентификации для Telegram Web App на основе проверки initData через кастомный фильтр TelegramAuthFilter.
* Настроена конфигурация Spring Security.
* Разработан полный набор REST-контроллеров для управления данными пользователя.
* Разработан глобальный обработчик исключений (GlobalExceptionHandler) для стандартизации ответов об ошибках API и обработки некорректных HTTP-методов.

## 0.0.19
[et-67] - Reddit parser & AI pipeline
* Парсинг сабреддитов (Jsoup)
* Дедупликация постов (reddit_id)
* AI фильтрация (NEW → APPROVED / REJECTED)
* Обработка контента (APPROVED → PROCESSED / FAILED)
* Шедулеры (каждые 8 часов)
* Обработка ошибок и retry

## 0.0.18 (01.04.2026)
[et-66] - Автопостинг и ИИ-генератор контента
* Создан модуль для автоматической генерации и публикации постов в Telegram-канал
* Реализована генерация текста постов на основе научных статей с помощью ИИ с адаптацией под HTML-разметку Telegram
* Добавлена автоматическая генерация изображений для постов через ИИ по заранее составленному промпту
* Разработан обработчик входящих .txt и .pdf документов для автоматического извлечения текста из присланных файлов.
* Создана система расписания для автоматического распределения утвержденных постов по доступным временным слотам
* Внедрена пошаговая система модерации контента через inline-клавиатуры с функциями одобрения, отклонения, перегенерации и отложенного постинга
* Настроен планировщик задач, который каждые 10 минут проверяет очередь и отправляет готовые посты в канал
* Установлено ограничение доступа к боту, позволяющее взаимодействовать с ним только заранее определенному списку администраторов

## 0.0.17 (16.03.2026)
[et-65] - refactoring & error messages
* Исправлены уведомления об ошибках

## 0.0.16 (13.03.2026)
[et-64] - start-flow
* Изменен start-flow
* Добавлены Privacy policy & Terms
* Добавлены команды /support & /keyboard

## 0.0.15 (10.03.2026)
[et-63] - utm
* Добавлены utm-ссылки

## 0.0.14 (10.02.2026)
[et-62] - Рефакторинг
* Изменил сущность юзера. Добавил колонку со статусом боту пользователя (блокирован/неблокирован)
* Изменение содержания ошибок. Добавление источника ошибки
* Добавлен таймаут между сообщениями
* Исправлен промпт при анализе блюда

## 0.0.13 (10.02.2026)
[et-61] - Рефакторинг
* Сделал сообщения для админа о подписке и оплате
* Фикс промпта
* Сделал проверку на налл, в возвращаемом дто
* Изменил численную клавиатуру 

## 0.0.12 (04.02.2026)
[et-60] - Пробный период
* Ввел пробный период

## 0.0.11 (02.02.2026)
[et-59] - Меню в кнопках и статус подписки
* Теперь есть вариант использовать меню, при помощи кнопки /menu
* Можно посмотреть статус своей подписки, в кнопке 💳ПОДПИСКА

## 0.0.10 (30.01.2026)
[et-57] - Система ограничений функций, при разных тарифных планах
* Создал Enum BotFeature — перечислил все платные функции бота (отчеты, AI-распознавание фото, избранное), чтобы ими можно было управлять централизованно.
* Создал сущность PlanFeature — таблицу-справочник, где для каждого тарифа (FREE, Premium) прописано, сколько раз можно использовать ту или иную функцию.
* Создал сущность UserFeatureUsage — таблицу-счетчик, которая запоминает, сколько попыток конкретный юзер уже потратил сегодня или за месяц.
* Написал аннотацию @RequiresFeature — теперь достаточно добавить одну строчку над методом, чтобы включить проверку прав и лимитов.
* Разработал FeatureAccessAspect — «умный» перехватчик, который сам проверяет лимиты до запуска функции и списывает попытку только в случае успеха (если бот выдал результат, а не ошибку).
* Создал UserFeatureUsageService — мозг системы, который умеет обнулять счетчики в полночь по часовому поясу пользователя и защищает от «читерства» со сменой времени.
* Создал CalorieAccessService — связующее звено, которое проверяет, какой у юзера сейчас план и разрешен ли ему доступ к конкретной кнопке.
* Написал скрипт миграции 0.0.31.sql — создал все таблицы, настроил уникальные индексы для защиты от дублей и сразу заполнил базу правилами для бесплатного и платных тарифов.
* Добавил новые тарифы в БД — прописал цены в Telegram Stars для подписок на 1 и 3 месяца.
* Внедрил уникальный индекс на подписки — теперь база на физическом уровне не даст выдать пользователю две активные подписки одновременно, исключая путаницу в платежах.

## 0.0.9 (19.01.2026)
[et-56] - Рефакторинг и удаление блюд
* Изменил промпт на ожидание нескольких блюд
* Соответственно изменил сервис (DishService) и хендлер
* Создал возможность удаления блюд из дневника, в новом формате
* Добавил FAQ 

## 0.0.8 (13.01.2026)
[et-54] - ИИ-Отчеты
* Создал сервис для создания отчетов ReportService
* Создал хендлер для выдачи отчетов
* Продумал структуру 3-х отчетов (дневной, недельный, месячный)
* Создал html-файлы для шаблонов-отчетов
* Добавил диаграмму распределения каллорий по времени суток
* Добавил диаграмму распределения каллорий по категориям еды
* Изменил шедулер ежедневного отчета
* Добавил иммитацию загрузки отчета
* Добавил микро-отчет веса в основную клавиатуру
* Добавил многопоточность для генерации отчетов

## 0.0.7 (26.12.2025)
[et-53] - Рефакторинг
* Исправил напоминания и добавил тихие часы
* Поправил настройку таймзоны
* При отправке фото в ИИ, также отправляется и текст из сообщения

## 0.0.6 (25.12.2025)
[et-52] - Хранение изменений целей пользователя
* Создание новой сущности UserNutritionProfileEntry
* Создание логики хранения (UserNutritionProfileEntryService)
* Обновление алгоритмов связных классов (UserNutritionProfileService)
* Обновлена формула рассчета КБЖУ
* Оповещение пользователей (AdminMessageSenderUpdateHandler)

## 0.0.5 (24.12.2025)
[et-51]  - Рефакторинг избранных блюд
* Обновлен интерфейс избранных блюд
* Кнопка потверждения удаления

## 0.0.4 (24.12.2025)
[et-50]  - Рефакторинг сущности блюда и его обработчиков
* Обновлена сущность Dish & FavoriteDish. 
* * Добавлены количественные параметры блюда (порции, вес порции, общий вес) и категоризация блюд
* * Соответстенно обновлены промпты
* * Обновлены тексовки сообщений и клавиатуры
* Добавлена логика изменения веса одной порции блюда — корректно пересчитываются вес порции, общий вес и КБЖУ пропорционально изменению
* Реализован корректный перерасчёт КБЖУ и общего веса при изменении количества порций
* Добавлена защита от некорректных значений порций (null, ≤ 0) на уровне сервиса

## 0.0.3 (23.12.2025)
[et-49]  - Напоминания
* Обновлена БД. Добавлена сущность UserSettings для хранения персональных предпочтений
* Реализована поддержка часовых поясов:
* * Выбор и сохранение локальной таймзоны пользователя (Pagination UI)
* * Автоматическая коррекция времени отправки уведомлений с учетом UTC-сдвига
* Добавлены умные напоминания о еде:
* * Мониторинг интервала бездействия
* * Автоматический сброс таймера при записи приема пищи в дневник
* Реализованы ежедневные итоги (Daily Summary):
* * Настройка часа отправки вечернего отчета
* * Рассылка итоговой статистики КБЖУ точно по локальному времени пользователя
* Scheduler для отправки ежедневных итогов и напоминаний о еде

## 0.0.2 (18.12.2025)
[et-48]  - Аналитика и экспорт данных
* Обновлена БД. Добавлены сущность для учета воды и веса
* Добавлен учет потребления воды
* Добавлен учет и история веса
* Реализован AnalyticsService для отрисовки текстовой инфографики
* Добавлены визуальные прогресс-бары (AnalyticsService)
* Улучшены отчеты:
* * Детальный отчет по блюду с вкладом в дневную норму.
* * Еженедельный отчет питания с итогами и вердиктом по БЖУ
* * История веса с разницей между замерами


## 0.0.1 (16.12.2025)
[et-47]  - Профиль питания пользователя
* Реализация сущности UserNutritionProfile, его сервиса и репозитория
* Настройка алгоритма подсчета целевых КБЖУ (UserNutritionProfileService)
* Создание классов-исключений для UserNutritionProfileService
* Создание обработчика команды профиля пользователя
* Реализация сценария заполнения нового профиля
* Реализация сценария изменения отдельных полей
* Реализация шаблон клавиатуры-енам и клавиатуры-счетчика
