package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.common.scheduler.BotScheduler;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Расписание роликов (время московское): темы — каждое утро, зависшие черновики — раз в час. */
@Slf4j
@Component
@RequiredArgsConstructor
@BotScheduler(BotIdentifier.CHANNEL_POSTER)
public class VideoSchedulerService {
    private static final String ZONE = "Europe/Moscow";

    private final VideoPipeline pipeline;

    @Scheduled(cron = "0 0 10 * * *", zone = ZONE)
    public void sendMorningTopics() {
        log.info("Video topics scheduler started, new run: {}", pipeline.startTopics());
    }

    @Scheduled(cron = "0 25 * * * *", zone = ZONE)
    public void writePendingDrafts() {
        pipeline.startPendingDrafts();
    }
}
