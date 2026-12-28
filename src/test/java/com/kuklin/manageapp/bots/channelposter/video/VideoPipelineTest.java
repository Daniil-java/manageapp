package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VideoPipelineTest {

    private final VideoProjectService projectService = mock(VideoProjectService.class);
    private final VideoNotifier notifier = mock(VideoNotifier.class);
    private final VideoProperties properties = new VideoProperties();
    private final ContentSourceService sourceService = mock(ContentSourceService.class);
    private final VideoPipeline pipeline = new VideoPipeline(
            mock(VideoTopicService.class), mock(VideoScriptService.class), projectService, sourceService, notifier, properties);

    private static VideoProject build(long id, String source) {
        return new VideoProject().setId(id).setSourceName(source).setTitle("t").setStatus(Status.CANDIDATE);
    }

    @Test
    void oneSourceDoesNotTakeWholeMorning() {
        properties.setTopicsPerDay(3);
        when(projectService.getBestToSuggest(anyInt())).thenReturn(
                List.of(build(1, "A"), build(2, "A"), build(3, "A"), build(4, "B"), build(5, "C")));
        when(notifier.sendTopic(any())).thenReturn(true);

        assertThat(pipeline.suggest()).isEqualTo(3);
        verify(projectService).change(eq(1L), any(), any());
        verify(projectService).change(eq(2L), any(), any());
        verify(projectService).change(eq(4L), any(), any());
        verify(projectService, never()).change(eq(3L), any(), any());
    }

    // Telegram не принял — тема остаётся в запасе и придёт завтра
    @Test
    void unsentTopicStaysCandidate() {
        properties.setTopicsPerDay(3);
        when(projectService.getBestToSuggest(anyInt())).thenReturn(List.of(build(1, "A")));
        assertThat(pipeline.suggest()).isZero();
        verify(projectService, never()).change(any(), any(), any());
    }

    @Test
    void otherTopicsAreLimitedAndDisabledSourceIsSilent() {
        properties.setTopicsPerDay(3);
        properties.setOtherTopicsPerDay(1);
        when(sourceService.getActive(ContentSource.Purpose.VIDEO)).thenReturn(List.of(new ContentSource().setId(10L)));
        when(notifier.sendTopic(any())).thenReturn(true);
        when(projectService.getBestToSuggest(anyInt())).thenReturn(List.of(
                build(1, "off").setSourceId(99L),
                build(2, "A").setSourceId(10L).setInFocus(false), build(3, "B").setInFocus(false),
                build(4, "C").setInFocus(true), build(5, "D")));

        assertThat(pipeline.suggest()).isEqualTo(3);
        for (long id : new long[]{2, 4, 5}) verify(projectService).change(eq(id), any(), any());
        for (long id : new long[]{1, 3}) verify(projectService, never()).change(eq(id), any(), any());
    }
}
