package com.kuklin.manageapp.bots.channelposter.video;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface VideoProjectRepository extends JpaRepository<VideoProject, Long> {

    @Query("SELECT p.externalId FROM VideoProject p WHERE p.externalId IN :ids")
    List<String> findExistingExternalIds(@Param("ids") Collection<String> ids);

    // Два нажатия подряд (или Пульт и админ одновременно) — второй ждёт и видит уже новый статус
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM VideoProject p WHERE p.id = :id")
    Optional<VideoProject> findForUpdate(@Param("id") Long id);

    List<VideoProject> findAllByStatusOrderByIdAsc(VideoProject.Status status, Pageable pageable);

    List<VideoProject> findAllByStatusInOrderByUpdatedDesc(Collection<VideoProject.Status> statuses, Pageable pageable);

    @Query("""
            SELECT p FROM VideoProject p
            WHERE p.status = :status AND p.textChecked = true AND (p.suggestAfter IS NULL OR p.suggestAfter <= :now)
            ORDER BY p.score DESC, p.id DESC
            """)
    List<VideoProject> findBestToSuggest(@Param("status") VideoProject.Status status,
                                         @Param("now") Instant now, Pageable pageable);

    List<VideoProject> findAllByStatusAndTextCheckedFalseOrderByScoreDescIdDesc(VideoProject.Status status, Pageable pageable);

    @Modifying
    @Query("UPDATE VideoProject p SET p.status = :to WHERE p.status = :from")
    int moveAll(@Param("from") VideoProject.Status from, @Param("to") VideoProject.Status to);

    @Modifying
    @Query("UPDATE VideoProject p SET p.status = :to WHERE p.status = :from AND p.reason = :reason")
    int moveAllByReason(@Param("from") VideoProject.Status from, @Param("to") VideoProject.Status to,
                        @Param("reason") String reason);

    @Query("SELECT p.title FROM VideoProject p WHERE p.externalId LIKE CONCAT(:prefix, '%') ORDER BY p.id DESC")
    List<String> findTitlesByExternalIdPrefix(@Param("prefix") String prefix, Pageable pageable);
}
