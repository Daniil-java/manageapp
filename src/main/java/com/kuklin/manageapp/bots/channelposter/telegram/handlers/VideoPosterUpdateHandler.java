package com.kuklin.manageapp.bots.channelposter.telegram.handlers;

import com.kuklin.manageapp.bots.channelposter.components.source.TextUtils;
import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.model.source.FetchedItem;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.telegram.ChannelPosterTelegramBot;
import com.kuklin.manageapp.bots.channelposter.video.*;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import com.kuklin.manageapp.common.entities.TelegramUser;
import com.kuklin.manageapp.common.telegram.Command;
import com.kuklin.manageapp.common.telegram.TelegramBot;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.kuklin.manageapp.bots.channelposter.video.VideoMessages.*;

/**
 * /video — ролики:
 * /video                  что сейчас в работе
 * /video run              найти темы прямо сейчас
 * /video add ССЫЛКА|ТЕМА  своя тема, сценарий пишет ИИ
 * /video write ТЕКСТ      свой сценарий: ИИ делит на сцены, переводит и делает упаковку
 * /video focus ТЕМА|off   о чём канал сейчас
 * /video ban ТЕМА         такое не предлагать; unban НОМЕР — снять
 * /video rules            главная тема и стоп-темы
 * /video 12               ролик #12 с кнопками
 * /video 12 ТЕКСТ         замечание к сценарию — вернётся на доработку
 * /video token ИМЯ        ключ к API для Пульта или Claude (старый с тем же именем перестаёт работать)
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class VideoPosterUpdateHandler implements ChannelPosterUpdateHandler {

    private static final String HELP = """
            <b>Ролики</b>
            /video — что в работе
            /video run — найти темы сейчас
            /video add <i>ссылка или тема</i> — своя тема, сценарий напишет ИИ
            /video write <i>текст</i> — свой сценарий, слова не поменяю
            /video rules — главная тема и стоп-темы
            /video focus <i>о чём канал</i> — главная тема (off — любые)
            /video ban <i>тема</i> — такое не предлагать
            /video unban <i>номер</i> — снова можно
            /src — источники, /src off <i>номер</i> — отключить
            /video <i>номер</i> — открыть ролик
            /video <i>номер замечание</i> — вернуть сценарий на доработку
            /video token <i>имя</i> — ключ для Пульта или Claude""";

    private static final int LIST_LIMIT = 25;
    private static final int MAX_RULE = 300;
    // короче — это тема, а не сценарий
    private static final int MIN_OWN_SCRIPT = 100;
    private static final int MAX_TOKEN_NAME = 40;
    private static final Set<Status> ACTIVE = EnumSet.of(Status.PICKED, Status.FAILED, Status.DRAFT, Status.REVIEW,
            Status.APPROVED, Status.IN_WORK, Status.READY);
    private static final Set<Status> CAN_TAKE = EnumSet.of(Status.CANDIDATE, Status.SUGGESTED,
            Status.REJECTED, Status.DECLINED);
    private static final Set<Status> TOPIC = EnumSet.of(Status.CANDIDATE, Status.SUGGESTED);
    private static final Set<Status> CAN_NOTE = EnumSet.of(Status.DRAFT, Status.REVIEW, Status.APPROVED);

    private final ChannelPosterTelegramBot bot;
    private final VideoProjectService projectService;
    private final VideoPipeline pipeline;
    private final VideoApiTokenService tokenService;
    private final VideoRuleService ruleService;
    private final ContentSourceService sourceService;
    private final VideoProperties properties;

    @Override
    public void handle(Update update, TelegramUser telegramUser) {
        if (update.hasCallbackQuery()) {
            handleButton(update);
        } else if (update.hasMessage() && update.getMessage().getText() != null) {
            handleCommand(update.getMessage());
        }
    }

    private void handleButton(Update update) {
        bot.answerCallback(update);
        Message message = TelegramBot.getCallbackMessage(update.getCallbackQuery());
        Long chatId = message.getChatId();
        String[] data = update.getCallbackQuery().getData().split(TelegramBot.DEFAULT_DELIMETER);
        if (data.length < 3) return;

        try {
            Long id = Long.parseLong(data[2]);
            Optional<VideoProject> changed = changeByButton(data[1], id);
            bot.sendEditMessageReplyMarkupNull(chatId, message.getMessageId());
            if (changed.isEmpty()) {
                bot.sendReturnedMessage(chatId, buildAlreadyHandled(id));
                return;
            }
            // черновик — только после сохранения статуса, иначе конвейер ещё не увидит PICKED
            if (changed.get().getStatus() == Status.PICKED) pipeline.startDraft(id);
            if (data[1].equals(SOURCE_CMD)) {
                disableSource(chatId, changed.get());
                return;
            }
            bot.sendReturnedMessage(chatId, buildAnswer(data[1], id));
        } catch (Exception e) {
            log.error("Video callback failed: {}", update.getCallbackQuery().getData(), e);
            bot.sendReturnedMessage(chatId, "❌ Не получилось, попробуй ещё раз.");
        }
    }

    private Optional<VideoProject> changeByButton(String cmd, Long id) {
        return switch (cmd) {
            case TAKE_CMD -> projectService.change(id, CAN_TAKE, this::pick);
            case RETRY_CMD -> projectService.change(id, EnumSet.of(Status.FAILED, Status.DRAFT), this::pick);
            case NO_CMD -> projectService.change(id, TOPIC, p -> p.setStatus(Status.DECLINED));
            // REJECTED, а не DECLINED: не понравился источник, на вкус это не влияет
            case SOURCE_CMD -> projectService.change(id, TOPIC, p -> p.setStatus(Status.REJECTED).setReason("источник отключён"));
            case LATER_CMD -> projectService.change(id, TOPIC, p -> p.setStatus(Status.CANDIDATE)
                    .setSuggestAfter(Instant.now().plus(properties.getLaterAfter())));
            case DROP_CMD -> projectService.change(id, EnumSet.of(Status.FAILED, Status.DRAFT, Status.REVIEW),
                    p -> p.setStatus(Status.DECLINED));
            case OK_CMD -> projectService.change(id, EnumSet.of(Status.REVIEW), p -> p.setStatus(Status.APPROVED));
            case REWORK_CMD -> projectService.change(id, EnumSet.of(Status.REVIEW), p -> p.setStatus(Status.DRAFT));
            default -> Optional.empty();
        };
    }

    private void disableSource(Long chatId, VideoProject project) {
        ContentSource source = project.getSourceId() == null ? null
                : sourceService.findById(project.getSourceId()).orElse(null);
        if (source == null) {
            bot.sendReturnedMessage(chatId, "Этого источника уже нет в списке — /src");
            return;
        }
        sourceService.setActive(source, false);
        bot.sendReturnedMessage(chatId, "🚫 «" + escape(source.getName()) + "» отключён, его темы больше не придут."
                + "\nВернуть: <code>/src on " + source.getId() + "</code>");
    }

    private void pick(VideoProject project) {
        project.setStatus(Status.PICKED).setDraftAttempts(0).setLastError(null).setFinalCard(null);
    }

    private String buildAnswer(String cmd, Long id) {
        return switch (cmd) {
            case TAKE_CMD, RETRY_CMD -> "✍️ Пишу черновик #" + id + " — пара минут.";
            case NO_CMD -> "👎 Понял, #" + id + " и похожее — мимо.\nЗапретить тему совсем: <code>/video ban тема</code>";
            case LATER_CMD -> "🕒 #" + id + " предложу снова через " + properties.getLaterAfter().toDays() + " дн.";
            case OK_CMD -> "✅ Сценарий #" + id + " одобрен — можно собирать.";
            case REWORK_CMD -> "✏️ Что поправить? Напиши: <code>/video " + id + " текст</code>";
            default -> "🗑 #" + id + " убран.";
        };
    }

    private String buildAlreadyHandled(Long id) {
        return projectService.findById(id)
                .map(p -> "⚠️ #" + id + " уже в другом статусе: " + getStatusName(p.getStatus()) + ".")
                .orElse("⚠️ Ролика #" + id + " нет.");
    }

    private void handleCommand(Message message) {
        Long chatId = message.getChatId();
        String[] parts = message.getText().trim().split("\\s+", 3);
        String action = parts.length > 1 ? parts[1].toLowerCase() : "list";
        String rest = parts.length > 2 ? parts[2].trim() : "";
        try {
            Long id = parseIdOrNull(action);
            if (id != null) {
                if (rest.isEmpty()) showProject(chatId, id);
                else saveNote(chatId, id, rest);
                return;
            }
            switch (action) {
                case "list" -> bot.sendReturnedMessage(chatId, buildList());
                case "run" -> bot.sendReturnedMessage(chatId, pipeline.startTopics()
                        ? "🔎 Ищу истории и оцениваю — несколько минут."
                        : "⏳ Уже ищу, подожди.");
                case "add" -> addOwnTopic(chatId, rest);
                case "write" -> addOwnScript(chatId, rest);
                case "rules" -> bot.sendReturnedMessage(chatId, buildRules());
                case "focus" -> setFocus(chatId, rest);
                case "ban" -> addBan(chatId, rest);
                case "unban" -> removeBan(chatId, rest);
                case "token" -> sendToken(message, rest);
                default -> bot.sendReturnedMessage(chatId, HELP);
            }
        } catch (Exception e) {
            log.error("/video {} failed", action, e);
            bot.sendReturnedMessage(chatId, "❌ Не получилось, попробуй ещё раз.");
        }
    }

    private String buildList() {
        List<VideoProject> projects = projectService.getLatest(ACTIVE, LIST_LIMIT);
        if (projects.isEmpty()) return "Роликов в работе нет.\n\n" + HELP;
        StringBuilder sb = new StringBuilder("<b>Ролики в работе</b>\n");
        for (VideoProject project : projects) {
            sb.append("\n<b>#").append(project.getId()).append("</b> ").append(escape(project.getDisplayTitle()))
                    .append(" — ").append(getStatusName(project.getStatus()));
        }
        return sb.append("\n\n/video help — команды").toString();
    }

    private void showProject(Long chatId, Long id) {
        VideoProject project = projectService.findById(id).orElse(null);
        if (project == null) {
            bot.sendReturnedMessage(chatId, "Ролика #" + id + " нет.");
            return;
        }
        String finalCard = project.getFinalCard();
        // на доработке финальный сценарий ещё есть, он свежее черновика
        VideoCard card = projectService.parseCardOrNull(finalCard != null ? finalCard : project.getDraft());
        StringBuilder sb = new StringBuilder(buildTopic(project))
                .append("\nСтатус: ").append(getStatusName(project.getStatus()));
        if (project.getNote() != null) sb.append("\nЗамечание: ").append(escape(project.getNote()));
        projectService.getLinks(id).forEach(link -> sb.append("\n• ").append(escape(link.getPlatform()))
                .append(" · ").append(escape(link.getAccount())).append(": ").append(escape(link.getUrl())));
        if (card != null) bot.sendReturnedMessage(chatId, escape(card.buildRuText()));
        bot.sendReturnedMessage(chatId, sb.toString(), buildKeyboardOrNull(project), null);
    }

    private void saveNote(Long chatId, Long id, String note) {
        boolean saved = projectService.change(id, CAN_NOTE, p -> p.setNote(note).setStatus(Status.DRAFT)).isPresent();
        bot.sendReturnedMessage(chatId, saved
                ? "✏️ Записал. Claude учтёт и пришлёт сценарий заново."
                : buildAlreadyHandled(id));
    }

    private void addOwnTopic(Long chatId, String topic) {
        if (topic.isEmpty()) {
            bot.sendReturnedMessage(chatId, "Пришли ссылку или тему: <code>/video add как изобрели чипсы</code>");
            return;
        }
        boolean link = topic.startsWith("http://") || topic.startsWith("https://");
        VideoProject project = projectService.createPicked(new FetchedItem()
                .setExternalId("own:" + UUID.randomUUID())
                .setUrl(link ? topic.split("\\s+")[0] : null)
                .setTitle(topic));
        pipeline.startDraft(project.getId());
        bot.sendReturnedMessage(chatId, buildAnswer(TAKE_CMD, project.getId()));
    }

    private void addOwnScript(Long chatId, String text) {
        if (text.length() < MIN_OWN_SCRIPT) {
            bot.sendReturnedMessage(chatId, "Пришли текст диктора целиком, одним сообщением: <code>/video write В 1853 году повар…</code>"
                    + "\nНужна только тема, а сценарий напишет ИИ — <code>/video add</code>");
            return;
        }
        VideoProject project = projectService.createOwnScript(TextUtils.truncate(text.lines().findFirst().orElse(text), 80), text);
        pipeline.startDraft(project.getId());
        bot.sendReturnedMessage(chatId, "✍️ Раскладываю твой текст #" + project.getId()
                + " по сценам и перевожу — пара минут. Слова не меняю.");
    }

    private String buildRules() {
        String focus = ruleService.getFocusOrNull();
        StringBuilder sb = new StringBuilder("<b>Главная тема</b>\n")
                .append(focus == null ? "любые истории" : escape(focus))
                .append("\n\n<b>Стоп-темы</b>");
        List<VideoRule> bans = ruleService.getBans();
        if (bans.isEmpty()) sb.append("\nнет");
        bans.forEach(ban -> sb.append("\n#").append(ban.getId()).append(' ').append(escape(ban.getText())));
        return sb.append("\n\nПоменять: <code>/video focus тема</code>, <code>/video ban тема</code>, <code>/video unban номер</code>")
                .append("\nИсточники — /src").toString();
    }

    private void setFocus(Long chatId, String text) {
        if (text.length() > MAX_RULE) {
            bot.sendReturnedMessage(chatId, "Длинновато — уложись в " + MAX_RULE + " символов.");
            return;
        }
        if (!text.isEmpty()) ruleService.setFocus(text.equalsIgnoreCase("off") ? null : text);
        bot.sendReturnedMessage(chatId, buildRules());
    }

    private void addBan(Long chatId, String text) {
        if (text.isEmpty() || text.length() > MAX_RULE) {
            bot.sendReturnedMessage(chatId, "Что не предлагать? Например: <code>/video ban алкоголь</code>");
            return;
        }
        bot.sendReturnedMessage(chatId, ruleService.addBan(text)
                ? "🚫 Больше не предложу: " + escape(text) + "\nСписок — /video rules"
                : "Такой запрет уже есть — /video rules");
    }

    private void removeBan(Long chatId, String number) {
        Long id = parseIdOrNull(number);
        Optional<VideoRule> removed = id == null ? Optional.empty() : ruleService.removeBan(id);
        bot.sendReturnedMessage(chatId, removed
                .map(ban -> "👌 Снова можно: " + escape(ban.getText()))
                .orElse("Нет такого номера — /video rules"));
    }

    private void sendToken(Message message, String name) {
        Long chatId = message.getChatId();
        if (!message.isUserMessage()) {
            bot.sendReturnedMessage(chatId, "Ключ пришлю только в личном чате.");
            return;
        }
        if (name.isEmpty() || name.length() > MAX_TOKEN_NAME) {
            bot.sendReturnedMessage(chatId, "Для кого ключ? Например: <code>/video token pult</code>");
            return;
        }
        String token = tokenService.issueToken(name.toLowerCase());
        bot.sendReturnedMessage(chatId, "🔑 Ключ «" + escape(name.toLowerCase()) + "»:\n<code>" + token
                + "</code>\n\nСкопируй сейчас, второй раз не покажу. Старый ключ с этим именем больше не работает.");
    }

    private static Long parseIdOrNull(String text) {
        try {
            return Long.parseLong(text.startsWith("#") ? text.substring(1) : text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public String getHandlerListName() {
        return Command.POSTER_VIDEO.getCommandText();
    }
}
