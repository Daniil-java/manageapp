package com.kuklin.manageapp.bots.channelposter.video;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Ключи к API роликов. Ключ показывается один раз в чате админа, в БД — только SHA-256.
 * Новый ключ с тем же именем отзывает старый.
 */
@Service
@RequiredArgsConstructor
public class VideoApiTokenService {
    /** Ключ с этим именем действует от имени автора: выбирает темы и даёт «Ок» на сценарий. */
    public static final String OWNER_NAME = "pult";
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final VideoApiTokenRepository repository;

    @Transactional
    public String issueToken(String name) {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        VideoApiToken entity = repository.findByName(name).orElseGet(() -> new VideoApiToken().setName(name));
        repository.save(entity.setTokenHash(buildHash(token)));
        return token;
    }

    public boolean isValid(String token) {
        return findByToken(token).isPresent();
    }

    public boolean isOwner(String token) {
        return findByToken(token).filter(entity -> OWNER_NAME.equals(entity.getName())).isPresent();
    }

    private Optional<VideoApiToken> findByToken(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        return repository.findByTokenHash(buildHash(token.trim()));
    }

    private static String buildHash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 недоступен", e);
        }
    }
}
