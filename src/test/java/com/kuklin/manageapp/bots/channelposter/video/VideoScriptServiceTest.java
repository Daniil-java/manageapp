package com.kuklin.manageapp.bots.channelposter.video;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kuklin.manageapp.bots.channelposter.components.source.ArticleTextExtractor;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import com.kuklin.manageapp.common.TestJson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VideoScriptServiceTest {

    private final VideoProjectRepository repository = mock(VideoProjectRepository.class);
    private final VideoProjectService projectService =
            new VideoProjectService(repository, mock(VideoLinkRepository.class), TestJson.MAPPER);
    private final VideoAiClient aiClient = mock(VideoAiClient.class);
    private final ArticleTextExtractor extractor = mock(ArticleTextExtractor.class);
    private final VideoProperties properties = new VideoProperties();
    private final VideoScriptService service =
            new VideoScriptService(projectService, aiClient, new VideoSourceText(extractor), properties, TestJson.MAPPER);

    private final VideoProject project = new VideoProject()
            .setId(7L).setTitle("New Coke").setUrl("https://e.org/coke").setStatus(Status.PICKED);

    @BeforeEach
    void setUp() {
        properties.setSeconds(60);
        when(repository.findById(7L)).thenReturn(Optional.of(project));
        when(repository.findForUpdate(7L)).thenReturn(Optional.of(project));
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private void answerWith(Consumer<ObjectNode> editScript) throws Exception {
        ObjectNode full = TestJson.MAPPER.valueToTree(VideoCards.buildFull());
        ObjectNode script = full.deepCopy();
        script.remove(java.util.List.of("ru", "en", "music"));
        script.putArray("sources").add("https://made-up.example");
        editScript.accept(script);
        when(aiClient.fetchCreativeJson(any(), eq("video script"))).thenReturn(script);
        when(aiClient.fetchCreativeJson(any(), eq("video pack"))).thenReturn(full);
        when(aiClient.fetchJson(any(), eq("video story"))).thenReturn(TestJson.MAPPER.readTree(
                "{\"facts\":[{\"fact\":\"правда\",\"quote\":\"Текст, статьи!\"},{\"fact\":\"выдумка\",\"quote\":\"такого нет\"}]}"));
        when(aiClient.fetchJson(any(), eq("video script edit"))).thenReturn(TestJson.MAPPER.readTree("{\"problems\":[]}"));
    }

    @Test
    void inventedFactsDoNotReachScript() throws Exception {
        when(extractor.extract("https://e.org/coke")).thenReturn("Вот текст статьи целиком");
        answerWith(script -> { });

        service.writeDraft(7L);

        verify(aiClient).fetchCreativeJson(argThat(p -> p.contains("правда") && !p.contains("выдумка")), eq("video script"));
        assertThat(projectService.parseCardOrNull(project.getDraft()).doubts()).contains("Нет в источнике: выдумка");
    }

    @Test
    void editorReplacesScenes() throws Exception {
        answerWith(script -> { });
        when(aiClient.fetchJson(any(), eq("video script edit"))).thenReturn(TestJson.MAPPER.readTree(
                "{\"scenes\":[{\"visual\":\"v\",\"ru\":\"Лучше.\",\"en\":\"Better.\"}],\"doubts\":[\"спорно\"]}"));

        service.writeDraft(7L);

        VideoCard card = projectService.parseCardOrNull(project.getDraft());
        assertThat(card.buildRuText()).isEqualTo("Лучше.");
        assertThat(card.doubts()).contains("спорно");
    }

    @Test
    void buildsCardFromTwoAnswersWithRealSource() throws Exception {
        when(extractor.extract("https://e.org/coke")).thenReturn("текст статьи");
        answerWith(script -> { });

        assertThat(service.writeDraft(7L)).isPresent();

        assertThat(project.getStatus()).isEqualTo(Status.DRAFT);
        assertThat(project.getContent()).isEqualTo("текст статьи");
        VideoCard card = projectService.parseCardOrNull(project.getDraft());
        assertThat(card.scenes()).hasSize(2);
        assertThat(card.ru().titles()).containsExactly("Кола, которую вернули");
        assertThat(card.sources()).containsExactly("https://e.org/coke");
    }

    @Test
    void russianInEnglishTextIsFixed() throws Exception {
        answerWith(script -> ((ObjectNode) script.path("scenes").path(1)).put("en", "The kid бы был"));
        ObjectNode fixed = TestJson.MAPPER.valueToTree(VideoCards.buildFull());
        when(aiClient.fetchCreativeJson(any(), eq("video script fix"))).thenReturn(fixed);

        service.writeDraft(7L);

        VideoCard card = projectService.parseCardOrNull(project.getDraft());
        assertThat(card.buildEnText()).contains("And it came back.").doesNotContain("бы");
        assertThat(card.doubts()).containsExactly("год <1985>");
        verify(aiClient, times(1)).fetchCreativeJson(any(), eq("video script fix"));
    }

    @Test
    void longScriptIsKeptWithNoteWhenFixDoesNotHelp() throws Exception {
        String longText = "слово ".repeat(200);
        answerWith(script -> ((ObjectNode) script.path("scenes").path(0)).put("ru", longText));
        ObjectNode still = TestJson.MAPPER.valueToTree(VideoCards.buildFull());
        ((ObjectNode) still.path("scenes").path(0)).put("ru", longText);
        when(aiClient.fetchCreativeJson(any(), eq("video script fix"))).thenReturn(still);

        service.writeDraft(7L);

        assertThat(project.getStatus()).isEqualTo(Status.DRAFT);
        assertThat(projectService.parseCardOrNull(project.getDraft()).doubts()).anyMatch(d -> d.contains("слишком длинный"));
        verify(aiClient, times(2)).fetchCreativeJson(contains("Сцена 1: сейчас 200"), eq("video script fix"));
    }

    @Test
    void incompleteScriptIsRetriedAndThenFails() throws Exception {
        answerWith(script -> ((ObjectNode) script.path("scenes").path(1)).remove("en"));

        service.writeDraft(7L);
        assertThat(project.getStatus()).isEqualTo(Status.PICKED);
        assertThat(project.getLastError()).contains("сцена 2");

        service.writeDraft(7L);
        service.writeDraft(7L);
        assertThat(project.getStatus()).isEqualTo(Status.FAILED);

        assertThat(service.writeDraft(7L)).isEmpty();
        verify(aiClient, times(3)).fetchCreativeJson(any(), eq("video script"));
    }

    private void answerOwnWith(String firstLine) throws Exception {
        project.setOwnScript(true).setUrl(null).setContent("Все сошли с ума.\nИ — вернули!");
        ObjectNode full = TestJson.MAPPER.valueToTree(VideoCards.buildFull());
        ObjectNode script = full.deepCopy();
        ((ObjectNode) script.path("scenes").path(0)).put("ru", firstLine);
        when(aiClient.fetchCreativeJson(any(), eq("video own script"))).thenReturn(script);
        when(aiClient.fetchCreativeJson(any(), eq("video pack"))).thenReturn(full);
        service.writeDraft(7L);
    }

    @Test
    void ownScriptIsOnlySplitAndTranslated() throws Exception {
        answerOwnWith("Все сошли с ума.");
        assertThat(project.getStatus()).isEqualTo(Status.DRAFT);
        assertThat(project.getDisplayTitle()).isEqualTo("Новая кола");
        assertThat(projectService.parseCardOrNull(project.getDraft()).doubts()).containsExactly("год <1985>");
        verify(aiClient, never()).fetchCreativeJson(any(), eq("video script"));
        verifyNoInteractions(extractor);
        verify(aiClient, never()).fetchJson(any(), any());
    }

    @Test
    void rewrittenOwnScriptIsMarked() throws Exception {
        answerOwnWith("Американцы внезапно и очень сильно разозлились на компанию.");
        assertThat(projectService.parseCardOrNull(project.getDraft()).doubts()).anyMatch(d -> d.contains("изменил текст автора"));
    }
}
