package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.model.source.FetchedItem;
import com.kuklin.manageapp.bots.channelposter.repositories.source.ContentSourceRepository;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import com.kuklin.manageapp.common.PostgresRepositoryTest;
import com.kuklin.manageapp.common.TestJson;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VideoProjectRepositoryTest extends PostgresRepositoryTest {

    @Autowired
    private VideoProjectRepository repository;
    @Autowired
    private VideoLinkRepository linkRepository;
    @Autowired
    private VideoRuleRepository ruleRepository;
    @Autowired
    private VideoApiTokenRepository tokenRepository;
    @Autowired
    private ContentSourceRepository sourceRepository;
    @Autowired
    private EntityManager entityManager;

    private VideoProjectService service;

    @BeforeEach
    void setUp() {
        service = new VideoProjectService(repository, linkRepository, TestJson.MAPPER);
    }

    private static FetchedItem buildItem(String externalId) {
        return new FetchedItem().setExternalId(externalId).setTitle("T " + externalId);
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void savesEachStoryOnce() {
        assertThat(service.saveNew(null, "s", List.of(buildItem("wiki:1"), buildItem("wiki:1"), buildItem("x2")))).isEqualTo(2);
        assertThat(service.saveNew(null, "s", List.of(buildItem("wiki:1"), buildItem("x3")))).isEqualTo(1);
        assertThat(service.getTitlesByExternalIdPrefix("wiki:", 10)).containsExactly("T wiki:1");
    }

    @Test
    void suggestsBestAndHidesPostponed() {
        repository.saveAll(List.of(
                new VideoProject().setExternalId("a").setTitle("a").setStatus(Status.CANDIDATE).setScore(7),
                new VideoProject().setExternalId("b").setTitle("b").setStatus(Status.CANDIDATE).setScore(9),
                new VideoProject().setExternalId("c").setTitle("c").setStatus(Status.CANDIDATE).setScore(10)
                        .setSuggestAfter(Instant.now().plus(Duration.ofDays(1)))));
        // полный текст ещё не прочитан — показывать рано
        assertThat(service.getBestToSuggest(5)).isEmpty();
        assertThat(service.getUnchecked(5)).extracting(VideoProject::getTitle).containsExactly("c", "b", "a");
        repository.findAll().forEach(p -> p.setTextChecked(true));
        flush();
        assertThat(service.getBestToSuggest(5)).extracting(VideoProject::getTitle).containsExactly("b", "a");
    }

    @Test
    void secondPressChangesNothingAndCardSurvivesJsonb() {
        Long id = service.createPicked(buildItem("own")).getId();
        String json = service.buildCardJson(VideoCards.buildFull());
        assertThat(service.change(id, EnumSet.of(Status.PICKED), p -> p.setDraft(json).setStatus(Status.DRAFT))).isPresent();
        flush();
        assertThat(service.change(id, EnumSet.of(Status.PICKED), p -> p.setStatus(Status.DECLINED))).isEmpty();

        VideoProject saved = service.findById(id).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(Status.DRAFT);
        assertThat(service.parseCardOrNull(saved.getDraft())).isEqualTo(VideoCards.buildFull());
    }

    @Test
    void repeatedLinkReplacesOldOne() {
        Long id = service.createPicked(buildItem("own")).getId();
        service.change(id, EnumSet.of(Status.PICKED), p -> p.setStatus(Status.READY));
        VideoLink link = new VideoLink().setPlatform("youtube").setLang("ru").setAccount("k");
        service.addLink(id, link.setUrl("https://1"));
        service.addLink(id, link.setUrl("https://2"));
        flush();
        assertThat(service.getLinks(id)).extracting(VideoLink::getUrl).containsExactly("https://2");
        assertThat(service.findById(id).orElseThrow().getStatus()).isEqualTo(Status.PUBLISHED);

        assertThat(service.getViews(List.of(id))).isEmpty();
        service.addLink(id, new VideoLink().setPlatform("youtube").setLang("en").setAccount("en").setUrl("https://3"));
        assertThat(service.saveStats("https://2", 100L, 5L, 1L)).isTrue();
        assertThat(service.saveStats("https://3", 20L, null, null)).isTrue();
        assertThat(service.saveStats("https://1", 1L, 1L, 1L)).isFalse();
        flush();
        assertThat(service.getViews(List.of(id))).containsEntry(id, 120L);
    }

    @Test
    void newTokenReplacesOldOne() {
        VideoApiTokenService tokens = new VideoApiTokenService(tokenRepository);
        String old = tokens.issueToken("pult");
        String fresh = tokens.issueToken("pult");
        flush();
        assertThat(tokens.isValid(old)).isFalse();
        assertThat(tokens.isValid(fresh)).isTrue();
        assertThat(tokens.isValid(null)).isFalse();
    }

    @Test
    void videoSourcesAreSeparateFromPostSources() {
        assertThat(sourceRepository.findAllByActiveTrueAndPurposeOrderByIdAsc(ContentSource.Purpose.VIDEO)).hasSize(11);
        assertThat(sourceRepository.findAllByActiveTrueAndPurposeOrderByIdAsc(ContentSource.Purpose.POST))
                .isNotEmpty().noneMatch(s -> s.getName().equals("Gastropod"));
    }

    @Test
    void newRulesReturnCandidatesToRating() {
        repository.saveAll(List.of(
                new VideoProject().setExternalId("a").setTitle("a").setStatus(Status.CANDIDATE),
                new VideoProject().setExternalId("b").setTitle("b").setStatus(Status.SUGGESTED),
                new VideoProject().setExternalId("c").setTitle("c").setStatus(Status.REJECTED).setReason("стоп-тема: пиво"),
                new VideoProject().setExternalId("d").setTitle("d").setStatus(Status.REJECTED).setReason("обзор")));
        VideoRuleService rules = new VideoRuleService(ruleRepository, service);
        assertThat(rules.getFocusOrNull()).startsWith("еда");

        assertThat(rules.addBan("пиво")).isTrue();
        assertThat(rules.addBan("Пиво")).isFalse();
        flush();
        assertThat(service.getByStatus(Status.NEW, 9)).extracting(VideoProject::getTitle).containsExactly("a");

        rules.removeBan(rules.getBans().get(0).getId());
        rules.setFocus("роботы");
        flush();
        assertThat(service.getByStatus(Status.NEW, 9)).extracting(VideoProject::getTitle).containsExactly("a", "c");
        assertThat(rules.getBans()).isEmpty();
        assertThat(rules.getFocusOrNull()).isEqualTo("роботы");
    }
}
