package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.components.source.ArticleTextExtractor;
import com.kuklin.manageapp.bots.channelposter.components.source.TextUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Полный текст истории: сохранённый, со страницы источника или хотя бы анонс. */
@Component
@RequiredArgsConstructor
public class VideoSourceText {

    // столько текста уже достаточно, страницу не скачиваем
    private static final int ENOUGH_CONTENT_CHARS = 1500;

    private final ArticleTextExtractor extractor;

    /** null — о теме известно только название. */
    public String getTextOrNull(VideoProject project) {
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
