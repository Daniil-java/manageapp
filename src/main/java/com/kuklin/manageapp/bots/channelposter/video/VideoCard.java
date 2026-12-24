package com.kuklin.manageapp.bots.channelposter.video;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Карточка ролика: сценарий по сценам на двух языках, тексты для площадок, музыка, источники.
 * Один формат у черновика ИИ и у финального сценария.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VideoCard(
        String title,
        String hero,
        String conflict,
        String twist,
        List<Scene> scenes,
        Pack ru,
        Pack en,
        Music music,
        List<String> sources,
        /** Факты, которые надо перепроверить перед озвучкой. */
        List<String> doubts
) {
    public VideoCard {
        scenes = scenes == null ? List.of() : scenes.stream().filter(Objects::nonNull).toList();
        sources = sources == null ? List.of() : sources.stream().filter(Objects::nonNull).toList();
        doubts = doubts == null ? List.of() : doubts.stream().filter(Objects::nonNull).toList();
    }

    /** Сцена: что на экране и что говорит диктор. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Scene(String visual, String ru, String en) {
    }

    /** Упаковка ролика на одном языке. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Pack(
            List<String> titles,
            String youtubeDescription,
            String tiktokDescription,
            String telegramDescription,
            List<String> hashtags,
            String coverText
    ) {
        public Pack {
            titles = titles == null ? List.of() : titles.stream().filter(t -> !isEmpty(t)).toList();
            hashtags = hashtags == null ? List.of() : hashtags.stream().filter(t -> !isEmpty(t)).toList();
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Music(String mood, String tempo, String changes, String search) {
    }

    /** Та же карточка с другими названиями и описаниями. */
    public VideoCard withPacks(Pack newRu, Pack newEn) {
        return new VideoCard(title, hero, conflict, twist, scenes, newRu, newEn, music, sources, doubts);
    }

    public String buildRuText() {
        return scenes.stream().map(Scene::ru).filter(t -> !isEmpty(t)).collect(Collectors.joining("\n"));
    }

    public String buildEnText() {
        return scenes.stream().map(Scene::en).filter(t -> !isEmpty(t)).collect(Collectors.joining("\n"));
    }

    /** Чего не хватает сценарию. null — всё на месте. */
    public String findScriptProblemOrNull() {
        if (scenes.isEmpty()) return "нет сцен";
        for (int i = 0; i < scenes.size(); i++) {
            Scene scene = scenes.get(i);
            if (isEmpty(scene.ru())) return "сцена " + (i + 1) + ": нет русского текста";
            if (isEmpty(scene.en())) return "сцена " + (i + 1) + ": нет английского текста";
        }
        return null;
    }

    /** Чего не хватает всей карточке. null — всё на месте. */
    public String findProblemOrNull() {
        String problem = findScriptProblemOrNull();
        if (problem != null) return problem;
        if (ru == null || ru.titles().isEmpty()) return "нет русского названия";
        if (en == null || en.titles().isEmpty()) return "нет английского названия";
        return null;
    }

    private static boolean isEmpty(String text) {
        return text == null || text.isBlank();
    }
}
