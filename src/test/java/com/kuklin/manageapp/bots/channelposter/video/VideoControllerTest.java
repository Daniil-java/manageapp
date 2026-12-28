package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import com.kuklin.manageapp.common.TestJson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VideoControllerTest {

    private final VideoProjectRepository repository = mock(VideoProjectRepository.class);
    private final VideoLinkRepository linkRepository = mock(VideoLinkRepository.class);
    private final VideoApiTokenService tokenService = mock(VideoApiTokenService.class);
    private final VideoNotifier notifier = mock(VideoNotifier.class);
    private final VideoProject project = new VideoProject().setId(7L).setTitle("New Coke");
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(tokenService.isValid("good")).thenReturn(true);
        when(repository.findById(7L)).thenReturn(Optional.of(project));
        when(repository.findForUpdate(7L)).thenReturn(Optional.of(project));
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));
        mvc = MockMvcBuilders.standaloneSetup(new VideoController(tokenService,
                        new VideoProjectService(repository, linkRepository, TestJson.MAPPER), notifier))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(TestJson.MAPPER)).build();
    }

    private MockHttpServletRequestBuilder withBody(MockHttpServletRequestBuilder request, Object body) throws Exception {
        return request.header(VideoController.TOKEN_HEADER, "good")
                .contentType(MediaType.APPLICATION_JSON).content(TestJson.MAPPER.writeValueAsString(body));
    }

    @Test
    void everyRequestNeedsToken() throws Exception {
        String card = TestJson.MAPPER.writeValueAsString(VideoCards.buildFull());
        project.setStatus(Status.DRAFT);
        for (MockHttpServletRequestBuilder request : List.of(
                get("/video/projects?status=DRAFT"), get("/video/projects/7"),
                put("/video/projects/7/final").contentType(MediaType.APPLICATION_JSON).content(card),
                post("/video/projects/7/status").contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"READY\"}"),
                post("/video/projects/7/links").contentType(MediaType.APPLICATION_JSON).content("{}"))) {
            mvc.perform(request.header(VideoController.TOKEN_HEADER, "bad")).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(repository);
    }

    @Test
    void finalScriptGoesToAdmin() throws Exception {
        project.setStatus(Status.DRAFT).setNote("короче");

        mvc.perform(withBody(put("/video/projects/7/final"), VideoCards.buildFull()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVIEW"))
                .andExpect(jsonPath("$.finalCard.ru.titles[0]").value("Кола, которую вернули"));

        assertThat(project.getNote()).isNull();
        verify(notifier).sendReview(any(), any());
    }

    @Test
    void incompleteFinalIsRejected() throws Exception {
        project.setStatus(Status.DRAFT);
        mvc.perform(withBody(put("/video/projects/7/final"), java.util.Map.of("title", "x")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("нет сцен"));
    }

    // платная озвучка — только после кнопки админа
    @Test
    void programCannotApproveOrSkipApproval() throws Exception {
        project.setStatus(Status.REVIEW);
        mvc.perform(withBody(post("/video/projects/7/status"), new VideoController.StatusRequest(Status.APPROVED)))
                .andExpect(status().isBadRequest());
        mvc.perform(withBody(post("/video/projects/7/status"), new VideoController.StatusRequest(Status.IN_WORK)))
                .andExpect(status().isConflict());
        assertThat(project.getStatus()).isEqualTo(Status.REVIEW);
    }

    @Test
    void linkPublishesReadyVideo() throws Exception {
        project.setStatus(Status.READY);
        mvc.perform(withBody(post("/video/projects/7/links"),
                        new VideoController.Link("youtube", "ru", "Канал", "https://youtu.be/1", null, null)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PUBLISHED"));
        verify(linkRepository).save(any());

        mvc.perform(withBody(post("/video/projects/7/links"),
                        new VideoController.Link("youtube", "ru", "Канал", "javascript:1", null, null)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownProjectIsNotFound() throws Exception {
        mvc.perform(get("/video/projects/8").header(VideoController.TOKEN_HEADER, "good")).andExpect(status().isNotFound());
    }
}
