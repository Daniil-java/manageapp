package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Долгие шаги конвейера роликов — по одному, в своём потоке: шедулер и обработка сообщений бота не ждут ИИ.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class VideoPipeline {

    private static final int DRAFTS_PER_RUN = 10;
    // одна плодовитая лента не должна занять всё утро
    private static final int TOPICS_PER_SOURCE = 2;
    private static final int SUGGEST_POOL = 100;

    private final VideoTopicService topicService;
    private final VideoScriptService scriptService;
    private final VideoProjectService projectService;
    private final ContentSourceService sourceService;
    private final VideoNotifier notifier;
    private final VideoProperties properties;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            step -> new Thread(step, "video-pipeline"));
    private final AtomicBoolean topicsRunning = new AtomicBoolean();

    /**
     * Собрать истории, оценить и прислать лучшие админам.
     *
     * @return false — уже идёт
     */
    public boolean startTopics() {
        if (!topicsRunning.compareAndSet(false, true)) return false;
        run("topics", () -> {
            try {
                int added = topicService.collect();
                int candidates = topicService.rate();
                int dropped = topicService.checkTexts();
                int sent = suggest();
                log.info("Video topics: {} found, {} candidates, {} dropped by full text, {} sent", added, candidates, dropped, sent);
            } finally {
                topicsRunning.set(false);
            }
        });
        return true;
    }

    public void startDraft(Long projectId) {
        run("draft", () -> writeDraft(projectId));
    }

    /** Темы, у которых черновика ещё нет: перезапуск приложения или сбой ИИ посреди работы. */
    public void startPendingDrafts() {
        run("pending drafts", () -> projectService.getByStatus(Status.PICKED, DRAFTS_PER_RUN)
                .forEach(project -> writeDraft(project.getId())));
    }

    int suggest() {
        int sent = 0;
        int offFocus = 0;
        Map<String, Integer> sentBySource = new HashMap<>();
        Set<Long> activeSources = sourceService.getActive(ContentSource.Purpose.VIDEO).stream()
                .map(ContentSource::getId).collect(Collectors.toSet());
        for (VideoProject project : projectService.getBestToSuggest(SUGGEST_POOL)) {
            if (sent == properties.getTopicsPerDay()) break;
            // источник выключили — его запас ждёт, пока не включат обратно
            if (project.getSourceId() != null && !activeSources.contains(project.getSourceId())) continue;
            boolean other = Boolean.FALSE.equals(project.getInFocus());
            if (other && offFocus == properties.getOtherTopicsPerDay()) continue;
            if (sentBySource.getOrDefault(project.getSourceName(), 0) == TOPICS_PER_SOURCE) continue;
            if (!notifier.sendTopic(project)) continue;
            if (other) offFocus++;
            sentBySource.merge(project.getSourceName(), 1, Integer::sum);
            projectService.change(project.getId(), EnumSet.of(Status.CANDIDATE), p -> p.setStatus(Status.SUGGESTED));
            sent++;
        }
        return sent;
    }

    void writeDraft(Long projectId) {
        scriptService.writeDraft(projectId).ifPresent(project -> {
            if (project.getStatus() == Status.DRAFT) {
                notifier.sendDraft(project, projectService.parseCardOrNull(project.getDraft()));
            } else if (project.getStatus() == Status.FAILED) {
                notifier.sendStatus(project, "❌ Черновик не получился:");
            }
        });
    }

    private void run(String name, Runnable step) {
        executor.execute(() -> {
            try {
                step.run();
            } catch (Exception e) {
                log.error("Video pipeline step {} failed", name, e);
            }
        });
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
