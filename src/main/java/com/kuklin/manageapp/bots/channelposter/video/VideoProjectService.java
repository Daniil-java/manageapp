package com.kuklin.manageapp.bots.channelposter.video;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kuklin.manageapp.bots.channelposter.model.source.FetchedItem;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;

/**
 * Ролики в базе. Статус меняется только через {@link #change}: из какого статуса можно — говорит вызывающий,
 * поэтому второе нажатие той же кнопки ничего не делает.
 */
@Service
@RequiredArgsConstructor
public class VideoProjectService {

    private final VideoProjectRepository repository;
    private final VideoLinkRepository linkRepository;
    private final ObjectMapper objectMapper;

    /**
     * Сохраняет новые истории. Возраст не важен: хорошая история не стареет.
     *
     * @param sourceId null — история не из ленты
     * @return сколько добавлено
     */
    @Transactional
    public int saveNew(Long sourceId, String sourceName, List<FetchedItem> fetched) {
        Map<String, FetchedItem> unique = new LinkedHashMap<>();
        fetched.forEach(item -> unique.putIfAbsent(item.getExternalId(), item));
        if (unique.isEmpty()) return 0;

        Set<String> existing = new HashSet<>(repository.findExistingExternalIds(unique.keySet()));
        List<VideoProject> toSave = unique.values().stream()
                .filter(item -> !existing.contains(item.getExternalId()))
                .map(item -> buildProject(sourceName, item).setSourceId(sourceId).setStatus(Status.NEW))
                .toList();
        repository.saveAll(toSave);
        return toSave.size();
    }

    /** Тема самого админа: оценка не нужна, сразу в работу. */
    public VideoProject createPicked(FetchedItem item) {
        return repository.save(buildProject("Своя тема", item)
                .setHeadline(item.getTitle())
                .setStatus(Status.PICKED));
    }

    /** Сценарий самого админа: ИИ только разложит его по сценам, переведёт и сделает упаковку. */
    public VideoProject createOwnScript(String title, String text) {
        return repository.save(buildProject("Свой сценарий", new FetchedItem()
                .setExternalId("own:" + UUID.randomUUID()).setTitle(title).setContent(text))
                .setOwnScript(true)
                .setStatus(Status.PICKED));
    }

    /** Правила тем поменялись — запас оцениваем заново. */
    @Transactional
    public void returnCandidatesToRating() {
        repository.moveAll(Status.CANDIDATE, Status.NEW);
    }

    @Transactional
    public void returnRejectedToRating(String reason) {
        repository.moveAllByReason(Status.REJECTED, Status.NEW, reason);
    }

    private static VideoProject buildProject(String sourceName, FetchedItem item) {
        return new VideoProject()
                .setSourceName(sourceName)
                .setExternalId(item.getExternalId())
                .setUrl(item.getUrl())
                .setTitle(item.getTitle())
                .setSummary(item.getSummary())
                .setContent(item.getContent());
    }

    public Optional<VideoProject> findById(Long id) {
        return repository.findById(id);
    }

    public List<VideoProject> getByStatus(Status status, int limit) {
        return repository.findAllByStatusOrderByIdAsc(status, PageRequest.of(0, limit));
    }

    public List<VideoProject> getLatest(Collection<Status> statuses, int limit) {
        return repository.findAllByStatusInOrderByUpdatedDesc(statuses, PageRequest.of(0, limit));
    }

    public List<VideoProject> getBestToSuggest(int limit) {
        return repository.findBestToSuggest(Status.CANDIDATE, Instant.now(), PageRequest.of(0, limit));
    }

    /** Темы, которые прошли оценку по анонсу, но полный текст ещё не читали. Лучшие первыми. */
    public List<VideoProject> getUnchecked(int limit) {
        return repository.findAllByStatusAndTextCheckedFalseOrderByScoreDescIdDesc(Status.CANDIDATE, PageRequest.of(0, limit));
    }

    public List<String> getTitlesByExternalIdPrefix(String prefix, int limit) {
        return repository.findTitlesByExternalIdPrefix(prefix, PageRequest.of(0, limit));
    }

    /**
     * Меняет ролик, если он сейчас в одном из статусов from.
     *
     * @return изменённый ролик или пусто, если его нет или статус уже другой
     */
    @Transactional
    public Optional<VideoProject> change(Long id, Set<Status> from, Consumer<VideoProject> edit) {
        return repository.findForUpdate(id)
                .filter(project -> from.contains(project.getStatus()))
                .map(project -> {
                    edit.accept(project);
                    return repository.save(project);
                });
    }

    /** Ссылка на публикацию. Повторная отправка с того же аккаунта заменяет ссылку. */
    @Transactional
    public Optional<VideoProject> addLink(Long id, VideoLink link) {
        return change(id, EnumSet.of(Status.READY, Status.PUBLISHED), project -> {
            VideoLink saved = linkRepository.findByProjectIdAndPlatformAndAccount(id, link.getPlatform(), link.getAccount())
                    .orElseGet(() -> new VideoLink()
                            .setProjectId(id).setPlatform(link.getPlatform()).setAccount(link.getAccount()));
            linkRepository.save(saved.setLang(link.getLang()).setUrl(link.getUrl()));
            project.setStatus(Status.PUBLISHED);
        });
    }

    public List<VideoLink> getLinks(Long id) {
        return linkRepository.findAllByProjectIdOrderByIdAsc(id);
    }

    /**
     * Сколько раз ролик посмотрели. Сам ролик не трогаем: открытая в Пульте карточка не должна устареть из-за цифр.
     *
     * @return false — такой ссылки нет
     */
    @Transactional
    public boolean saveStats(String url, Long views, Long likes, Long comments) {
        List<VideoLink> links = linkRepository.findAllByUrl(url);
        links.forEach(link -> link.setViews(views).setLikes(likes).setComments(comments).setStatsAt(Instant.now()));
        linkRepository.saveAll(links);
        return !links.isEmpty();
    }

    /** Просмотры роликов на всех площадках вместе. Нет цифр — нет и записи. */
    public Map<Long, Long> getViews(Collection<Long> projectIds) {
        Map<Long, Long> views = new HashMap<>();
        if (projectIds.isEmpty()) return views;
        linkRepository.findAllByProjectIdIn(projectIds).stream()
                .filter(link -> link.getViews() != null)
                .forEach(link -> views.merge(link.getProjectId(), link.getViews(), Long::sum));
        return views;
    }

    public VideoCard parseCardOrNull(String json) {
        if (json == null) return null;
        try {
            return objectMapper.readValue(json, VideoCard.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("карточка ролика в базе не читается", e);
        }
    }

    public String buildCardJson(VideoCard card) {
        try {
            return objectMapper.writeValueAsString(card);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("карточка ролика не превращается в JSON", e);
        }
    }
}
