package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.components.source.TextUtils;
import com.kuklin.manageapp.common.telegram.Command;
import com.kuklin.manageapp.common.telegram.TelegramBot;
import com.kuklin.manageapp.common.telegram.keyboard.TelegramKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;

import java.util.List;

/** Тексты и кнопки конвейера роликов в боте канала. */
public final class VideoMessages {

    public static final String TAKE_CMD = "TAKE";
    public static final String NO_CMD = "NO";
    public static final String LATER_CMD = "LATER";
    public static final String OK_CMD = "OK";
    public static final String REWORK_CMD = "REWORK";
    public static final String RETRY_CMD = "RETRY";
    public static final String DROP_CMD = "DROP";
    public static final String SOURCE_CMD = "SRC";

    // лимит Telegram — 4096, запас на разметку
    private static final int MAX_BODY = 3300;

    private VideoMessages() {
    }

    public static String buildTopic(VideoProject project) {
        StringBuilder sb = new StringBuilder("🎬 <b>").append(escape(project.getDisplayTitle())).append("</b>");
        if (project.getScore() != null) sb.append(" · ").append(project.getScore()).append("/10");
        if (!TextUtils.isBlank(project.getPitch())) sb.append("\n\n").append(escape(project.getPitch()));
        if (!TextUtils.isBlank(project.getReason())) {
            sb.append("\n\n<i>").append(escape(project.getReason())).append("</i>");
        }
        sb.append("\n\n#").append(project.getId()).append(" · ").append(buildSource(project));
        return sb.toString();
    }

    public static String buildDraft(VideoProject project, VideoCard card) {
        return "📝 Черновик <b>#" + project.getId() + " " + escape(project.getDisplayTitle()) + "</b>\n\n"
                + escape(TextUtils.truncate(card.buildRuText(), MAX_BODY))
                + (card.doubts().isEmpty() ? "" : "\n\n⚠️ Проверить фактов: " + card.doubts().size())
                + "\n\nДальше сценарий доводит Claude. Замечание: <code>/video " + project.getId() + " текст</code>";
    }

    /** Финальный сценарий — тремя сообщениями: русский, английский, упаковка. Кнопки — под последним. */
    public static List<String> buildReview(VideoProject project, VideoCard card) {
        String title = "<b>#" + project.getId() + " " + escape(project.getDisplayTitle()) + "</b>";
        return List.of(
                "🎙 Финальный сценарий " + title + "\n\n" + escape(TextUtils.truncate(card.buildRuText(), MAX_BODY)),
                "🇬🇧 " + title + "\n\n" + escape(TextUtils.truncate(card.buildEnText(), MAX_BODY)),
                TextUtils.truncate(buildPack(card), MAX_BODY)
                        + "\n\nПосле «Ок» начнётся платная озвучка и сборка.");
    }

    private static String buildPack(VideoCard card) {
        StringBuilder sb = new StringBuilder("📦 Названия:");
        card.ru().titles().forEach(t -> sb.append("\n• ").append(escape(t)));
        card.en().titles().forEach(t -> sb.append("\n• ").append(escape(t)));
        if (card.music() != null) sb.append("\n\n🎵 ").append(escape(card.music().mood()));
        if (!card.doubts().isEmpty()) {
            sb.append("\n\n⚠️ Под вопросом:");
            card.doubts().forEach(d -> sb.append("\n• ").append(escape(d)));
        }
        return sb.toString();
    }

    /** Кнопки по статусу: чего сейчас можно сделать с роликом. null — ничего. */
    public static InlineKeyboardMarkup buildKeyboardOrNull(VideoProject project) {
        Long id = project.getId();
        return switch (project.getStatus()) {
            case CANDIDATE, SUGGESTED -> {
                TelegramKeyboard.TelegramKeyboardBuilder keyboard = TelegramKeyboard.builder()
                        .row(TelegramKeyboard.button("✅ Берём", buildData(TAKE_CMD, id)),
                                TelegramKeyboard.button("👎 Не то", buildData(NO_CMD, id)),
                                TelegramKeyboard.button("🕒 Потом", buildData(LATER_CMD, id)));
                if (project.getSourceId() != null) {
                    keyboard.row(TelegramKeyboard.button("🚫 Отключить источник", buildData(SOURCE_CMD, id)));
                }
                yield keyboard.build();
            }
            case REJECTED, DECLINED -> TelegramKeyboard.builder()
                    .row(TelegramKeyboard.button("✅ Всё-таки берём", buildData(TAKE_CMD, id)))
                    .build();
            case FAILED -> TelegramKeyboard.builder()
                    .row(TelegramKeyboard.button("🔁 Ещё раз", buildData(RETRY_CMD, id)),
                            TelegramKeyboard.button("🗑 Убрать", buildData(DROP_CMD, id)))
                    .build();
            case DRAFT -> TelegramKeyboard.builder()
                    .row(TelegramKeyboard.button("🔁 Переписать", buildData(RETRY_CMD, id)),
                            TelegramKeyboard.button("🗑 Убрать", buildData(DROP_CMD, id)))
                    .build();
            case REVIEW -> TelegramKeyboard.builder()
                    .row(TelegramKeyboard.button("✅ Ок", buildData(OK_CMD, id)),
                            TelegramKeyboard.button("✏️ Доработать", buildData(REWORK_CMD, id)))
                    .row(TelegramKeyboard.button("🗑 Убрать", buildData(DROP_CMD, id)))
                    .build();
            default -> null;
        };
    }

    public static String getStatusName(VideoProject.Status status) {
        return switch (status) {
            case NEW -> "ждёт оценки";
            case REJECTED -> "ИИ отсеял";
            case CANDIDATE -> "в запасе";
            case SUGGESTED -> "предложена";
            case DECLINED -> "отказ";
            case PICKED -> "пишу черновик";
            case FAILED -> "черновик не вышел";
            case DRAFT -> "черновик, доводит Claude";
            case REVIEW -> "ждёт твоего «Ок»";
            case APPROVED -> "одобрен";
            case IN_WORK -> "собирается";
            case READY -> "готов, ждёт Пульт";
            case PUBLISHED -> "опубликован";
        };
    }

    private static String buildSource(VideoProject project) {
        String name = escape(project.getSourceName() == null ? "источник" : project.getSourceName());
        if (project.getUrl() == null) return name;
        return "<a href=\"" + escape(project.getUrl()) + "\">" + name + "</a>";
    }

    private static String buildData(String cmd, Long id) {
        return Command.POSTER_VIDEO.getCommandText() + TelegramBot.DEFAULT_DELIMETER + cmd
                + TelegramBot.DEFAULT_DELIMETER + id;
    }

    public static String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
