package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.model.source.FetchedItem;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.services.source.SourceFetchService;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import com.kuklin.manageapp.common.TestJson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VideoTopicServiceTest {

    private final ContentSourceService sourceService = mock(ContentSourceService.class);
    private final SourceFetchService fetchService = mock(SourceFetchService.class);
    private final VideoProjectService projectService = mock(VideoProjectService.class);
    private final VideoAiClient aiClient = mock(VideoAiClient.class);
    private final WikipediaClient wikipedia = mock(WikipediaClient.class);
    private final VideoRuleService ruleService = mock(VideoRuleService.class);
    private final VideoSourceText sourceText = mock(VideoSourceText.class);
    private final VideoProperties properties = new VideoProperties();
    private final VideoTopicService service = new VideoTopicService(
            sourceService, fetchService, projectService, aiClient, wikipedia, ruleService, sourceText, properties);

    @BeforeEach
    void setUp() {
        properties.setTopicsPerDay(5);
        properties.setIdeasPerDay(10);
        properties.setMinScore(7);
        properties.setSeconds(60);
        properties.setLaterAfter(Duration.ofDays(7));
    }

    private static VideoProject buildNew(long id) {
        return new VideoProject().setId(id).setTitle("Title " + id).setSummary("s").setStatus(Status.NEW);
    }

    private void rateAs(VideoProject item, String verdict) throws Exception {
        when(projectService.getByStatus(eq(Status.NEW), anyInt())).thenReturn(List.of(item), List.of());
        when(projectService.change(any(), any(), any())).thenAnswer(call -> {
            call.<Consumer<VideoProject>>getArgument(2).accept(item);
            return Optional.of(item);
        });
        when(aiClient.fetchJson(any(), any())).thenReturn(TestJson.MAPPER.readTree(verdict));
        service.rate();
    }

    @Test
    void bannedTopicIsRejectedWhateverTheScore() throws Exception {
        when(ruleService.getBans()).thenReturn(List.of(
                new VideoRule().setId(11L).setText("война"), new VideoRule().setId(12L).setText("алкоголь")));
        VideoProject item = buildNew(1);
        rateAs(item, "{\"items\":[{\"id\":1,\"score\":9,\"ban\":2,\"headline\":\"Пиво\"}]}");
        assertThat(item.getStatus()).isEqualTo(Status.REJECTED);
        assertThat(item.getReason()).isEqualTo("стоп-тема: алкоголь");
    }

    // номера, которого нет, ИИ придумать не должен — но и терять из-за него историю нельзя
    @Test
    void unknownBanNumberIsIgnoredAndFocusIsSaved() throws Exception {
        VideoProject item = buildNew(1);
        rateAs(item, "{\"items\":[{\"id\":1,\"score\":9,\"ban\":5,\"focus\":false}]}");
        assertThat(item.getStatus()).isEqualTo(Status.CANDIDATE);
        assertThat(item.getInFocus()).isFalse();
    }

    private VideoProject checkAs(String text, String verdict) throws Exception {
        VideoProject item = buildNew(1).setStatus(Status.CANDIDATE).setScore(9).setPitch("анонс");
        when(projectService.getUnchecked(anyInt())).thenReturn(List.of(item));
        when(projectService.change(any(), any(), any())).thenAnswer(call -> {
            call.<Consumer<VideoProject>>getArgument(2).accept(item);
            return Optional.of(item);
        });
        when(sourceText.getTextOrNull(item)).thenReturn(text);
        when(aiClient.fetchJson(any(), any())).thenReturn(TestJson.MAPPER.readTree(verdict));
        service.checkTexts();
        return item;
    }

    @Test
    void grimStoryIsDroppedByFullText() throws Exception {
        VideoProject item = checkAs("текст", "{\"grim\":true,\"score\":9,\"reason\":\"самоубийство\"}");
        assertThat(item.getStatus()).isEqualTo(Status.REJECTED);
        assertThat(item.getReason()).isEqualTo("мрачная история: самоубийство");
    }

    @Test
    void goodStoryKeepsTextAndGetsHonestPitch() throws Exception {
        VideoProject item = checkAs("полный текст", "{\"grim\":false,\"score\":8,\"pitch\":\"как было\"}");
        assertThat(item.getStatus()).isEqualTo(Status.CANDIDATE);
        assertThat(item.isTextChecked()).isTrue();
        assertThat(item.getContent()).isEqualTo("полный текст");
        assertThat(item.getPitch()).isEqualTo("как было");
    }

    // ИИ ответил не то — тему не показываем и не теряем
    @Test
    void brokenVerdictLeavesTopicUnchecked() throws Exception {
        VideoProject item = checkAs("текст", "{}");
        assertThat(item.isTextChecked()).isFalse();
        assertThat(item.getStatus()).isEqualTo(Status.CANDIDATE);
    }

    @Test
    void viewsReachRatingWhenThereAreEnough() throws Exception {
        List<VideoProject> published = List.of(buildNew(5), buildNew(6), buildNew(7));
        when(projectService.getLatest(eq(java.util.EnumSet.of(Status.PUBLISHED)), anyInt())).thenReturn(published);
        when(projectService.getViews(any())).thenReturn(java.util.Map.of(5L, 10L, 6L, 900L, 7L, 50L));
        rateAs(buildNew(1), "{\"items\":[]}");
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(aiClient).fetchJson(prompt.capture(), any());
        assertThat(prompt.getValue()).contains("- Title 6 — 900\n- Title 7 — 50\n- Title 5 — 10");
    }

    @Test
    void archiveIsReadPageByPageUntilItEnds() throws Exception {
        properties.setIdeasPerDay(0);
        ContentSource source = new ContentSource().setId(3L).setName("c").setArchivePage(4);
        List<FetchedItem> fresh = List.of(new FetchedItem().setExternalId("new"));
        List<FetchedItem> old = List.of(new FetchedItem().setExternalId("old"));
        when(sourceService.getActive(ContentSource.Purpose.VIDEO)).thenReturn(List.of(source));
        when(fetchService.preview(source)).thenReturn(fresh);
        when(fetchService.fetchArchivePage(source, 4, fresh)).thenReturn(old, List.of());
        when(projectService.saveNew(3L, "c", old)).thenReturn(1);

        assertThat(service.collect()).isEqualTo(1);
        verify(sourceService).setArchivePage(source, 5);
        service.collect();
        verify(sourceService).setArchivePage(source, null);
    }

    @Test
    void ratesTopicsAndSkipsWeakOnes() throws Exception {
        VideoProject good = buildNew(1), weak = buildNew(2), silent = buildNew(3);
        List<VideoProject> items = List.of(good, weak, silent);
        when(projectService.getByStatus(eq(Status.NEW), anyInt())).thenReturn(items, List.of());
        when(projectService.change(any(), any(), any())).thenAnswer(call -> {
            VideoProject p = items.get(((Long) call.getArgument(0)).intValue() - 1);
            call.<Consumer<VideoProject>>getArgument(2).accept(p);
            return Optional.of(p);
        });
        when(aiClient.fetchJson(any(), any())).thenReturn(TestJson.MAPPER.readTree("""
                {"items":[{"id":1,"score":12,"reason":"сюжет","headline":"Кола","pitch":"История"},
                          {"id":2,"score":4,"reason":"рецепт"}]}"""));

        assertThat(service.rate()).isEqualTo(1);

        assertThat(good.getStatus()).isEqualTo(Status.CANDIDATE);
        assertThat(good.getScore()).isEqualTo(10);
        assertThat(good.getHeadline()).isEqualTo("Кола");
        assertThat(weak.getStatus()).isEqualTo(Status.REJECTED);
        assertThat(silent.getStatus()).isEqualTo(Status.REJECTED);
    }

    @Test
    void brokenAnswerLeavesTopicsNew() throws Exception {
        when(projectService.getByStatus(eq(Status.NEW), anyInt())).thenReturn(List.of(buildNew(1)));
        when(aiClient.fetchJson(any(), any())).thenReturn(TestJson.MAPPER.readTree("{\"answer\":1}"));

        assertThat(service.rate()).isZero();
        verify(projectService, never()).change(any(), any(), any());
        verify(aiClient, times(1)).fetchJson(any(), any());
    }

    @Test
    void ideasWithoutArticleAndPromptExamplesAreDropped() throws Exception {
        when(aiClient.fetchCreativeJson(any(), any())).thenReturn(TestJson.MAPPER.readTree("""
                {"items":[{"wiki":"New Coke","pitch":"Вернули"},{"wiki":"Emu War","pitch":"Птицы"},{"wiki":"Made Up Story","pitch":"x"},{"pitch":"без статьи"}]}"""));
        when(wikipedia.findArticleOrNull("New Coke"))
                .thenReturn(new WikipediaClient.Article("New Coke", "https://en.wikipedia.org/wiki/New_Coke", "text"));

        when(wikipedia.findArticleOrNull("Emu War"))
                .thenReturn(new WikipediaClient.Article("Emu War", "https://en.wikipedia.org/wiki/Emu_War", "text"));

        service.collectIdeas();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<FetchedItem>> saved = ArgumentCaptor.forClass(List.class);
        verify(projectService).saveNew(isNull(), any(), saved.capture());
        assertThat(saved.getValue()).extracting(FetchedItem::getExternalId).containsExactly("wiki:Emu War");
    }

    @Test
    void brokenFeedDoesNotStopOthers() throws Exception {
        properties.setIdeasPerDay(0);
        ContentSource broken = new ContentSource().setId(1L).setName("a"), fine = new ContentSource().setId(2L).setName("b");
        when(sourceService.getActive(ContentSource.Purpose.VIDEO)).thenReturn(List.of(broken, fine));
        when(fetchService.preview(broken)).thenThrow(new IllegalStateException("403"));
        when(fetchService.preview(fine)).thenReturn(List.of(new FetchedItem().setExternalId("1")));
        when(projectService.saveNew(eq(2L), eq("b"), any())).thenReturn(1);

        assertThat(service.collect()).isEqualTo(1);
        verify(sourceService).markFailure(eq(broken), any());
        verify(sourceService).markSuccess(fine);
    }
}
