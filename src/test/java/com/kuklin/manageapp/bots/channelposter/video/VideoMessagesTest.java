package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class VideoMessagesTest {

    private static VideoProject build(Status status) {
        return new VideoProject().setId(7L).setTitle("A <b> & \"c\"").setUrl("https://e.org/?a=1&b=2").setStatus(status);
    }

    @Test
    void escapesTextsFromSourcesAndAi() {
        assertThat(VideoMessages.buildTopic(build(Status.SUGGESTED)))
                .contains("A &lt;b&gt; &amp; &quot;c&quot;", "href=\"https://e.org/?a=1&amp;b=2\"");
        assertThat(VideoMessages.buildReview(build(Status.REVIEW), VideoCards.buildFull()).get(2))
                .contains("год &lt;1985&gt;", "Кола, которую вернули", "The Coke that came back");
    }

    @ParameterizedTest
    @EnumSource(Status.class)
    void everyStatusHasNameAndShortButtonData(Status status) {
        assertThat(VideoMessages.getStatusName(status)).isNotBlank();
        var keyboard = VideoMessages.buildKeyboardOrNull(build(status).setId(Long.MAX_VALUE));
        if (keyboard == null) return;
        // Telegram принимает до 64 байт
        keyboard.getKeyboard().forEach(row -> row.forEach(b -> assertThat(b.getCallbackData()).hasSizeLessThan(65)));
    }
}
