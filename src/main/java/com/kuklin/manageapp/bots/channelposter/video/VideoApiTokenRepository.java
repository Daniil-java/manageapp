package com.kuklin.manageapp.bots.channelposter.video;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface VideoApiTokenRepository extends JpaRepository<VideoApiToken, Long> {
    Optional<VideoApiToken> findByTokenHash(String tokenHash);

    Optional<VideoApiToken> findByName(String name);
}
