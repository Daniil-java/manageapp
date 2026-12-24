package com.kuklin.manageapp.bots.channelposter.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kuklin.manageapp.bots.channelposter.components.source.ArticleTextExtractor;
import com.kuklin.manageapp.bots.channelposter.components.source.SourceHttpClient;
import com.kuklin.manageapp.bots.channelposter.components.source.TextUtils;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.StringTokenizer;

/**
 * Черновик ролика по выбранной теме. Два запроса: сначала сценарий, потом по нему — названия, описания и музыка.
 * Одним запросом ответ не укладывался бы в 60 с таймаута, а названия выходили бы раньше текста.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VideoScriptService {

    static final int MAX_ATTEMPTS = 3;
    // столько текста уже достаточно, страницу не скачиваем
    private static final int ENOUGH_CONTENT_CHARS = 1500;
    // диктор читает примерно столько слов в секунду
    private static final double WORDS_PER_SECOND_RU = 2.2;
    private static final double WORDS_PER_SECOND_EN = 2.5;
    // настолько текст может быть длиннее нужного; больше — просим сократить
    private static final double LENGTH_TOLERANCE = 1.15;
    // ИИ плохо считает слова и всегда пишет больше — просим с запасом
    private static final double ASK_SHARE = 0.75;

    private static final String SCRIPT_PROMPT = """
            Ты — сценарист коротких мультфильмов для YouTube Shorts, TikTok и Telegram. Рассказчик за кадром, персонажи на экране.
            Напиши сценарий ролика на %d секунд: русский текст диктора — около %d слов, английский — около %d слов.

            Как писать:
            - Первая фраза сразу бросает в событие и удивляет. Без «привет», «а вы знали», «сегодня расскажу».
            - Один герой, одна линия: чего он хотел, что пошло не так, чем кончилось. Лишние имена и даты выкинь.
            - Каждая фраза двигает историю. Короткие предложения, разговорный язык, юмор от ситуации, а не шутки ради шуток.
            - Ставки растут, в середине поворот, последняя фраза — неожиданный факт или насмешка судьбы. Без морали и без «подписывайтесь».
            - Английский текст — не перевод слово в слово, а та же история, как её рассказал бы носитель.
            - Числа пиши словами, как их произнесёт диктор.
            - Это предел, а не ориентир: на одну сцену 10–16 слов на каждом языке, одно-два коротких предложения. Лучше выкинуть эпизод, чем раздуть текст.
            - Вещи и слова — той эпохи: никто не «гуглит» в девяностых.
            - 8–10 сцен. В visual — что видно на экране: место, кто что делает. Действие, а не «показываем график». Без логотипов и без портретного сходства с живыми людьми.

            Факты бери ТОЛЬКО из материала. Всё, что добавил от себя, что звучит как легенда или где источник противоречив, — в doubts отдельными строками.

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"title": "рабочее название по-русски", "hero": "кто герой и чего хочет", "conflict": "что мешает", "twist": "чем удивляет финал",
             "scenes": [{"visual": "что на экране, по-русски", "ru": "текст диктора", "en": "narrator text"}],
             "doubts": ["что проверить"]}

            Тема: %s
            %s
            Источник: %s
            Замечание автора к прошлой версии: %s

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
            Весь русский текст — не больше %d слов, весь английский — не больше %d слов. Оставь 7–8 сцен, в каждой не больше 13 слов: выкинь самые слабые целиком. Завязка, поворот и последняя фраза должны остаться.
            Не пересказывай суше: сохрани юмор и живую речь. Новых фактов не добавляй. В поле en — только английский, в ru — только русский.

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"scenes": [{"visual": "что на экране, по-русски", "ru": "текст диктора", "en": "narrator text"}]}

            Сценарий:
            %s
            """;

    private static final String PACK_PROMPT = """
            Ролик-мультфильм готов, вот сценарий. Сделай упаковку для публикации на русском и английском.

            - titles: 3 разных варианта названия до 60 символов. Интрига без обмана и без капса.
            - youtubeDescription: 2–3 предложения, что за история, без пересказа финала.
            - tiktokDescription: одна фраза до 100 символов.
            - telegramDescription: 2–4 живых предложения для поста в канале.
            - hashtags: 5–7 штук с решёткой, от точных к общим.
            - coverText: 2–4 слова крупно на обложку, не повторяют название.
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
    private final ArticleTextExtractor extractor;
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
            String text = resolveText(project);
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
        String note = project.getNote() == null ? "нет" : project.getNote();
        boolean own = project.isOwnScript();
        JsonNode script = own
                ? aiClient.fetchCreativeJson(OWN_PROMPT.formatted(note, text), "video own script")
                : aiClient.fetchCreativeJson(SCRIPT_PROMPT.formatted(
                seconds, Math.round(seconds * WORDS_PER_SECOND_RU), Math.round(seconds * WORDS_PER_SECOND_EN),
                project.getDisplayTitle(),
                project.getPitch() == null ? "" : "О чём: " + project.getPitch(),
                project.getUrl() == null ? "нет" : project.getUrl(),
                note,
                text == null ? "(материала нет: пиши по памяти, а каждый факт занеси в doubts)" : text), "video script");
        VideoCard draft = readScript(script);
        int maxRu = (int) Math.round(seconds * WORDS_PER_SECOND_RU);
        int maxEn = (int) Math.round(seconds * WORDS_PER_SECOND_EN);
        String fault = findTextFaultOrNull(draft, maxRu, maxEn);
        // слова автора сокращать не будем — только подскажем
        if (fault != null && !own) {
            log.info("Video #{} script fix: {}", project.getId(), fault);
            JsonNode fixed = aiClient.fetchCreativeJson(FIX_PROMPT.formatted(
                    fault, Math.round(maxRu * ASK_SHARE), Math.round(maxEn * ASK_SHARE), script.path("scenes").toString()), "video script fix");
            ((ObjectNode) script).set("scenes", fixed.path("scenes"));
            draft = readScript(script);
            fault = findTextFaultOrNull(draft, maxRu, maxEn);
        }
        if (fault == null && own && project.getNote() == null && !hasSameWords(text, draft.buildRuText())) {
            fault = "ИИ изменил текст автора, сверить с исходным";
        }

        JsonNode pack = aiClient.fetchCreativeJson(PACK_PROMPT.formatted(
                "Название: " + draft.title() + "\n\nПо-русски:\n" + draft.buildRuText()
                        + "\n\nПо-английски:\n" + draft.buildEnText()), "video pack");
        ObjectNode merged = ((ObjectNode) script).deepCopy();
        for (String field : new String[]{"ru", "en", "music"}) {
            if (pack.path(field).isObject()) merged.set(field, pack.path(field));
        }
        // источник проставляем сами: ИИ придумывает ссылки
        merged.putArray("sources");
        if (project.getUrl() != null) merged.withArray("sources").add(project.getUrl());

        // не дожали — не теряем черновик: Claude увидит, что поправить
        if (fault != null) merged.withArray("doubts").add("Текст ещё править: " + fault);

        VideoCard card = objectMapper.treeToValue(merged, VideoCard.class);
        String problem = card.findProblemOrNull();
        if (problem != null) throw new IllegalStateException("карточка неполная: " + problem);
        return card;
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

    private String resolveText(VideoProject project) {
        String content = project.getContent();
        if (project.isOwnScript()) return content;
        if (content != null && content.length() >= ENOUGH_CONTENT_CHARS) {
            return TextUtils.truncate(content, ArticleTextExtractor.MAX_CHARS);
        }
        String extracted = extractor.extract(project.getUrl());
        if (extracted != null) return extracted;
        // страница закрыта — пишем по анонсу, Claude потом доищет
        if (content != null && !content.isBlank()) return content;
        String summary = project.getSummary();
        return summary == null || summary.isBlank() ? null : summary;
    }
}
