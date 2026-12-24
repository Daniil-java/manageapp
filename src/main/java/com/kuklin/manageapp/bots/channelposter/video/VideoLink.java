package com.kuklin.manageapp.bots.channelposter.video;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/** Опубликованный ролик: площадка, аккаунт, ссылка. */
@Entity
@Table(name = "channel_video_link")
@Data
@NoArgsConstructor
@Accessors(chain = true)
public class VideoLink {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long projectId;
    private String platform;
    private String lang;
    private String account;
    private String url;

    // присылает Пульт; null — ещё не присылал
    private Long views;
    private Long likes;
    private Long comments;
    private Instant statsAt;

    @CreationTimestamp
    private Instant created;
}
