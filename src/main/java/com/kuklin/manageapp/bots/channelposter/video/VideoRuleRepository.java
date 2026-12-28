package com.kuklin.manageapp.bots.channelposter.video;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VideoRuleRepository extends JpaRepository<VideoRule, Long> {

    List<VideoRule> findAllByKindOrderByIdAsc(VideoRule.Kind kind);

    void deleteAllByKind(VideoRule.Kind kind);
}
