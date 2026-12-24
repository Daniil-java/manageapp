package com.kuklin.manageapp.bots.channelposter.video;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface VideoLinkRepository extends JpaRepository<VideoLink, Long> {
    List<VideoLink> findAllByProjectIdOrderByIdAsc(Long projectId);

    Optional<VideoLink> findByProjectIdAndPlatformAndAccount(Long projectId, String platform, String account);
}
