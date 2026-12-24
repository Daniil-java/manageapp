package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.video.VideoRule.Kind;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Главная тема и стоп-темы. После правки темы из запаса оцениваются заново — по новым правилам.
 */
@Service
@RequiredArgsConstructor
public class VideoRuleService {

    public static final int MAX_TEXT = 300;
    private static final String BAN_REASON = "стоп-тема: ";

    private final VideoRuleRepository repository;
    private final VideoProjectService projectService;

    public String getFocusOrNull() {
        return repository.findAllByKindOrderByIdAsc(Kind.FOCUS).stream().findFirst().map(VideoRule::getText).orElse(null);
    }

    public List<VideoRule> getBans() {
        return repository.findAllByKindOrderByIdAsc(Kind.BAN);
    }

    /** @param text null — без главной темы, присылать всё подряд */
    @Transactional
    public void setFocus(String text) {
        repository.deleteAllByKind(Kind.FOCUS);
        if (text != null) repository.save(new VideoRule().setKind(Kind.FOCUS).setText(text));
        projectService.returnCandidatesToRating();
    }

    /** @return false — такая стоп-тема уже есть */
    @Transactional
    public boolean addBan(String text) {
        if (getBans().stream().anyMatch(ban -> ban.getText().equalsIgnoreCase(text))) return false;
        repository.save(new VideoRule().setKind(Kind.BAN).setText(text));
        projectService.returnCandidatesToRating();
        return true;
    }

    /** Снимает запрет и возвращает на оценку то, что из-за него отсеяли. */
    @Transactional
    public Optional<VideoRule> removeBan(Long id) {
        Optional<VideoRule> ban = repository.findById(id).filter(rule -> rule.getKind() == Kind.BAN);
        ban.ifPresent(rule -> {
            repository.delete(rule);
            projectService.returnRejectedToRating(buildBanReason(rule));
        });
        return ban;
    }

    static String buildBanReason(VideoRule ban) {
        return BAN_REASON + ban.getText();
    }
}
