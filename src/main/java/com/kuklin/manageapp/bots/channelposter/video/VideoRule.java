package com.kuklin.manageapp.bots.channelposter.video;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/** Что админ хочет видеть в темах роликов, а что нет. */
@Entity
@Table(name = "channel_video_rule")
@Data
@NoArgsConstructor
@Accessors(chain = true)
public class VideoRule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    private Kind kind;

    private String text;

    @CreationTimestamp
    private Instant created;

    public enum Kind {
        /** О чём канал сейчас. Такая запись одна. */
        FOCUS,
        /** Стоп-тема. */
        BAN
    }
}
