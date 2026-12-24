package com.kuklin.manageapp.bots.channelposter.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.kuklin.manageapp.bots.channelposter.components.source.SourceHttpClient;
import com.kuklin.manageapp.bots.channelposter.components.source.TextUtils;
import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.model.source.FetchedItem;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.services.source.SourceFetchService;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Темы роликов: собирает истории из лент и из памяти ИИ, оценивает, насколько из них выйдет мультик.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VideoTopicService {

    static final String WIKI_PREFIX = "wiki:";
    private static final String WIKI_SOURCE = "Википедия";
    // ответ на пачку должен уложиться в 60 с таймаута Feign
    private static final int BATCH = 25;
    // первый запуск приносит ~280 историй, дальше — десятки в день
    private static final int MAX_BATCHES = 12;
    private static final int SUMMARY_CHARS = 400;
    private static final int KNOWN_IDEAS = 200;
    private static final int TASTE_TITLES = 30;
    // по запросу на тему; остальное дочитаем в следующий запуск
    private static final int TEXTS_PER_RUN = 40;
    // по одному-двум роликам о вкусе зрителей судить рано
    private static final int MIN_RESULTS = 3;

    // примеры из IDEAS_PROMPT: ИИ предлагает их снова, даже когда это запрещено словами
    private static final Set<String> EXAMPLE_ARTICLES = Set.of(
            "New Coke", "Great Molasses Flood", "Leonard v. Pepsico, Inc.");

    private static final Set<Status> LIKED = EnumSet.of(Status.PICKED, Status.FAILED, Status.DRAFT, Status.REVIEW,
            Status.APPROVED, Status.IN_WORK, Status.READY, Status.PUBLISHED);
    private static final Set<Status> DISLIKED = EnumSet.of(Status.DECLINED);
    private static final Set<Status> SEEN = EnumSet.of(Status.CANDIDATE, Status.SUGGESTED);

    private static final String IDEAS_PROMPT = """
            Ты ищешь истории для коротких мультфильмов на YouTube.
            О чём канал сейчас: %s
            Хорошая история — это не факт и не вся биография, а событие: конкретный герой чего-то хотел, упёрся в препятствие и всё кончилось неожиданно.
            Примеры нужного уровня (сами примеры не предлагай, они уже сняты): как рецепт Coca-Cola поменяли и вернули через 79 дней; как в Бостоне лопнул бак с патокой; как Pepsi проиграла суд из-за рекламы с истребителем.

            Назови %d реальных историй, у которых есть отдельная статья в английской Википедии. Бери менее заезженные, разные страны и эпохи.
            Примерно половина — про конкретного человека из прошлого (изобретатель, повар, предприниматель, авантюрист, учёный) и один поворот его судьбы. Другая половина — про событие: скандал, авария, спор, провал, случайное открытие.
            Статья в Википедии должна быть про этого человека или это событие, а не про продукт вообще.
            Не бери: войны и преступления как главную тему, болезни и смерть ребёнка, живых политиков, медицинские советы, свежие новости.

            Автор запретил, не предлагай ничего похожего:
            %s

            Уже были, не повторяй:
            %s

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"items": [{"wiki": "точное название статьи в английской Википедии", "pitch": "2 предложения по-русски: кто герой, что случилось, чем удивляет"}]}
            """;

    private static final String RATE_PROMPT = """
            Ты — редактор канала коротких мультфильмов (около минуты) с персонажами и рассказчиком. Реши, какие материалы — готовые истории для мультика.

            Перед оценкой ответь себе: кто этот ЧЕЛОВЕК (или компания), чего хотел, что ему помешало, чем кончилось. Всё это — одно событие, оно длится дни или годы, а не века.
            «Герой — банан», «путь томата от яда до пиццы», «как суши завоевали мир» — это обзор, а не история: не выше 4, как бы интересно ни звучало.
            Выпуск подкаста, где много тем и имён, — не выше 5. Герой есть, но в анонсе не видно, что с ним случилось, — не выше 6.

            Оценка 0–10. Обычно 7 и выше получают 1–4 материала из 25:
            9–10: есть герой-человек, цель, препятствие и неожиданный финал; можно показать действием; интересно человеку, который про это никогда не слышал; понятно и в России, и в США.
            7–8: история есть, но финал слабее или нужна пара слов контекста.
            4–6: любопытный факт без сюжета, обзор, список, рецепт, интервью.
            0–3: новость компании, реклама, рейтинг магазинов, анонс выпуска, свежая новость, политика, медицинский совет, трагедия, над которой нельзя шутить.
            «Только что открыли», «учёные нашли», «недавно сделали» — новость, не выше 5, даже если она забавная.
            Возраст истории не важен: случай из прошлого про интересного человека или событие — именно то, что нужно.

            Отдельно от оценки отметь focus — относится ли история к главной теме канала. Score ставь так, будто главной темы нет: сильная история не про неё всё равно получает 8–9.
            Главная тема: %s

            Стоп-темы автора. Если история про такое — верни в ban номер запрета. Совпадать должна суть, а не упоминание вскользь. Не подходит ни один — ban: 0.
            %s

            Темы, которые автор уже взял — такие нравятся:
            %s

            Просмотры вышедших роликов. Сильный разрыв подсказывает, что нравится зрителям; небольшой — случайность:
            %s

            Темы, от которых автор отказался — похожие оценивай ниже:
            %s

            Уже предложены или в работе. Та же история из другого источника — 0:
            %s

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"items": [{"id": 123, "score": 8, "focus": true, "ban": 0, "reason": "почему, до 12 слов по-русски", "headline": "тема по-русски, до 70 символов, без кликбейта", "pitch": "2–3 предложения по-русски: герой, что пошло не так, чем кончилось"}]}
            Оцени КАЖДЫЙ материал. При оценке ниже %d поля headline и pitch не пиши. Пиши только то, что есть в материале, развязку не придумывай.

            Материалы:
            %s
            """;

    private static final String TEXT_PROMPT = """
            Ты — редактор канала весёлых коротких мультфильмов. По анонсу история понравилась. Прочитай полный текст и реши окончательно.

            grim: true — если из этой истории нельзя честно сделать лёгкий мультик: герой плохо кончил (самоубийство, убийство, казнь, ранняя смерть), в центре рабство, насилие, война, болезнь или гибель людей. Даже если анонс это скрыл. Герой просто умер в старости или трудности были, но кончилось хорошо — false.
            score 0–10 — выйдет ли мультик на минуту: виден один человек и его цель, есть препятствие, поворот из-за конкретной детали и финал, который хочется пересказать. Если всё это есть и подтверждено текстом — 8–10. Текст — обзор, список или интервью без сюжета — не выше 5.
            pitch — 2–3 предложения по-русски: герой, что пошло не так, чем кончилось. Только по тексту.
            reason — до 12 слов по-русски. Для grim — что именно мрачное.

            ФОРМАТ ОТВЕТА — строго JSON-объект:
            {"grim": false, "score": 8, "reason": "", "pitch": ""}

            Тема: %s

            Текст:
            %s
            """;

    private final ContentSourceService sourceService;
    private final SourceFetchService fetchService;
    private final VideoProjectService projectService;
    private final VideoAiClient aiClient;
    private final WikipediaClient wikipediaClient;
    private final VideoRuleService ruleService;
    private final VideoSourceText sourceText;
    private final VideoProperties properties;

    /** Собирает истории из лент и идей ИИ. Сломавшийся источник остальным не мешает. */
    public int collect() {
        int added = 0;
        for (ContentSource source : sourceService.getActive(ContentSource.Purpose.VIDEO)) {
            try {
                List<FetchedItem> fresh = fetchService.preview(source);
                added += projectService.saveNew(source.getId(), source.getName(), fresh);
                sourceService.markSuccess(source);
                added += collectArchive(source, fresh);
            } catch (Exception e) {
                log.warn("Video source #{} {} failed: {}", source.getId(), source.getName(), SourceHttpClient.describe(e));
                sourceService.markFailure(source, SourceHttpClient.describe(e));
            }
        }
        added += collectIdeas();
        log.info("Video topics collected: {}", added);
        return added;
    }

    // лента показывает только свежее, а лучшие истории — в архиве: читаем его по странице за запуск
    private int collectArchive(ContentSource source, List<FetchedItem> fresh) {
        Integer page = source.getArchivePage();
        if (page == null) return 0;
        try {
            List<FetchedItem> old = fetchService.fetchArchivePage(source, page, fresh);
            sourceService.setArchivePage(source, old.isEmpty() ? null : page + 1);
            return projectService.saveNew(source.getId(), source.getName(), old);
        } catch (Exception e) {
            // страницу попробуем завтра, сама лента работает
            log.warn("Video source #{} archive page {} failed: {}", source.getId(), page, SourceHttpClient.describe(e));
            return 0;
        }
    }

    int collectIdeas() {
        if (properties.getIdeasPerDay() == 0) return 0;
        JsonNode items;
        try {
            List<String> known = projectService.getTitlesByExternalIdPrefix(WIKI_PREFIX, KNOWN_IDEAS);
            List<String> bans = ruleService.getBans().stream().map(VideoRule::getText).toList();
            items = aiClient.fetchCreativeJson(IDEAS_PROMPT.formatted(
                    buildFocus(), properties.getIdeasPerDay(), buildList(bans), buildList(known)), "video ideas").path("items");
        } catch (Exception e) {
            log.warn("Video ideas failed: {}", SourceHttpClient.describe(e));
            return 0;
        }

        List<FetchedItem> found = new ArrayList<>();
        for (JsonNode node : items) {
            String wiki = node.path("wiki").asText("").trim();
            if (wiki.isEmpty()) continue;
            try {
                // нет статьи — ИИ историю выдумал, пропускаем
                WikipediaClient.Article article = wikipediaClient.findArticleOrNull(wiki);
                if (article == null) {
                    log.info("Video idea skipped, no article: {}", wiki);
                    continue;
                }
                if (EXAMPLE_ARTICLES.contains(article.title())) continue;
                found.add(new FetchedItem()
                        .setExternalId(WIKI_PREFIX + article.title())
                        .setUrl(article.url())
                        .setTitle(article.title())
                        .setSummary(buildIdeaSummary(node.path("pitch").asText(""), article.text()))
                        .setContent(article.text()));
            } catch (Exception e) {
                log.warn("Video idea {} failed: {}", wiki, SourceHttpClient.describe(e));
            }
        }
        return projectService.saveNew(null, WIKI_SOURCE, found);
    }

    // питч ИИ написал по памяти — рядом кладём начало статьи, чтобы оценка опиралась на неё
    private static String buildIdeaSummary(String pitch, String articleText) {
        return "Из статьи: " + TextUtils.truncate(articleText, SUMMARY_CHARS / 2) + "\nИдея: " + pitch;
    }

    private String buildFocus() {
        String focus = ruleService.getFocusOrNull();
        return focus == null ? "любые интересные истории" : focus;
    }

    /** Оценивает все NEW-истории пачками. */
    public int rate() {
        int candidates = 0;
        for (int i = 0; i < MAX_BATCHES; i++) {
            List<VideoProject> items = projectService.getByStatus(Status.NEW, BATCH);
            if (items.isEmpty()) break;
            try {
                candidates += rateBatch(items);
            } catch (Exception e) {
                // истории остаются NEW — попробуем в следующий запуск
                log.error("Video topics rating failed: {}", SourceHttpClient.describe(e), e);
                break;
            }
        }
        return candidates;
    }

    /**
     * Перечитывает лучшие темы целиком, пока автор их не увидел.
     *
     * @return сколько отсеяно
     */
    public int checkTexts() {
        int dropped = 0;
        for (VideoProject item : projectService.getUnchecked(TEXTS_PER_RUN)) {
            try {
                if (checkText(item)) dropped++;
            } catch (Exception e) {
                // тема останется непрочитанной — попробуем в следующий запуск
                log.warn("Video #{} text check failed: {}", item.getId(), SourceHttpClient.describe(e));
            }
        }
        return dropped;
    }

    private boolean checkText(VideoProject item) throws Exception {
        String text = sourceText.getTextOrNull(item);
        JsonNode verdict = text == null ? null
                : aiClient.fetchJson(TEXT_PROMPT.formatted(item.getDisplayTitle(), text), "video topic text");
        if (verdict != null && !verdict.path("score").isNumber()) {
            throw new IllegalArgumentException("в ответе ИИ нет оценки");
        }
        boolean grim = verdict != null && verdict.path("grim").asBoolean(false);
        int score = verdict == null ? item.getScore() : Math.max(0, Math.min(10, verdict.path("score").asInt()));
        boolean bad = grim || score < properties.getMinScore();
        projectService.change(item.getId(), EnumSet.of(Status.CANDIDATE), project -> {
            project.setTextChecked(true);
            if (verdict == null) return;
            String reason = TextUtils.truncate(verdict.path("reason").asText(""), 300);
            String pitch = TextUtils.truncate(verdict.path("pitch").asText(""), 1000);
            project.setContent(text).setScore(score).setReason(grim ? "мрачная история: " + reason : reason);
            if (!pitch.isBlank()) project.setPitch(pitch);
            if (bad) project.setStatus(Status.REJECTED);
        });
        return bad;
    }

    private String buildResults() {
        List<VideoProject> published = projectService.getLatest(EnumSet.of(Status.PUBLISHED), TASTE_TITLES);
        Map<Long, Long> views = projectService.getViews(published.stream().map(VideoProject::getId).toList());
        if (views.size() < MIN_RESULTS) return "(пока мало данных)";
        return published.stream().filter(p -> views.containsKey(p.getId()))
                .sorted(Comparator.comparing((VideoProject p) -> views.get(p.getId())).reversed())
                .map(p -> "- " + p.getDisplayTitle() + " — " + views.get(p.getId()))
                .collect(Collectors.joining("\n"));
    }

    private int rateBatch(List<VideoProject> items) throws Exception {
        List<String> seen = new ArrayList<>(getTitles(SEEN));
        seen.addAll(getTitles(LIKED));
        List<VideoRule> bans = ruleService.getBans();
        JsonNode root = aiClient.fetchJson(RATE_PROMPT.formatted(
                buildFocus(), buildBans(bans),
                buildList(getTitles(LIKED)), buildResults(), buildList(getTitles(DISLIKED)), buildList(seen),
                properties.getMinScore(), buildInput(items)), "video topics rating");
        if (!root.path("items").isArray()) {
            throw new IllegalArgumentException("в ответе ИИ нет списка items");
        }
        Map<Long, JsonNode> verdicts = new HashMap<>();
        root.path("items").forEach(node -> verdicts.put(node.path("id").asLong(), node));

        int candidates = 0;
        for (VideoProject item : items) {
            boolean good = applyVerdict(item, verdicts.get(item.getId()), bans);
            projectService.change(item.getId(), EnumSet.of(Status.NEW), project -> project
                    .setScore(item.getScore()).setInFocus(item.getInFocus()).setReason(item.getReason())
                    .setHeadline(item.getHeadline()).setPitch(item.getPitch())
                    .setStatus(item.getStatus()));
            if (good) candidates++;
        }
        log.info("Video topics rated: {}, candidates: {}", items.size(), candidates);
        return candidates;
    }

    private boolean applyVerdict(VideoProject item, JsonNode verdict, List<VideoRule> bans) {
        if (verdict == null) {
            item.setStatus(Status.REJECTED).setReason("нет оценки ИИ");
            return false;
        }
        int score = Math.max(0, Math.min(10, verdict.path("score").asInt(0)));
        item.setScore(score).setInFocus(verdict.path("focus").asBoolean(true));
        int ban = verdict.path("ban").asInt(0);
        if (ban > 0 && ban <= bans.size()) {
            item.setStatus(Status.REJECTED).setReason(VideoRuleService.buildBanReason(bans.get(ban - 1)));
            return false;
        }
        boolean good = score >= properties.getMinScore();
        item
                .setReason(TextUtils.truncate(verdict.path("reason").asText(""), 300))
                .setStatus(good ? Status.CANDIDATE : Status.REJECTED);
        if (good) {
            item.setHeadline(TextUtils.truncate(verdict.path("headline").asText(item.getTitle()), 200))
                    .setPitch(TextUtils.truncate(verdict.path("pitch").asText(""), 1000));
        }
        return good;
    }

    private List<String> getTitles(Set<Status> statuses) {
        return projectService.getLatest(statuses, TASTE_TITLES).stream().map(VideoProject::getDisplayTitle).toList();
    }

    private static String buildList(List<String> titles) {
        return titles.isEmpty() ? "(пока нет)" : titles.stream().map(t -> "- " + t).collect(Collectors.joining("\n"));
    }

    private static String buildBans(List<VideoRule> bans) {
        if (bans.isEmpty()) return "(запретов нет)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bans.size(); i++) {
            sb.append(i + 1).append(". ").append(bans.get(i).getText()).append('\n');
        }
        return sb.toString().trim();
    }

    private static String buildInput(List<VideoProject> items) {
        StringBuilder sb = new StringBuilder();
        for (VideoProject item : items) {
            sb.append("ID: ").append(item.getId())
                    .append("\nИсточник: ").append(item.getSourceName())
                    .append("\nЗаголовок: ").append(item.getTitle()).append('\n');
            String text = item.getSummary() != null ? item.getSummary() : item.getContent();
            if (text != null) {
                sb.append("Анонс: ").append(TextUtils.truncate(text.replace('\n', ' '), SUMMARY_CHARS * 2)).append('\n');
            }
            sb.append("---\n");
        }
        return sb.toString();
    }
}
