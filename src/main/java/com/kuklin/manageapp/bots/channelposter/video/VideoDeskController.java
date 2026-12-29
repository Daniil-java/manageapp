package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.entities.source.ContentSource;
import com.kuklin.manageapp.bots.channelposter.services.source.ContentSourceService;
import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

/**
 * Стол автора для Пульта: доска тем, выбор, «Ок», правка текстов, правила поиска.
 * Пускает только ключ с именем pult: у Claude права одобрить сценарий и начать платную озвучку нет.
 */
@RestController
@RequestMapping("/video/desk")
@RequiredArgsConstructor
public class VideoDeskController {

    private static final int BANK_LIMIT = 300;
    private static final int WORK_LIMIT = 200;
    private static final int PUBLISHED_LIMIT = 60;
    private static final int HIDDEN_LIMIT = 100;
    private static final int MAX_TEXT = 10_000;

    private static final Set<Status> BANK = EnumSet.of(Status.CANDIDATE, Status.SUGGESTED);
    private static final Set<Status> WORK = EnumSet.of(Status.PICKED, Status.FAILED, Status.DRAFT, Status.REVIEW,
            Status.APPROVED, Status.IN_WORK, Status.READY);
    private static final Set<Status> HIDDEN = EnumSet.of(Status.DECLINED, Status.REJECTED);

    private final VideoApiTokenService tokenService;
    private final VideoProjectService projectService;
    private final VideoDeskService deskService;
    private final VideoRuleService ruleService;
    private final ContentSourceService sourceService;
    private final VideoPipeline pipeline;

    public record Item(Long id, Status status, String title, String pitch, String reason, Integer score,
                       Boolean inFocus, Long sourceId, String sourceName, String url, Instant suggestAfter,
                       String note, String lastError, Instant updated, Long views) {
        static Item of(VideoProject p) {
            return of(p, null);
        }

        static Item of(VideoProject p, Long views) {
            return new Item(p.getId(), p.getStatus(), p.getDisplayTitle(), p.getPitch(), p.getReason(), p.getScore(),
                    p.getInFocus(), p.getSourceId(), p.getSourceName(), p.getUrl(), p.getSuggestAfter(),
                    p.getNote(), p.getLastError(), p.getUpdated(), views);
        }
    }

    public record ActionRequest(VideoDeskService.Action action) {
    }

    public record TextRequest(String text) {
        String trimmed() {
            return text == null ? "" : text.trim();
        }
    }

    public record CardRequest(Instant updated, VideoCard card) {
    }

    public record StatsRequest(String url, Long views, Long likes, Long comments) {
        boolean isComplete() {
            return url != null && !url.isBlank() && views != null && views >= 0;
        }
    }

    public record ActiveRequest(boolean active) {
    }

    public record Ban(Long id, String text) {
    }

    public record Source(Long id, String name, boolean active, String lastError) {
    }

    public record Settings(String focus, List<Ban> bans, List<Source> sources) {
    }

    public record Started(boolean started) {
    }

    public record Problem(String error) {
    }

    private static class DeniedException extends RuntimeException {
        private final HttpStatus status;

        private DeniedException(HttpStatus status) {
            this.status = status;
        }
    }

    /** Выполняется перед каждым запросом стола, в том числе перед теми, что добавят позже. */
    @ModelAttribute
    void checkOwner(@RequestHeader(value = VideoController.TOKEN_HEADER, required = false) String token) {
        if (!tokenService.isValid(token)) throw new DeniedException(HttpStatus.UNAUTHORIZED);
        if (!tokenService.isOwner(token)) throw new DeniedException(HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(DeniedException.class)
    ResponseEntity<Problem> handleDenied(DeniedException e) {
        return ResponseEntity.status(e.status).body(new Problem("нужен ключ Пульта: /video token " + VideoApiTokenService.OWNER_NAME));
    }

    @ExceptionHandler(VideoDeskService.StaleCardException.class)
    ResponseEntity<Problem> handleStale() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new Problem("карточку уже изменили, открой её заново"));
    }

    @GetMapping("/projects")
    public List<Item> getBoard() {
        List<VideoProject> all = new ArrayList<>(projectService.getLatest(BANK, BANK_LIMIT));
        all.addAll(projectService.getLatest(WORK, WORK_LIMIT));
        List<VideoProject> published = projectService.getLatest(EnumSet.of(Status.PUBLISHED), PUBLISHED_LIMIT);
        all.addAll(published);
        Map<Long, Long> views = projectService.getViews(published.stream().map(VideoProject::getId).toList());
        return all.stream().map(p -> Item.of(p, views.get(p.getId()))).toList();
    }

    /** Просмотры ролика по его ссылке. По ним ИИ видит, какие темы заходят. */
    @PutMapping("/stats")
    public ResponseEntity<?> saveStats(@RequestBody StatsRequest request) {
        if (!request.isComplete()) return buildBad("нужны url и views");
        return projectService.saveStats(request.url(), request.views(), request.likes(), request.comments())
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    /** Отказы автора и то, что отсеял ИИ: можно вернуть. */
    @GetMapping("/projects/hidden")
    public List<Item> getHidden() {
        return projectService.getLatest(HIDDEN, HIDDEN_LIMIT).stream().map(Item::of).toList();
    }

    @PostMapping("/projects/{id}/actions")
    public ResponseEntity<?> act(@PathVariable("id") Long id, @RequestBody ActionRequest request) {
        if (request.action() == null) return buildBad("нет действия");
        return buildAnswer(id, deskService.act(id, request.action()));
    }

    @PostMapping("/projects/{id}/note")
    public ResponseEntity<?> addNote(@PathVariable("id") Long id, @RequestBody TextRequest request) {
        String problem = findTextProblemOrNull(request.trimmed());
        return problem != null ? buildBad(problem) : buildAnswer(id, deskService.addNote(id, request.trimmed()));
    }

    @PutMapping("/projects/{id}/card")
    public ResponseEntity<?> saveCard(@PathVariable("id") Long id, @RequestBody CardRequest request) {
        if (request.card() == null) return buildBad("нет карточки");
        String problem = request.card().findProblemOrNull();
        return problem != null ? buildBad(problem)
                : buildAnswer(id, deskService.saveCard(id, request.updated(), request.card()));
    }

    @PostMapping("/topics")
    public ResponseEntity<?> addTopic(@RequestBody TextRequest request) {
        String problem = findTextProblemOrNull(request.trimmed());
        return problem != null ? buildBad(problem) : ResponseEntity.ok(Item.of(deskService.addTopic(request.trimmed())));
    }

    @PostMapping("/scripts")
    public ResponseEntity<?> addScript(@RequestBody TextRequest request) {
        String text = request.trimmed();
        if (text.length() < VideoDeskService.MIN_OWN_SCRIPT) return buildBad("для сценария текст слишком короткий");
        String problem = findTextProblemOrNull(text);
        return problem != null ? buildBad(problem) : ResponseEntity.ok(Item.of(deskService.addScript(text)));
    }

    /** started=false — поиск уже идёт. */
    @PostMapping("/run")
    public Started run() {
        return new Started(pipeline.startTopics());
    }

    @GetMapping("/settings")
    public Settings getSettings() {
        return new Settings(ruleService.getFocusOrNull(),
                ruleService.getBans().stream().map(ban -> new Ban(ban.getId(), ban.getText())).toList(),
                sourceService.getAll().stream().filter(s -> s.getPurpose() == ContentSource.Purpose.VIDEO)
                        .map(s -> new Source(s.getId(), s.getName(), Boolean.TRUE.equals(s.getActive()), s.getLastError()))
                        .toList());
    }

    /** Пустой текст — без главной темы. */
    @PutMapping("/settings/focus")
    public ResponseEntity<?> setFocus(@RequestBody TextRequest request) {
        String text = request.trimmed();
        if (text.length() > VideoRuleService.MAX_TEXT) return buildBad("длинно, уложись в " + VideoRuleService.MAX_TEXT + " символов");
        ruleService.setFocus(text.isEmpty() ? null : text);
        return ResponseEntity.ok(getSettings());
    }

    @PostMapping("/settings/bans")
    public ResponseEntity<?> addBan(@RequestBody TextRequest request) {
        String text = request.trimmed();
        if (text.isEmpty()) return buildBad("пустой текст");
        if (text.length() > VideoRuleService.MAX_TEXT) return buildBad("длинно, уложись в " + VideoRuleService.MAX_TEXT + " символов");
        ruleService.addBan(text);
        return ResponseEntity.ok(getSettings());
    }

    @DeleteMapping("/settings/bans/{id}")
    public Settings removeBan(@PathVariable("id") Long id) {
        ruleService.removeBan(id);
        return getSettings();
    }

    @PutMapping("/settings/sources/{id}")
    public ResponseEntity<?> setSource(@PathVariable("id") Long id, @RequestBody ActiveRequest request) {
        // источники постов канала Пульт не трогает
        ContentSource source = sourceService.findById(id)
                .filter(s -> s.getPurpose() == ContentSource.Purpose.VIDEO).orElse(null);
        if (source == null) return ResponseEntity.notFound().build();
        sourceService.setActive(source, request.active());
        return ResponseEntity.ok(getSettings());
    }

    private ResponseEntity<?> buildAnswer(Long id, Optional<VideoProject> changed) {
        if (changed.isPresent()) return ResponseEntity.ok(Item.of(changed.get()));
        return projectService.findById(id)
                .<ResponseEntity<?>>map(p -> ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(new Problem("ролик уже на другом этапе: " + VideoMessages.getStatusName(p.getStatus()))))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static String findTextProblemOrNull(String text) {
        if (text.isEmpty()) return "пустой текст";
        return text.length() > MAX_TEXT ? "слишком длинный текст" : null;
    }

    private static ResponseEntity<Problem> buildBad(String error) {
        return ResponseEntity.badRequest().body(new Problem(error));
    }
}
