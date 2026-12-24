package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.telegram.ChannelPosterTelegramBot;
import com.kuklin.manageapp.bots.channelposter.telegram.handlers.VideoPosterUpdateHandler;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import com.kuklin.manageapp.common.TestJson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VideoPosterUpdateHandlerTest {
    private static final long CHAT = 5L;

    private final ChannelPosterTelegramBot bot = mock(ChannelPosterTelegramBot.class);
    private final VideoProjectRepository repository = mock(VideoProjectRepository.class);
    private final VideoPipeline pipeline = mock(VideoPipeline.class);
    private final VideoApiTokenService tokenService = mock(VideoApiTokenService.class);
    private final VideoRuleService ruleService = mock(VideoRuleService.class);
    private final ContentSourceService sourceService = mock(ContentSourceService.class);
    private final VideoProperties properties = new VideoProperties();
    private final VideoProjectService projectService =
            new VideoProjectService(repository, mock(VideoLinkRepository.class), TestJson.MAPPER);
    private final VideoPosterUpdateHandler handler = new VideoPosterUpdateHandler(bot, projectService,
            new VideoDeskService(projectService, pipeline, sourceService, properties), pipeline, tokenService, ruleService, sourceService, properties);
    private final VideoProject project = new VideoProject().setId(7L).setTitle("New Coke").setStatus(Status.SUGGESTED);

    @BeforeEach
    void setUp() {
        properties.setLaterAfter(Duration.ofDays(7));
        when(repository.findById(7L)).thenReturn(Optional.of(project));
        when(repository.findForUpdate(7L)).thenReturn(Optional.of(project));
        when(repository.save(any())).thenAnswer(call -> {
            VideoProject p = call.getArgument(0);
            return p.getId() == null ? p.setId(8L) : p;
        });
    }

    private static Message buildMessage(String text, String chatType) {
        Message message = new Message();
        message.setMessageId(1);
        message.setChat(new Chat(CHAT, chatType));
        message.setText(text);
        return message;
    }

    private void press(String cmd) {
        CallbackQuery query = new CallbackQuery();
        query.setData("/video " + cmd + " 7");
        query.setMessage(buildMessage(null, "private"));
        Update update = new Update();
        update.setCallbackQuery(query);
        handler.handle(update, null);
    }

    private void write(String text, String chatType) {
        Update update = new Update();
        update.setMessage(buildMessage(text, chatType));
        handler.handle(update, null);
    }

    // каждый черновик стоит денег: второе нажатие второго не заказывает
    @Test
    void doubleTakeStartsOneDraft() {
        press(VideoMessages.TAKE_CMD);
        press(VideoMessages.TAKE_CMD);

        assertThat(project.getStatus()).isEqualTo(Status.PICKED);
        verify(pipeline, times(1)).startDraft(7L);
        verify(bot).sendReturnedMessage(eq(CHAT), contains("уже в другом статусе"));
    }

    @Test
    void laterHidesTopicForWeek() {
        press(VideoMessages.LATER_CMD);
        assertThat(project.getStatus()).isEqualTo(Status.CANDIDATE);
        assertThat(project.getSuggestAfter()).isAfter(Instant.now().plus(Duration.ofDays(6)));
    }

    @Test
    void okWorksOnlyOnFinalScript() {
        press(VideoMessages.OK_CMD);
        assertThat(project.getStatus()).isEqualTo(Status.SUGGESTED);
        project.setStatus(Status.REVIEW);
        press(VideoMessages.OK_CMD);
        assertThat(project.getStatus()).isEqualTo(Status.APPROVED);
        verifyNoInteractions(pipeline);
    }

    @Test
    void noteReturnsScriptToRework() {
        project.setStatus(Status.REVIEW);
        write("/video 7 финал  короче", "private");
        assertThat(project.getStatus()).isEqualTo(Status.DRAFT);
        assertThat(project.getNote()).isEqualTo("финал  короче");
    }

    @Test
    void ownTopicGoesStraightToDraft() {
        write("/video add https://e.org/a", "private");
        verify(repository).save(argThat(p -> "https://e.org/a".equals(p.getUrl()) && p.getStatus() == Status.PICKED));
        verify(pipeline).startDraft(8L);
    }

    @Test
    void tokenIsSentOnlyToPrivateChat() {
        write("/video token pult", "group");
        verifyNoInteractions(tokenService);
        when(tokenService.issueToken("pult")).thenReturn("KEY");
        write("/video token Pult", "private");
        verify(bot).sendReturnedMessage(eq(CHAT), contains("KEY"));
    }

    @Test
    void sourceButtonTurnsSourceOffAndDoesNotSpoilTaste() {
        ContentSource source = new ContentSource().setId(3L).setName("Лента");
        when(sourceService.findById(3L)).thenReturn(Optional.of(source));
        project.setSourceId(3L);
        press(VideoMessages.SOURCE_CMD);
        verify(sourceService).setActive(source, false);
        assertThat(project.getStatus()).isEqualTo(Status.REJECTED);
        verify(bot).sendReturnedMessage(eq(CHAT), contains("/src on 3"));
    }

    @Test
    void ownScriptIsKeptWordForWord() {
        String text = "Первая строка.\n" + "Повар очень устал. ".repeat(10).trim();
        write("/video write " + text, "private");
        verify(repository).save(argThat(p -> p.isOwnScript() && text.equals(p.getContent())
                && p.getTitle().equals("Первая строка.") && p.getStatus() == Status.PICKED));
        verify(pipeline).startDraft(8L);
    }

    @Test
    void shortOwnScriptIsNotSentToAi() {
        write("/video write чипсы", "private");
        verify(repository, never()).save(any());
        verifyNoInteractions(pipeline);
    }

    @Test
    void rulesAreChangedByCommands() {
        write("/video ban азартные игры", "private");
        verify(ruleService).addBan("азартные игры");
        write("/video focus off", "private");
        verify(ruleService).setFocus(null);
        write("/video unban 4", "private");
        verify(ruleService).removeBan(4L);
        // без текста — только показать, ничего не стирая
        write("/video focus", "private");
        verify(ruleService, times(1)).setFocus(any());
    }
}
