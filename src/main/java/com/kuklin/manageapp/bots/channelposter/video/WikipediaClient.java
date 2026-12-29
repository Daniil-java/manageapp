package com.kuklin.manageapp.bots.channelposter.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kuklin.manageapp.bots.channelposter.components.source.ArticleTextExtractor;
import com.kuklin.manageapp.bots.channelposter.components.source.SourceHttpClient;
import com.kuklin.manageapp.bots.channelposter.components.source.TextUtils;
import lombok.RequiredArgsConstructor;
import org.jsoup.HttpStatusException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Статья английской Википедии простым текстом: по ней проверяем истории, которые вспомнил ИИ. */
@Component
@RequiredArgsConstructor
public class WikipediaClient {

    private static final String API = "https://en.wikipedia.org/w/api.php?action=query&prop=extracts&explaintext=1"
            + "&redirects=1&format=json&formatversion=2&titles=";
    private static final String PAGE = "https://en.wikipedia.org/wiki/";
    private static final String USER_AGENT = "manageapp-video/1.0";
    // короче — заготовка статьи, рассказывать не по чему
    private static final int MIN_CHARS = 1500;

    // десяток запросов подряд Википедия обрывает ответом 429
    private static final long PAUSE_MS = 1_000;
    private static final long TOO_MANY_PAUSE_MS = 10_000;

    private final SourceHttpClient http;
    private final ObjectMapper objectMapper;

    public record Article(String title, String url, String text) {
    }

    /** @return статья или null, если её нет или она слишком короткая */
    public Article findArticleOrNull(String title) throws IOException {
        // ИИ иногда даёт ссылку на раздел: «Статья#Раздел»
        int section = title.indexOf('#');
        String page = section > 0 ? title.substring(0, section) : title;
        String url = API + URLEncoder.encode(page, StandardCharsets.UTF_8);
        sleep(PAUSE_MS);
        try {
            return parseOrNull(http.get(url, USER_AGENT, Map.of()));
        } catch (HttpStatusException e) {
            if (e.getStatusCode() != 429) throw e;
            sleep(TOO_MANY_PAUSE_MS);
            return parseOrNull(http.get(url, USER_AGENT, Map.of()));
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    Article parseOrNull(String json) throws IOException {
        JsonNode page = objectMapper.readTree(json).path("query").path("pages").path(0);
        String text = page.path("extract").asText("").trim();
        String title = page.path("title").asText("");
        if (title.isBlank() || text.length() < MIN_CHARS) return null;
        String url = PAGE + URLEncoder.encode(title.replace(' ', '_'), StandardCharsets.UTF_8);
        return new Article(title, url, TextUtils.truncate(text, ArticleTextExtractor.MAX_CHARS));
    }
}
