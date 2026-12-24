package com.kuklin.manageapp.bots.channelposter.video;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * Ролик от найденной темы до ссылок на публикации.
 */
@Entity
@Table(name = "channel_video_project")
@Data
@NoArgsConstructor
@Accessors(chain = true)
public class VideoProject {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // null — идея ИИ или своя тема
    private Long sourceId;
    private String sourceName;
    private String externalId;
    private String url;
    private String title;
    private String summary;
    private String content;

    @Enumerated(EnumType.STRING)
    private Status status;

    private Integer score;
    private String headline;
    private String pitch;
    private String reason;
    // про главную тему канала (VideoRule FOCUS); null — ещё не оценили
    private Boolean inFocus;
    private Instant suggestAfter;
    // оценку подтвердили по полному тексту, а не по анонсу
    private boolean textChecked;

    // VideoCard строкой JSON, как в CalorieAiInsight
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String draft;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String finalCard;

    // текст написал сам админ: он лежит в content, слова не меняем
    private boolean ownScript;
    private String note;
    private int draftAttempts;
    private String lastError;

    @CreationTimestamp
    private Instant created;
    @UpdateTimestamp
    private Instant updated;

    /** Тема по-русски, а пока ИИ её не оценил — заголовок источника. */
    public String getDisplayTitle() {
        return headline == null || headline.isBlank() ? title : headline;
    }

    public enum Status {
        /** Найдена, ИИ ещё не оценил. */
        NEW,
        /** ИИ решил, что для ролика не годится. */
        REJECTED,
        /** Годится, ждёт утренней отправки админу. */
        CANDIDATE,
        /** Отправлена админу. */
        SUGGESTED,
        /** Админ нажал «Не то». */
        DECLINED,
        /** Админ нажал «Берём» — ждёт черновика. */
        PICKED,
        /** Черновик не получился после всех попыток. */
        FAILED,
        /** Черновик готов, его доводит Claude. */
        DRAFT,
        /** Финальный сценарий ждёт «Ок» админа. */
        REVIEW,
        /** Админ согласен: можно озвучивать и рисовать. */
        APPROVED,
        IN_WORK,
        /** Видео собрано, можно публиковать из Пульта. */
        READY,
        PUBLISHED
    }
}
