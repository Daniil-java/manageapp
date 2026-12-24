package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.channelposter.video.VideoProject.Status;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

/**
 * API роликов для Claude (сценарии) и Пульта (тексты и ссылки).
 * Авторизация — ключ из команды «/video token имя» в боте канала, заголовок X-Video-Token.
 * «Ок» на сценарий через API дать нельзя: это делает только админ кнопкой в боте.
 * <p>
 * Ошибки отдаём через ResponseEntity: общий обработчик превращает любое исключение в 500.
 */
@RestController
@RequestMapping("/video/projects")
@RequiredArgsConstructor
@Hidden
public class VideoController {
    public static final String TOKEN_HEADER = "X-Video-Token";
    private static final int LIST_LIMIT = 100;

    private static final Set<Status> CAN_FINALIZE = EnumSet.of(Status.DRAFT, Status.REVIEW, Status.APPROVED);
    /** Куда программа может перевести ролик и откуда. */
    private static final Map<Status, Set<Status>> MOVES = Map.of(
            Status.IN_WORK, EnumSet.of(Status.APPROVED, Status.READY),
            Status.READY, EnumSet.of(Status.IN_WORK));

    private final VideoApiTokenService tokenService;
    private final VideoProjectService projectService;
    private final VideoNotifier notifier;

    public record Brief(Long id, Status status, String title, Integer score, String note, Instant updated) {
    }

    public record Details(Long id, Status status, String title, String pitch, String url, String sourceName,
                          String sourceText, boolean ownScript, String note, VideoCard draft, VideoCard finalCard, List<Link> links,
                          Instant updated) {
    }

    /** Просмотры и лайки только в ответах: присылает их Пульт через /video/desk/stats. */
    public record Link(String platform, String lang, String account, String url, Long views, Long likes) {
        boolean isComplete() {
            return isFilled(platform, 20) && isFilled(lang, 5) && isFilled(account, 200)
                    && isFilled(url, 1000) && url.startsWith("https://");
        }

        private static boolean isFilled(String value, int max) {
            return value != null && !value.isBlank() && value.length() <= max;
        }
    }

    public record StatusRequest(Status status) {
    }

    public record Problem(String error) {
    }

    @GetMapping
    public ResponseEntity<?> getProjects(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @RequestParam("status") List<Status> statuses) {
        if (!tokenService.isValid(token)) return buildUnauthorized();
        return ResponseEntity.ok(projectService.getLatest(statuses, LIST_LIMIT).stream()
                .map(p -> new Brief(p.getId(), p.getStatus(), p.getDisplayTitle(), p.getScore(), p.getNote(), p.getUpdated()))
                .toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getProject(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @PathVariable("id") Long id) {
        if (!tokenService.isValid(token)) return buildUnauthorized();
        return projectService.findById(id)
                .<ResponseEntity<?>>map(p -> ResponseEntity.ok(buildDetails(p)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Доведённый сценарий: уходит админу на «Ок». Правка одобренного сценария снова требует «Ок». */
    @PutMapping("/{id}/final")
    public ResponseEntity<?> saveFinal(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @PathVariable("id") Long id,
            @RequestBody VideoCard card) {
        if (!tokenService.isValid(token)) return buildUnauthorized();
        String problem = card.findProblemOrNull();
        if (problem != null) return ResponseEntity.badRequest().body(new Problem(problem));

        String json = projectService.buildCardJson(card);
        Optional<VideoProject> saved = projectService.change(id, CAN_FINALIZE,
                p -> p.setFinalCard(json).setNote(null).setStatus(Status.REVIEW));
        saved.ifPresent(p -> notifier.sendReview(p, card));
        return buildAnswer(id, saved);
    }

    /** Ход сборки: IN_WORK — начали, READY — видео готово. */
    @PostMapping("/{id}/status")
    public ResponseEntity<?> setStatus(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @PathVariable("id") Long id,
            @RequestBody StatusRequest request) {
        if (!tokenService.isValid(token)) return buildUnauthorized();
        Set<Status> from = request.status() == null ? null : MOVES.get(request.status());
        if (from == null) return ResponseEntity.badRequest().body(new Problem("можно только IN_WORK и READY"));

        Optional<VideoProject> saved = projectService.change(id, from, p -> p.setStatus(request.status()));
        saved.filter(p -> p.getStatus() == Status.READY)
                .ifPresent(p -> notifier.sendStatus(p, "🎬 Ролик готов, можно публиковать из Пульта:"));
        return buildAnswer(id, saved);
    }

    /** Ссылка на публикацию — присылает Пульт после отправки. */
    @PostMapping("/{id}/links")
    public ResponseEntity<?> addLink(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @PathVariable("id") Long id,
            @RequestBody Link link) {
        if (!tokenService.isValid(token)) return buildUnauthorized();
        if (!link.isComplete()) return ResponseEntity.badRequest().body(new Problem("нужны platform, lang, account и https-ссылка"));
        return buildAnswer(id, projectService.addLink(id, new VideoLink()
                .setPlatform(link.platform()).setLang(link.lang()).setAccount(link.account()).setUrl(link.url())));
    }

    private ResponseEntity<?> buildAnswer(Long id, Optional<VideoProject> saved) {
        if (saved.isPresent()) return ResponseEntity.ok(buildDetails(saved.get()));
        return projectService.findById(id)
                .<ResponseEntity<?>>map(p -> ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(new Problem("ролик сейчас в статусе " + p.getStatus())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private Details buildDetails(VideoProject p) {
        List<Link> links = projectService.getLinks(p.getId()).stream()
                .map(l -> new Link(l.getPlatform(), l.getLang(), l.getAccount(), l.getUrl(), l.getViews(), l.getLikes()))
                .toList();
        return new Details(p.getId(), p.getStatus(), p.getDisplayTitle(), p.getPitch(), p.getUrl(), p.getSourceName(),
                p.getContent(), p.isOwnScript(), p.getNote(), projectService.parseCardOrNull(p.getDraft()),
                projectService.parseCardOrNull(p.getFinalCard()), links, p.getUpdated());
    }

    private static ResponseEntity<?> buildUnauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }
}
