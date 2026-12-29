package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.caloriebot.referral.UtmLink;
import com.kuklin.manageapp.bots.caloriebot.referral.UtmService;
import com.kuklin.manageapp.bots.caloriebot.referral.telegram.InviteLinks;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Ссылки на калорийного бота с меткой: Пульт создаёт свою на каждый ролик и аккаунт, Claude — любую по просьбе.
 * Ключ тот же, что у остальных запросов роликов.
 */
@RestController
@RequestMapping("/video/utm")
@RequiredArgsConstructor
@Hidden
public class VideoUtmController {
    private static final int MAX_TITLE = 200;
    private static final String TELEGRAM = "telegram";

    private final VideoApiTokenService tokenService;
    private final UtmService utmService;
    private final InviteLinks inviteLinks;

    /** bonusDays — дней Premium новичку, null — как у формы в боте (7). */
    public record LinkRequest(String code, String title, String platform, Integer bonusDays) {
    }

    public record Link(String code, String url, int bonusDays) {
    }

    public record Problem(String error) {
    }

    /** Повтор с тем же кодом и названием отдаёт прежнюю ссылку. Тот же код с другим названием — 409. */
    @PostMapping
    public ResponseEntity<?> createLink(
            @RequestHeader(value = VideoController.TOKEN_HEADER, required = false) String token,
            @RequestBody LinkRequest request) {
        if (!tokenService.isValid(token)) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();

        String title = request.title() == null ? "" : request.title().trim();
        if (title.isEmpty() || title.length() > MAX_TITLE) return buildBad("нужно название до " + MAX_TITLE + " символов");
        String code = UtmService.normalizeCode(request.code());
        if (code == null) return buildBad("нужен код");
        UtmService.CodeProblem problem = utmService.getCodeProblemOrNull(code);
        if (problem == UtmService.CodeProblem.INVALID) {
            return buildBad("код: латиница, цифры, _ и -, от " + UtmService.CODE_MIN_LENGTH + " до " + UtmService.CODE_MAX_LENGTH + " символов");
        }
        if (problem == UtmService.CodeProblem.RESERVED) return buildBad("такие коды бот создаёт сам, возьми другой");

        UtmLink.OwnerType ownerType = TELEGRAM.equals(request.platform()) ? UtmLink.OwnerType.TG_CHANNEL : UtmLink.OwnerType.WEB;
        return utmService.getOrCreateLink(code, title, ownerType, request.bonusDays())
                .<ResponseEntity<?>>map(link -> ResponseEntity.ok(
                        new Link(link.getCode(), inviteLinks.buildBotUrl(link.getCode()), link.getBonusDays())))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(new Problem("код " + code + " занят другой ссылкой")));
    }

    private static ResponseEntity<?> buildBad(String error) {
        return ResponseEntity.badRequest().body(new Problem(error));
    }
}
