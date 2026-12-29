package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.video.VideoDeskService.Action;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import com.kuklin.manageapp.common.TestJson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VideoDeskControllerTest {

    private static final Instant CHANGED = Instant.parse("2026-12-24T10:00:00.123456Z");

    private final VideoProjectRepository repository = mock(VideoProjectRepository.class);
    private final VideoLinkRepository linkRepository = mock(VideoLinkRepository.class);
    private final VideoApiTokenRepository tokenRepository = mock(VideoApiTokenRepository.class);
    private final ContentSourceService sourceService = mock(ContentSourceService.class);
    private final VideoRuleService ruleService = mock(VideoRuleService.class);
    private final VideoPipeline pipeline = mock(VideoPipeline.class);
    private final VideoProperties properties = new VideoProperties();
    private final VideoProjectService projectService =
            new VideoProjectService(repository, linkRepository, TestJson.MAPPER);
    private final VideoProject project = new VideoProject().setId(7L).setTitle("New Coke").setUpdated(CHANGED);
    private String owner;
    private String claude;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        properties.setLaterAfter(Duration.ofDays(7));
        VideoApiTokenService tokens = new VideoApiTokenService(tokenRepository);
        owner = issue(tokens, "pult");
        claude = issue(tokens, "claude");
        when(repository.findById(7L)).thenReturn(Optional.of(project));
        when(repository.findForUpdate(7L)).thenReturn(Optional.of(project));
        when(repository.save(any())).thenAnswer(call -> {
            VideoProject p = call.getArgument(0);
            return p.getId() == null ? p.setId(8L) : p;
        });
        mvc = MockMvcBuilders.standaloneSetup(new VideoDeskController(tokens, projectService,
                        new VideoDeskService(projectService, pipeline, sourceService, properties),
                        ruleService, sourceService, pipeline))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(TestJson.MAPPER)).build();
    }

    // хеш наружу не виден — берём тот, что сервис сохранил
    private String issue(VideoApiTokenService tokens, String name) {
        String token = tokens.issueToken(name);
        ArgumentCaptor<VideoApiToken> saved = ArgumentCaptor.forClass(VideoApiToken.class);
        verify(tokenRepository, atLeastOnce()).save(saved.capture());
        when(tokenRepository.findByTokenHash(saved.getValue().getTokenHash())).thenReturn(Optional.of(saved.getValue()));
        return token;
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        return mvc.perform(request.header(VideoController.TOKEN_HEADER, token)
                .contentType(MediaType.APPLICATION_JSON).content(TestJson.MAPPER.writeValueAsString(body)));
    }

    private ResultActions act(Action action) throws Exception {
        return send(post("/video/desk/projects/7/actions"), owner, new VideoDeskController.ActionRequest(action));
    }

    // «Ок» запускает платную озвучку: у программы без имени pult такого права нет
    @Test
    void onlyPultKeyMayApprove() throws Exception {
        project.setStatus(Status.REVIEW);
        Object ok = new VideoDeskController.ActionRequest(Action.OK);
        send(post("/video/desk/projects/7/actions"), claude, ok).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").exists());
        send(post("/video/desk/projects/7/actions"), "bad", ok).andExpect(status().isUnauthorized());
        assertThat(project.getStatus()).isEqualTo(Status.REVIEW);

        act(Action.OK).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void everyDeskRequestIsClosedForOtherKeys() throws Exception {
        VideoDeskController.TextRequest text = new VideoDeskController.TextRequest("x");
        for (MockHttpServletRequestBuilder request : List.of(
                get("/video/desk/projects"), get("/video/desk/projects/hidden"), post("/video/desk/projects/7/note"),
                put("/video/desk/projects/7/card"), post("/video/desk/topics"), post("/video/desk/scripts"),
                post("/video/desk/run"), get("/video/desk/settings"), put("/video/desk/settings/focus"),
                post("/video/desk/settings/bans"), delete("/video/desk/settings/bans/1"),
                put("/video/desk/settings/sources/1"))) {
            send(request, claude, text).andExpect(status().isForbidden());
        }
        verifyNoInteractions(repository, ruleService, sourceService, pipeline);
    }

    @Test
    void takeStartsOneDraftAndSecondPressConflicts() throws Exception {
        project.setStatus(Status.CANDIDATE);
        act(Action.TAKE).andExpect(status().isOk());
        act(Action.TAKE).andExpect(status().isConflict()).andExpect(jsonPath("$.error").exists());
        verify(pipeline, times(1)).startDraft(7L);
    }

    @Test
    void sourceIsTurnedOffTogetherWithTopic() throws Exception {
        ContentSource source = new ContentSource().setId(3L);
        when(sourceService.findById(3L)).thenReturn(Optional.of(source));
        project.setStatus(Status.SUGGESTED).setSourceId(3L);
        act(Action.SRC).andExpect(status().isOk());
        verify(sourceService).setActive(source, false);
        assertThat(project.getStatus()).isEqualTo(Status.REJECTED);
    }

    private ResultActions saveCard(Instant seen, VideoCard card) throws Exception {
        return send(put("/video/desk/projects/7/card"), owner, new VideoDeskController.CardRequest(seen, card));
    }

    private static VideoCard buildEdited() {
        VideoCard card = VideoCards.buildFull();
        VideoCard.Pack ru = new VideoCard.Pack(List.of("Моё название"), "о", "т", "тг", List.of("#я"), "Я");
        return new VideoCard(card.title(), card.hero(), card.conflict(), card.twist(),
                List.of(new VideoCard.Scene("дом", "Моя фраза.", "My line.")), ru, card.en(), card.music(), card.sources(), card.doubts());
    }

    @Test
    void draftIsEditedAndMarkedForClaude() throws Exception {
        project.setStatus(Status.DRAFT).setDraft(projectService.buildCardJson(VideoCards.buildFull()));
        saveCard(CHANGED.minusNanos(456_000), buildEdited()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
        assertThat(projectService.parseCardOrNull(project.getDraft()).buildRuText()).isEqualTo("Моя фраза.");
        assertThat(project.getNote()).contains("не переписывать");
    }

    // голос уже записан: сцены в карточке должны ему соответствовать
    @Test
    void afterVoiceOnlyTitlesChange() throws Exception {
        project.setStatus(Status.READY).setFinalCard(projectService.buildCardJson(VideoCards.buildFull()));
        saveCard(CHANGED, buildEdited()).andExpect(status().isOk());
        VideoCard saved = projectService.parseCardOrNull(project.getFinalCard());
        assertThat(saved.ru().titles()).containsExactly("Моё название");
        assertThat(saved.scenes()).isEqualTo(VideoCards.buildFull().scenes());
    }

    @Test
    void outdatedOrBrokenCardIsNotSaved() throws Exception {
        String before = projectService.buildCardJson(VideoCards.buildFull());
        project.setStatus(Status.REVIEW).setFinalCard(before);
        saveCard(CHANGED.minusSeconds(5), buildEdited()).andExpect(status().isConflict());
        saveCard(CHANGED, new VideoCard("x", null, null, null, null, null, null, null, null, null))
                .andExpect(status().isBadRequest());
        assertThat(project.getFinalCard()).isEqualTo(before);
    }

    @Test
    void ownTopicAndScriptGoToWork() throws Exception {
        send(post("/video/desk/topics"), owner, new VideoDeskController.TextRequest(" чипсы "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("чипсы"));
        send(post("/video/desk/scripts"), owner, new VideoDeskController.TextRequest("коротко"))
                .andExpect(status().isBadRequest());
        verify(pipeline, times(1)).startDraft(8L);
    }

    @Test
    void postSourcesAreOutOfReach() throws Exception {
        ContentSource news = new ContentSource().setId(1L).setPurpose(ContentSource.Purpose.POST);
        when(sourceService.findById(1L)).thenReturn(Optional.of(news));
        send(put("/video/desk/settings/sources/1"), owner, new VideoDeskController.ActiveRequest(false))
                .andExpect(status().isNotFound());
        verify(sourceService, never()).setActive(any(), anyBoolean());
        verify(sourceService).findById(anyLong());
    }

    @Test
    void statsAreSavedOnLinkOnly() throws Exception {
        VideoLink link = new VideoLink().setProjectId(7L).setUrl("https://youtu.be/1");
        when(linkRepository.findAllByUrl("https://youtu.be/1")).thenReturn(List.of(link));

        mvc.perform(put("/video/desk/stats").header(VideoController.TOKEN_HEADER, owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"https://youtu.be/1\",\"views\":120,\"likes\":7,\"comments\":0}")).andExpect(status().isNoContent());
        mvc.perform(put("/video/desk/stats").header(VideoController.TOKEN_HEADER, owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"https://youtu.be/2\",\"views\":1}")).andExpect(status().isNotFound());
        mvc.perform(put("/video/desk/stats").header(VideoController.TOKEN_HEADER, claude).contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"https://youtu.be/1\",\"views\":1}")).andExpect(status().isForbidden());

        assertThat(link.getViews()).isEqualTo(120);
        verify(repository, never()).save(any());
    }
}
