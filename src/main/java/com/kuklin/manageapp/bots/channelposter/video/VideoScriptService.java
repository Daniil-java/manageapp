package com.kuklin.manageapp.bots.channelposter.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kuklin.manageapp.bots.channelposter.components.source.SourceHttpClient;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.StringTokenizer;

/**
 * Черновик ролика по выбранной теме, по шагам: разбор материала, сценарий, строгий редактор, названия и музыка.
 * Одним запросом ИИ пересказывает статью и теряет поворот, а ответ не укладывается в 60 с таймаута.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VideoScriptService {

    static final int MAX_ATTEMPTS = 3;
    // диктор читает примерно столько слов в секунду
    private static final double WORDS_PER_SECOND_RU = 2.2;
    private static final double WORDS_PER_SECOND_EN = 2.5;
    // настолько текст может быть длиннее нужного; больше — просим сократить
    private static final double LENGTH_TOLERANCE = 1.15;
    // ИИ плохо считает слова и всегда пишет больше — просим с запасом
    private static final double ASK_SHARE = 0.75;
    private static final int MAX_FIXES = 2;
    // дольше этого одна сцена не держится
    private static final int SCENE_WORDS_RU = 16;
    private static final int SCENE_WORDS_EN = 20;
    private static final int MAX_DOUBTS = 8;

    // чему нас научили ролики, которые автор одобрил после правок
    private static final String STYLE = """
            Как писать. Примеры в кавычках — из ДРУГИХ роликов, они показывают только манеру: их героев, предметы и слова не используй и не упоминай.
            - Первая фраза сразу бросает в событие и называет героя или его беду. Без «привет», «а вы знали», «сегодня расскажу» и без загадок, которые понятны только после ролика.
              Плохо: «Бывший зэк по уши в долгах стоит в сарае и варит мечту Японии». Хорошо: «Кредитный союз Момофуку Андо лопнул. В сорок семь лет он теряет всё, кроме съёмного дома».
            - Один герой, одна линия: чего он хотел, что пошло не так, чем кончилось. Лишние имена и даты выкинь.
            - Поворот — отдельная сцена, и видно, как он случился. Плохо: «Наконец всё получилось». Хорошо: «Жена жарит темпуру. Андо видит, как из теста пузырьками уходит вода… и бежит в сарай».
            - Диктор рассказывает другу, а не описывает картинку: не «Спурье нервно поправляет галстук», а то, что он задумал и что из этого вышло. Жесты и обстановка — в visual.
            - Каждая фраза двигает историю и показывает действие, а не оценку. Короткие предложения, разговорный язык. Юмор от ситуации: реплика, неловкая деталь, контраст. Без вычурных метафор.
            - Последняя фраза — короткая, до 8 слов, и шутит через деталь этой истории, лучше ту, что уже была. Не повторяй первую сцену и не подводи итог «от X до Y». Плохо, это мораль: «Роскошная лапша стала лучшим другом кошелька, в котором только пыль». Хорошо: «Отправил лапшу в космос. Неплохо для сарая», «Завалила яйца — прославилась омлетом». Без «подписывайтесь».
            - Английский текст — не перевод слово в слово, а та же история, как её рассказал бы носитель.
            - Числа пиши словами, как их произнесёт диктор.
            - Вещи и слова — той эпохи: никто не «гуглит» в девяностых.
            """;

    private static final String STORY_PROMPT = """
            Ты — редактор коротких мультфильмов. Прочитай материал и найди в нём историю на минуту. Сценарий пока не пиши.

            - facts: 6–8 самых ярких конкретных деталей, которые можно НАРИСОВАТЬ: поступок, предмет, реплика, неловкость, точное число. Не общие слова («много работал», «стал знаменит»). quote — дословный кусок материала на его языке, 5–15 слов подряд, где это написано.
            - hero: кто герой и чего хочет. conflict: что мешает.
            - turn: момент, где всё меняется, и какая деталь его вызвала. Лучший поворот — случайность, чужая подсказка или провал, а не «он упорно трудился».
            - hook: с какого события начать, чтобы сразу стало ясно, кто герой и что у него стряслось.
            - ending: чем кончить: факт, который перекликается с началом.

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"hero": "", "conflict": "", "facts": [{"fact": "по-русски", "quote": "как в материале"}], "turn": "", "hook": "", "ending": ""}

            Тема: %s
            %s
            Замечание автора к прошлой версии: %s

            Материал:
            %s
            """;

    private static final String SCRIPT_PROMPT = """
            Ты — сценарист коротких мультфильмов для YouTube Shorts, TikTok и Telegram. Рассказчик за кадром, персонажи на экране.
            Напиши сценарий ролика на %d секунд: русский текст диктора — около %d слов, английский — около %d слов.

            %s
            - Это предел, а не ориентир: на одну сцену 10–16 слов на каждом языке, одно-два коротких предложения. Лучше выкинуть эпизод, чем раздуть текст.
            - 8–10 сцен. В visual — что видно на экране: место, кто что делает. Действие, а не «показываем график». Без логотипов и без портретного сходства с живыми людьми.

            Редактор уже разобрал материал. Поворот и лучшие детали из разбора должны попасть в сценарий.
            Факты бери ТОЛЬКО из материала. Всё, что добавил от себя, что звучит как легенда или где источник противоречив, — в doubts отдельными строками.

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"title": "рабочее название по-русски", "hero": "кто герой и чего хочет", "conflict": "что мешает", "twist": "чем удивляет финал",
             "scenes": [{"visual": "что на экране, по-русски", "ru": "текст диктора", "en": "narrator text"}],
             "doubts": ["что проверить"]}

            Тема: %s
            %s
            Источник: %s
            Замечание автора к прошлой версии: %s

            Разбор редактора:
            %s

            Материал:
            %s
            """;

    private static final String EDIT_PROMPT = """
            Ты — строгий редактор. Перед тобой черновик сценария короткого мультфильма. Проверь его и верни исправленную версию.

            Проверь по порядку, найденное запиши в problems:
            1. Человек, который ничего не знает об этой истории, после двух первых сцен понимает, кто герой и что стряслось?
            2. Первая фраза цепляет событием, а не общими словами?
            3. Поворот показан отдельной сценой: видно, что именно его вызвало?
            4. Последняя фраза короткая, смешная, без морали и пафоса («на весь мир», «судьба», «новая эпоха»)?
            7. Не попали ли в текст герои, предметы или слова из примеров про манеру письма? Убери.
            5. Есть фразы, которые непонятно что значат, вычурны или ничего не двигают?
            6. Каждый факт есть в материале? Чего нет — убери из текста.

            Переписывай только слабые сцены, удачные оставь слово в слово. Новый текст сцены не длиннее старого и не длиннее 14 слов: чтобы что-то добавить, выкинь другое. Весь русский текст — до %d слов, английский — до %d. doubts — факты, которые в самом материале звучат как легенда или спорны, не больше трёх. Придуманные картинки в visual не считай.

            %s
            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"problems": ["что было не так"], "scenes": [{"visual": "что на экране, по-русски", "ru": "текст диктора", "en": "narrator text"}], "doubts": ["что проверить"]}

            Разбор истории:
            %s

            Черновик:
            %s

            Материал:
            %s
            """;

    private static final String OWN_PROMPT = """
            Автор сам написал текст диктора для короткого мультфильма. Подготовь его к производству.

            - Разложи текст по сценам: одна сцена — одно-два предложения. В ru — слова автора дословно, по порядку и без пропусков: не улучшай, не сокращай, не дописывай. Исправь только опечатки.
            - en — та же история живым английским, как её рассказал бы носитель, с тем же юмором. Без русских слов.
            - visual — что видно на экране: место, кто что делает. Без логотипов и без портретного сходства с живыми людьми.
            - doubts — какие факты в тексте стоит проверить. Нечего — пустой список.
            Замечание автора к прошлой версии: %s

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"title": "рабочее название по-русски", "hero": "кто герой и чего хочет", "conflict": "что мешает", "twist": "чем удивляет финал",
             "scenes": [{"visual": "что на экране, по-русски", "ru": "текст диктора", "en": "narrator text"}],
             "doubts": ["что проверить"]}

            Текст автора:
            %s
            """;

    private static final String FIX_PROMPT = """
            Поправь сценарий короткого мультфильма: %s.
            Весь русский текст — не больше %d слов, весь английский — не больше %d слов. Оставь 7–9 сцен, в каждой не больше 13 русских слов и 16 английских: слабые сцены выкинь целиком, в остальных оставь одну мысль и убери пояснения.
            %s Первая фраза, поворот и последняя фраза должны остаться слово в слово.
            Не пересказывай суше: сохрани юмор и живую речь. Новых фактов не добавляй. В поле en — только английский, в ru — только русский.

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"scenes": [{"visual": "что на экране, по-русски", "ru": "текст диктора", "en": "narrator text"}]}

            Сценарий:
            %s
            """;

    private static final String PACK_PROMPT = """
            Ролик-мультфильм готов, вот сценарий. Сделай упаковку для публикации на русском и английском.

            - titles: 3 разных варианта названия до 60 символов. Интрига без обмана и без капса: в названии герой и его беда или странная деталь, а не «история о том, как». Хорошо: «Она завалила экзамен на яйцах, а прославилась омлетом».
            - youtubeDescription: 2–3 предложения, что за история, без пересказа финала.
            - tiktokDescription: одна фраза до 100 символов.
            - telegramDescription: 2–4 живых предложения для поста в канале.
            - hashtags: 5–7 штук с решёткой, от точных к общим.
            - coverText: 2–3 слова крупно на обложку, конкретная вещь из истории, не повторяют название. Хорошо: «ЛАПША ИЗ САРАЯ».
            - music: какая музыка подойдёт, каждое поле — одна короткая фраза. mood — настроение и инструменты, tempo — темп в BPM, changes — на какой сцене и как музыка меняется, search — запрос на английском для библиотеки музыки. Конкретные песни не называй.

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"ru": {"titles": [], "youtubeDescription": "", "tiktokDescription": "", "telegramDescription": "", "hashtags": [], "coverText": ""},
             "en": {те же поля по-английски},
             "music": {"mood": "", "tempo": "", "changes": "", "search": ""}}

            Сценарий:
            %s
            """;

    private final VideoProjectService projectService;
    private final VideoAiClient aiClient;
    private final VideoSourceText sourceText;
    private final VideoProperties properties;
    private final ObjectMapper objectMapper;

    /**
     * Пишет черновик, если ролик ещё ждёт его.
     *
     * @return ролик в новом статусе (DRAFT, FAILED или PICKED — попробуем ещё) или пусто, если писать уже не надо
     */
    public Optional<VideoProject> writeDraft(Long id) {
        VideoProject project = projectService.findById(id)
                .filter(p -> p.getStatus() == Status.PICKED)
                .orElse(null);
        if (project == null) return Optional.empty();

        try {
            String text = sourceText.getTextOrNull(project);
            VideoCard card = generateCard(project, text);
            String json = projectService.buildCardJson(card);
            return projectService.change(id, EnumSet.of(Status.PICKED), p -> {
                p.setContent(text).setDraft(json).setLastError(null).setStatus(Status.DRAFT);
                if (p.isOwnScript()) p.setHeadline(card.title());
            });
        } catch (Exception e) {
            String error = SourceHttpClient.describe(e);
            log.warn("Video #{} draft failed: {}", id, error, e);
            return projectService.change(id, EnumSet.of(Status.PICKED), p -> {
                p.setDraftAttempts(p.getDraftAttempts() + 1).setLastError(error);
                if (p.getDraftAttempts() >= MAX_ATTEMPTS) p.setStatus(Status.FAILED);
            });
        }
    }

    private VideoCard generateCard(VideoProject project, String text) throws Exception {
        int seconds = properties.getSeconds();
        int maxRu = (int) Math.round(seconds * WORDS_PER_SECOND_RU);
        int maxEn = (int) Math.round(seconds * WORDS_PER_SECOND_EN);
        boolean own = project.isOwnScript();
        ObjectNode script = own
                ? (ObjectNode) aiClient.fetchCreativeJson(OWN_PROMPT.formatted(getNote(project), text), "video own script")
                : writeScript(project, text, maxRu, maxEn);
        VideoCard draft = readScript(script);
        String fault = findTextFaultOrNull(draft, maxRu, maxEn);
        // слова автора сокращать не будем — только подскажем
        for (int i = 0; i < MAX_FIXES && fault != null && !own; i++) {
            log.info("Video #{} script fix: {}", project.getId(), fault);
            JsonNode fixed = aiClient.fetchCreativeJson(FIX_PROMPT.formatted(
                    fault, Math.round(maxRu * ASK_SHARE), Math.round(maxEn * ASK_SHARE),
                    buildLongScenes(draft), script.path("scenes")), "video script fix");
            script.set("scenes", fixed.path("scenes"));
            draft = readScript(script);
            fault = findTextFaultOrNull(draft, maxRu, maxEn);
        }
        if (fault == null && own && project.getNote() == null && !hasSameWords(text, draft.buildRuText())) {
            fault = "ИИ изменил текст автора, сверить с исходным";
        }

        JsonNode pack = aiClient.fetchCreativeJson(PACK_PROMPT.formatted(
                "Название: " + draft.title() + "\n\nПо-русски:\n" + draft.buildRuText()
                        + "\n\nПо-английски:\n" + draft.buildEnText()), "video pack");
        for (String field : new String[]{"ru", "en", "music"}) {
            if (pack.path(field).isObject()) script.set(field, pack.path(field));
        }
        // источник проставляем сами: ИИ придумывает ссылки
        script.putArray("sources");
        if (project.getUrl() != null) script.withArray("sources").add(project.getUrl());

        // не дожали — не теряем черновик: Claude увидит, что поправить
        if (fault != null) script.withArray("doubts").add("Текст ещё править: " + fault);

        VideoCard card = objectMapper.treeToValue(script, VideoCard.class);
        String problem = card.findProblemOrNull();
        if (problem != null) throw new IllegalStateException("карточка неполная: " + problem);
        return card;
    }

    /** Разбор → сценарий → редактор. */
    private ObjectNode writeScript(VideoProject project, String text, int maxRu, int maxEn) throws Exception {
        String title = project.getDisplayTitle();
        String about = project.getPitch() == null ? "" : "О чём: " + project.getPitch();
        String material = text == null ? "(материала нет: пиши по памяти, а каждый факт занеси в doubts)" : text;

        JsonNode story = aiClient.fetchJson(STORY_PROMPT.formatted(title, about, getNote(project), material), "video story");
        List<String> unproven = text == null ? List.of() : removeUnproven(story, text);
        ObjectNode script = (ObjectNode) aiClient.fetchCreativeJson(SCRIPT_PROMPT.formatted(
                properties.getSeconds(), maxRu, maxEn, STYLE, title, about,
                project.getUrl() == null ? "нет" : project.getUrl(), getNote(project), story, material), "video script");
        readScript(script);

        JsonNode edited = aiClient.fetchJson(EDIT_PROMPT.formatted(maxRu, maxEn, STYLE, story, script.path("scenes"), material), "video script edit");
        log.info("Video #{} editor: {}", project.getId(), edited.path("problems"));
        // редактор мог вернуть обрывок — тогда остаёмся при черновике
        if (objectMapper.treeToValue(edited, VideoCard.class).findScriptProblemOrNull() == null) {
            script.set("scenes", edited.path("scenes"));
        }
        ArrayNode doubts = script.withArray("doubts");
        unproven.forEach(fact -> doubts.add("Нет в источнике: " + fact));
        edited.path("doubts").forEach(doubts::add);
        while (doubts.size() > MAX_DOUBTS) doubts.remove(doubts.size() - 1);
        return script;
    }

    // сам ИИ слова считает плохо — считаем за него
    private static String buildLongScenes(VideoCard card) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < card.scenes().size(); i++) {
            int ru = getWords(card.scenes().get(i).ru()).size();
            int en = getWords(card.scenes().get(i).en()).size();
            if (ru > SCENE_WORDS_RU || en > SCENE_WORDS_EN) {
                sb.append("Сцена ").append(i + 1).append(": сейчас ").append(ru).append(" русских и ").append(en).append(" английских слов. ");
            }
        }
        return sb.isEmpty() ? "" : "Слишком длинные сцены. " + sb;
    }

    /** Выкидывает из разбора детали, цитаты которых в материале нет: ИИ их придумал. */
    private static List<String> removeUnproven(JsonNode story, String text) {
        String source = String.join(" ", getWords(text));
        List<String> unproven = new ArrayList<>();
        for (Iterator<JsonNode> facts = story.path("facts").iterator(); facts.hasNext(); ) {
            JsonNode fact = facts.next();
            String quote = String.join(" ", getWords(fact.path("quote").asText("")));
            if (!quote.isEmpty() && source.contains(quote)) continue;
            unproven.add(fact.path("fact").asText(""));
            facts.remove();
        }
        return unproven;
    }

    private static String getNote(VideoProject project) {
        return project.getNote() == null ? "нет" : project.getNote();
    }

    private VideoCard readScript(JsonNode script) throws Exception {
        VideoCard card = objectMapper.treeToValue(script, VideoCard.class);
        String problem = card.findScriptProblemOrNull();
        if (problem != null) throw new IllegalStateException("сценарий неполный: " + problem);
        return card;
    }

    /** Текст не влезает в ролик или в английский попал русский. null — всё в порядке. */
    static String findTextFaultOrNull(VideoCard card, int maxRu, int maxEn) {
        String en = card.buildEnText();
        if (en.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.CYRILLIC)) {
            return "в английском тексте есть русские слова";
        }
        int ruWords = getWords(card.buildRuText()).size();
        int enWords = getWords(en).size();
        if (ruWords > maxRu * LENGTH_TOLERANCE || enWords > maxEn * LENGTH_TOLERANCE) {
            return "текст слишком длинный, сейчас русский — " + ruWords + " слов, английский — " + enWords;
        }
        return null;
    }

    // тире между словами словом не считаем; знаки и переносы строк не важны, пара исправленных опечаток — тоже
    private static boolean hasSameWords(String source, String result) {
        List<String> before = getWords(source), after = getWords(result);
        int allowed = Math.max(2, before.size() / 20);
        if (Math.abs(before.size() - after.size()) > allowed) return false;
        List<String> missing = new ArrayList<>(before);
        after.forEach(missing::remove);
        return missing.size() <= allowed;
    }

    private static List<String> getWords(String text) {
        List<String> words = new ArrayList<>();
        for (StringTokenizer tokens = new StringTokenizer(text); tokens.hasMoreTokens(); ) {
            StringBuilder word = new StringBuilder();
            tokens.nextToken().toLowerCase().codePoints().filter(Character::isLetterOrDigit).forEach(word::appendCodePoint);
            if (!word.isEmpty()) words.add(word.toString());
        }
        return words;
    }
}
