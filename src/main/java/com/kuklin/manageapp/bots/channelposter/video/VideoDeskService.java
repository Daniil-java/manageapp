package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.components.source.TextUtils;
import com.kuklin.manageapp.bots.channelposter.model.source.FetchedItem;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Что автор может сделать с роликом. Одни и те же правила для кнопок бота и для Пульта.
 */
@Service
@RequiredArgsConstructor
public class VideoDeskService {

    // короче — это тема, а не сценарий
    public static final int MIN_OWN_SCRIPT = 100;

    private static final Set<Status> TOPIC = EnumSet.of(Status.CANDIDATE, Status.SUGGESTED);
    private static final Set<Status> CAN_TAKE = EnumSet.of(Status.CANDIDATE, Status.SUGGESTED,
            Status.REJECTED, Status.DECLINED);
    private static final Set<Status> CAN_NOTE = EnumSet.of(Status.DRAFT, Status.REVIEW, Status.APPROVED);
    private static final Set<Status> CAN_EDIT = EnumSet.of(Status.DRAFT, Status.REVIEW, Status.APPROVED,
            Status.IN_WORK, Status.READY, Status.PUBLISHED);
    /** Озвучка уже сделана: менять можно только названия и описания. */
    private static final Set<Status> VOICED = EnumSet.of(Status.IN_WORK, Status.READY, Status.PUBLISHED);
    private static final String EDITED_NOTE = "Автор сам правил текст: его слова не переписывать, только проверить факты и длину";

    private final VideoProjectService projectService;
    private final VideoPipeline pipeline;
    private final ContentSourceService sourceService;
    private final VideoProperties properties;

    /** Имена совпадают с командами кнопок бота (VideoMessages). */
    public enum Action {
        TAKE, RETRY, NO, LATER, DROP, OK, REWORK,
        /** Тема не нужна и весь её источник тоже. */
        SRC
    }

    /** Пока карточка была открыта, её поменял кто-то другой. */
    public static class StaleCardException extends RuntimeException {
    }

    /** @return ролик в новом статусе или пусто, если из текущего так нельзя */
    public Optional<VideoProject> act(Long id, Action action) {
        Optional<VideoProject> changed = switch (action) {
            case TAKE -> projectService.change(id, CAN_TAKE, this::pick);
            case RETRY -> projectService.change(id, EnumSet.of(Status.FAILED, Status.DRAFT), this::pick);
            case NO -> projectService.change(id, TOPIC, p -> p.setStatus(Status.DECLINED));
            // REJECTED, а не DECLINED: не понравился источник, на вкус это не влияет
            case SRC -> projectService.change(id, TOPIC, p -> p.setStatus(Status.REJECTED).setReason("источник отключён"));
            case LATER -> projectService.change(id, TOPIC, p -> p.setStatus(Status.CANDIDATE)
                    .setSuggestAfter(Instant.now().plus(properties.getLaterAfter())));
            case DROP -> projectService.change(id, EnumSet.of(Status.FAILED, Status.DRAFT, Status.REVIEW),
                    p -> p.setStatus(Status.DECLINED));
            case OK -> projectService.change(id, EnumSet.of(Status.REVIEW), p -> p.setStatus(Status.APPROVED));
            case REWORK -> projectService.change(id, EnumSet.of(Status.REVIEW), p -> p.setStatus(Status.DRAFT));
        };
        // черновик — только после сохранения статуса, иначе конвейер ещё не увидит PICKED
        changed.filter(p -> p.getStatus() == Status.PICKED).ifPresent(p -> pipeline.startDraft(id));
        if (action == Action.SRC) {
            changed.map(VideoProject::getSourceId).flatMap(sourceService::findById)
                    .ifPresent(source -> sourceService.setActive(source, false));
        }
        return changed;
    }

    private void pick(VideoProject project) {
        project.setStatus(Status.PICKED).setDraftAttempts(0).setLastError(null).setFinalCard(null);
    }

    /** Замечание к сценарию возвращает его на доработку. */
    public Optional<VideoProject> addNote(Long id, String note) {
        return projectService.change(id, CAN_NOTE, p -> p.setNote(note).setStatus(Status.DRAFT));
    }

    /** Тема автора — ссылка или слова, сценарий пишет ИИ. */
    public VideoProject addTopic(String topic) {
        boolean link = topic.startsWith("http://") || topic.startsWith("https://");
        VideoProject project = projectService.createPicked(new FetchedItem()
                .setExternalId("own:" + UUID.randomUUID())
                .setUrl(link ? topic.split("\\s+")[0] : null)
                .setTitle(topic));
        pipeline.startDraft(project.getId());
        return project;
    }

    /** Готовый текст автора: ИИ делит его на сцены, переводит и делает упаковку. */
    public VideoProject addScript(String text) {
        String title = TextUtils.truncate(text.lines().findFirst().orElse(text), 80);
        VideoProject project = projectService.createOwnScript(title, text);
        pipeline.startDraft(project.getId());
        return project;
    }

    /**
     * Правка карточки руками автора. Статус не меняется: согласие с собственной правкой не нужно.
     *
     * @param seen когда ролик менялся в последний раз, по мнению того, кто правит
     * @throws StaleCardException с тех пор карточку уже изменили
     */
    public Optional<VideoProject> saveCard(Long id, Instant seen, VideoCard card) {
        return projectService.change(id, CAN_EDIT, project -> {
            if (seen == null || !isSameMoment(seen, project.getUpdated())) throw new StaleCardException();
            boolean hasFinal = project.getFinalCard() != null;
            VideoCard old = projectService.parseCardOrNull(hasFinal ? project.getFinalCard() : project.getDraft());
            VideoCard next = old != null && VOICED.contains(project.getStatus())
                    ? old.withPacks(card.ru(), card.en()) : card;
            String json = projectService.buildCardJson(next);
            if (hasFinal) project.setFinalCard(json);
            else project.setDraft(json);
            if (project.getStatus() == Status.DRAFT && project.getNote() == null) project.setNote(EDITED_NOTE);
        });
    }

    // в JSON и в Postgres точность разная
    private static boolean isSameMoment(Instant a, Instant b) {
        return b != null && a.truncatedTo(ChronoUnit.MILLIS).equals(b.truncatedTo(ChronoUnit.MILLIS));
    }
}
