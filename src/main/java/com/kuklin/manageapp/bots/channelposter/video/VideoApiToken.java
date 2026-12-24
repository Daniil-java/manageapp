package com.kuklin.manageapp.bots.channelposter.video;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/** Ключ программы (Пульт, Claude) к /video/**. */
@Entity
@Table(name = "channel_video_api_token")
@Data
@NoArgsConstructor
@Accessors(chain = true)
public class VideoApiToken {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    /** SHA-256 (hex) от ключа — сам ключ не храним */
    private String tokenHash;

    @CreationTimestamp
    private Instant created;
}
