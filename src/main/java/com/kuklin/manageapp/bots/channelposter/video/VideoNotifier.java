package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.telegram.ChannelPosterBotKeyComponent;
import com.kuklin.manageapp.bots.channelposter.telegram.ChannelPosterTelegramBot;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;

import java.util.List;

/** Сообщения о роликах всем админам канала. */
@Component
@RequiredArgsConstructor
public class VideoNotifier {

    private final ChannelPosterTelegramBot bot;
    private final ChannelPosterBotKeyComponent keys;

    /** @return true, если сообщение получил хотя бы один админ */
    public boolean sendTopic(VideoProject project) {
        return send(VideoMessages.buildTopic(project), VideoMessages.buildKeyboardOrNull(project));
    }

    public void sendDraft(VideoProject project, VideoCard card) {
        send(VideoMessages.buildDraft(project, card), VideoMessages.buildKeyboardOrNull(project));
    }

    public void sendReview(VideoProject project, VideoCard card) {
        List<String> messages = VideoMessages.buildReview(project, card);
        for (int i = 0; i < messages.size(); i++) {
            boolean last = i == messages.size() - 1;
            send(messages.get(i), last ? VideoMessages.buildKeyboardOrNull(project) : null);
        }
    }

    public void sendStatus(VideoProject project, String text) {
        send(text + " <b>#" + project.getId() + " " + VideoMessages.escape(project.getDisplayTitle()) + "</b>",
                VideoMessages.buildKeyboardOrNull(project));
    }

    private boolean send(String text, InlineKeyboardMarkup keyboard) {
        boolean sent = false;
        for (Long adminId : keys.getAdminIds()) {
            if (bot.sendReturnedMessage(adminId, text, keyboard, null) != null) sent = true;
        }
        return sent;
    }
}
