package com.kuklin.manageapp.bots.caloriebot.referral;

import com.kuklin.manageapp.bots.caloriebot.referral.UtmReportRepository.BonusGrantsRow;
import com.kuklin.manageapp.bots.caloriebot.referral.UtmReportRepository.PaymentsRow;
import com.kuklin.manageapp.bots.caloriebot.referral.UtmReportRepository.SourceFunnelRow;
import com.kuklin.manageapp.bots.caloriebot.referral.UtmReportRepository.TopReferrerRow;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderService.TypeStats;
import com.kuklin.manageapp.bots.caloriebot.reminder.ReminderType;
import com.kuklin.manageapp.bots.caloriebot.report.pdf.ReportHtml;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Отчёт по источникам калорийного бота: откуда приходят новые пользователи, кто из них ведёт дневник и платит.
 * Для админов (/utmstats, вечерний отчёт метрик), поэтому тексты здесь, по-русски, а не в словарях бота.
 * <p>
 * Воронка — по когорте: пришедшие за период и что они сделали к сегодняшнему дню. Источник — первая UTM-ссылка
 * (utm_attributions); реферальные ссылки ref&lt;id&gt; собраны в одну строку «ref*», посты канала zch&lt;id&gt; — в «zch*»,
 * ролики v&lt;номер&gt;_... — в «v*», пришедшие без ссылки — «—».
 */
@Service
@RequiredArgsConstructor
public class UtmReportService {

    public static final int DEFAULT_DAYS = 30;
    public static final int MAX_DAYS = 365;
    static final int TOP_REFERRERS = 5;
    static final String REFERRAL_GROUP = UtmService.REFERRAL_CODE_PREFIX + "*";
    static final String CHANNEL_POST_GROUP = UtmService.CHANNEL_POST_CODE_PREFIX + "*";
    static final String VIDEO_GROUP = UtmService.VIDEO_CODE_PREFIX + "*";
    /** Строк в разбивке по роликам: длиннее сообщение Telegram не примет. */
    static final int MAX_VIDEO_ROWS = 40;
    static final String NO_SOURCE = "—";
    private static final int LABEL_WIDTH = 14;
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("dd.MM");
    private static final Map<String, String> BONUS_LABELS = Map.of(
            ReferralRewardService.INVITED_PLAN_CODE, "другу за первое блюдо",
            ReferralRewardService.INVITER_PLAN_CODE, "за активного друга",
            ReferralRewardService.FRIEND_PAID_PLAN_CODE, "за оплату друга");
    private static final Map<ReminderType, String> REMINDER_LABELS = Map.of(
            ReminderType.FIRST_DISH_FIRST, "без блюд, 1-е",
            ReminderType.FIRST_DISH_SECOND, "без блюд, 2-е",
            ReminderType.FIRST_DISH_THIRD, "без блюд, 3-е",
            ReminderType.FIRST_DAY_EVENING, "вечер 1-го дня",
            ReminderType.SECOND_DAY, "второй день",
            ReminderType.FIRST_WEEK, "итоги 1-й недели",
            ReminderType.STREAK_AT_RISK, "серия под угрозой",
            ReminderType.COMEBACK_DAY, "пропустил день",
            ReminderType.COMEBACK_LONG, "пропал 4–5 дн.",
            ReminderType.MEAL, "давно не ел");

    private final UtmReportRepository utmReportRepository;
    private final ReferralRewardService referralRewardService;
    private final ReminderService reminderService;

    /** Источник: переходы и воронка пришедших за период. */
    public record SourceStats(String label, long clicks, long newUsers, long languageChosen, long firstDish,
                              long active, long paid, long stars) {

        SourceStats plus(SourceStats other) {
            return new SourceStats(label, clicks + other.clicks, newUsers + other.newUsers,
                    languageChosen + other.languageChosen, firstDish + other.firstDish, active + other.active,
                    paid + other.paid, stars + other.stars);
        }
    }

    /** Сводка за последние days дней: все источники, рефералка, топ пригласивших. */
    @Transactional(readOnly = true)
    public String buildReport(int days) {
        Instant to = Instant.now();
        Instant from = to.minus(Duration.ofDays(days));
        List<SourceStats> sources = getSourceStats(from, to);
        SourceStats total = getTotal(sources);
        long organic = sources.stream().filter(s -> s.label().equals(NO_SOURCE)).mapToLong(SourceStats::newUsers).sum();
        PaymentsRow payments = utmReportRepository.findPayments(from, to);

        StringBuilder sb = new StringBuilder()
                .append("📊 <b>Источники за ").append(days).append(" дн.</b> (")
                .append(formatDay(from)).append("–").append(formatDay(to)).append(", UTC)\n")
                .append("Пришли за период и что сделали к сегодняшнему дню.\n\n")
                .append("Новых: <b>").append(total.newUsers()).append("</b> · по ссылкам ")
                .append(total.newUsers() - organic).append(" · сами ").append(organic).append('\n')
                .append("Оплат за период (все пользователи): ").append(payments.getPayments())
                .append(" · ").append(payments.getStars()).append(" ⭐\n\n");

        if (sources.isEmpty()) {
            sb.append("Новых и переходов за период нет.\n");
        } else {
            sb.append("<pre>").append(buildTable(sources, total)).append("</pre>\n")
                    .append("3дн — блюда в ").append(referralRewardService.getActivationDays())
                    .append(" разных дня за первые ").append(referralRewardService.getActivationWindowDays())
                    .append(" дней. ").append(REFERRAL_GROUP).append(" — друзья, ").append(CHANNEL_POST_GROUP)
                    .append(" — посты канала, ").append(VIDEO_GROUP)
                    .append(" — ролики, ").append(NO_SOURCE).append(" — без ссылки.\n")
                    .append("Подробно: /utmstats код [дни], по роликам: /utmstats v [дни]\n");
        }

        sb.append('\n').append(buildReminderSection(reminderService.getStats(from, to)));
        sb.append('\n').append(buildReferralSection(from, to, sources));
        return sb.toString();
    }

    /** Сколько ушло напоминаний каждого типа и после скольких записали блюдо — что из них работает. */
    static String buildReminderSection(List<TypeStats> stats) {
        StringBuilder sb = new StringBuilder("🔔 <b>Напоминания</b> → записали блюдо в течение ")
                .append(ReminderService.ACTED_WINDOW.toHours()).append(" ч\n");
        if (stats.isEmpty()) {
            return sb.append("За период не было.\n").toString();
        }
        long sent = 0;
        long acted = 0;
        for (TypeStats s : stats) {
            sb.append("• ").append(REMINDER_LABELS.getOrDefault(s.type(), s.type().name())).append(": ")
                    .append(s.sent()).append(" → ").append(s.acted())
                    .append(" (").append(getPercent(s.acted(), s.sent())).append(")\n");
            sent += s.sent();
            acted += s.acted();
        }
        return sb.append("Всего: ").append(sent).append(" → ").append(acted)
                .append(" (").append(getPercent(acted, sent)).append(")\n").toString();
    }

    /**
     * Воронка одного источника за последние days дней. code — код ссылки, «ref» / «zch» (с «*» или без) — вся группа.
     * «v» — разбивка по всем роликам, «v28» — по ссылкам ролика 28.
     */
    @Transactional(readOnly = true)
    public String buildCodeReport(String code, int days) {
        Instant to = Instant.now();
        Instant from = to.minus(Duration.ofDays(days));
        String query = normalizeQuery(code);
        if (isVideoGroupQuery(query)) {
            return buildVideoReport(query, days, from, to);
        }
        // Один ролик на одной площадке показываем отдельно, остальное — строкой общей таблицы
        boolean video = UtmService.isVideoCode(query);
        String label = video ? query : getGroupLabel(query);
        SourceStats stats = getSourceStats(from, to, video ? UtmReportService::getCodeLabel : UtmReportService::getGroupLabel).stream()
                .filter(s -> s.label().equals(label))
                .findFirst()
                .orElse(null);
        String title = "📊 <b>" + ReportHtml.escapeHtml(label) + "</b> за " + days + " дн.\n";
        if (stats == null) {
            return title + "Ни переходов, ни новых за период.";
        }
        long base = stats.newUsers();
        return title
                + "Переходов: " + stats.clicks() + '\n'
                + "Новых: <b>" + base + "</b>\n"
                + "Выбрали язык: " + stats.languageChosen() + " (" + getPercent(stats.languageChosen(), base) + ")\n"
                + "Первое блюдо: " + stats.firstDish() + " (" + getPercent(stats.firstDish(), base) + ")\n"
                + "Блюда в " + referralRewardService.getActivationDays() + "+ дня за первую неделю: "
                + stats.active() + " (" + getPercent(stats.active(), base) + ")\n"
                + "Оплатили: " + stats.paid() + " (" + getPercent(stats.paid(), base) + ") · " + stats.stars() + " ⭐";
    }

    /** Каждая ссылка роликов отдельной строкой и итог. query — «v» или «v28». */
    private String buildVideoReport(String query, int days, Instant from, Instant to) {
        boolean all = query.equals(UtmService.VIDEO_CODE_PREFIX);
        List<SourceStats> videos = getSourceStats(from, to, UtmReportService::getCodeLabel).stream()
                .filter(s -> UtmService.isVideoCode(s.label()))
                .filter(s -> all || s.label().equals(query) || s.label().startsWith(query + "_"))
                .toList();
        String title = "🎬 <b>" + (all ? "Ролики" : "Ролик " + query) + "</b> за " + days + " дн.\n";
        if (videos.isEmpty()) {
            return title + "Ни переходов, ни новых за период.";
        }
        List<SourceStats> shown = videos.subList(0, Math.min(MAX_VIDEO_ROWS, videos.size()));
        String rest = videos.size() > shown.size() ? "\nПоказаны первые " + shown.size() + " из " + videos.size() : "";
        return title + "<pre>" + buildTable(shown, getTotal(videos)) + "</pre>" + rest;
    }

    /** Строка для вечернего отчёта метрик: новые за день по источникам и оплаты дня. */
    @Transactional(readOnly = true)
    public String buildDailyLine(LocalDate day, ZoneId zone) {
        Instant from = day.atStartOfDay(zone).toInstant();
        Instant to = day.plusDays(1).atStartOfDay(zone).toInstant();
        List<SourceStats> sources = getSourceStats(from, to);
        long newUsers = sources.stream().mapToLong(SourceStats::newUsers).sum();
        long organic = sources.stream().filter(s -> s.label().equals(NO_SOURCE)).mapToLong(SourceStats::newUsers).sum();
        PaymentsRow payments = utmReportRepository.findPayments(from, to);
        return "📈 Калорийный бот: новых " + newUsers + " (по ссылкам " + (newUsers - organic) + ", сами " + organic
                + ") · оплат " + payments.getPayments() + " · " + payments.getStars() + " ⭐";
    }

    /** Источники за [from, to): ref*, zch* и v* собраны в группы, сортировка — по новым, затем по переходам. */
    List<SourceStats> getSourceStats(Instant from, Instant to) {
        return getSourceStats(from, to, UtmReportService::getGroupLabel);
    }

    private List<SourceStats> getSourceStats(Instant from, Instant to, UnaryOperator<String> labels) {
        Map<String, SourceStats> byLabel = new LinkedHashMap<>();
        int activeDays = referralRewardService.getActivationDays();
        int windowDays = referralRewardService.getActivationWindowDays();
        for (SourceFunnelRow row : utmReportRepository.findSourceFunnels(from, to, activeDays, windowDays)) {
            String label = labels.apply(row.getCode());
            byLabel.merge(label, new SourceStats(label, 0, row.getNewUsers(), row.getLanguageChosen(),
                    row.getFirstDish(), row.getActive(), row.getPaid(), row.getStars()), SourceStats::plus);
        }
        for (UtmReportRepository.CodeClicksRow row : utmReportRepository.findClicks(from, to)) {
            String label = labels.apply(row.getCode());
            byLabel.merge(label, new SourceStats(label, row.getClicks(), 0, 0, 0, 0, 0, 0), SourceStats::plus);
        }
        List<SourceStats> sources = new ArrayList<>(byLabel.values());
        sources.sort(Comparator.comparingLong(SourceStats::newUsers).reversed()
                .thenComparing(Comparator.comparingLong(SourceStats::clicks).reversed()));
        return sources;
    }

    /** Строка таблицы для кода: реферальные и посты канала — группой, без кода — «—». */
    static String getGroupLabel(String code) {
        if (code == null) {
            return NO_SOURCE;
        }
        if (code.startsWith(UtmService.REFERRAL_CODE_PREFIX)) {
            return REFERRAL_GROUP;
        }
        if (code.startsWith(UtmService.CHANNEL_POST_CODE_PREFIX)) {
            return CHANNEL_POST_GROUP;
        }
        return UtmService.isVideoCode(code) ? VIDEO_GROUP : code;
    }

    private static String getCodeLabel(String code) {
        return code == null ? NO_SOURCE : code;
    }

    /** «v» — все ролики, «v28» — все ссылки ролика 28. */
    private static boolean isVideoGroupQuery(String query) {
        return query.equals(UtmService.VIDEO_CODE_PREFIX) || (UtmService.isVideoCode(query) && query.indexOf('_') < 0);
    }

    /** Код из команды → строка таблицы: «ref», «ref*», «ref123» — группа друзей; так же «zch». */
    static String getLabelForQuery(String code) {
        return getGroupLabel(normalizeQuery(code));
    }

    private static String normalizeQuery(String code) {
        String normalized = code.trim().toLowerCase();
        if (normalized.endsWith("*")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static SourceStats getTotal(List<SourceStats> sources) {
        return sources.stream().reduce(new SourceStats("итого", 0, 0, 0, 0, 0, 0, 0), SourceStats::plus);
    }

    /** Моноширинная таблица для &lt;pre&gt;: метка обрезана до LABEL_WIDTH символов. */
    static String buildTable(List<SourceStats> sources, SourceStats total) {
        StringBuilder sb = new StringBuilder(String.format("%-" + LABEL_WIDTH + "s %5s %4s %4s %4s %3s %3s %5s%n",
                "источник", "клик", "нов", "язык", "блюд", "3дн", "опл", "⭐"));
        List<SourceStats> rows = new ArrayList<>(sources);
        rows.add(total);
        for (SourceStats s : rows) {
            String label = s.label().length() > LABEL_WIDTH ? s.label().substring(0, LABEL_WIDTH - 1) + "…" : s.label();
            sb.append(String.format("%-" + LABEL_WIDTH + "s %5d %4d %4d %4d %3d %3d %5d%n",
                    ReportHtml.escapeHtml(label), s.clicks(), s.newUsers(), s.languageChosen(), s.firstDish(),
                    s.active(), s.paid(), s.stars()));
        }
        return sb.toString();
    }

    private String buildReferralSection(Instant from, Instant to, List<SourceStats> sources) {
        StringBuilder sb = new StringBuilder("🎁 <b>Рефералка</b>\n");
        sources.stream().filter(s -> s.label().equals(REFERRAL_GROUP)).findFirst().ifPresentOrElse(
                ref -> sb.append("Приглашённых: ").append(ref.newUsers())
                        .append(" · ведут дневник ").append(ref.active())
                        .append(" · оплатили ").append(ref.paid()).append(" (").append(ref.stars()).append(" ⭐)\n"),
                () -> sb.append("Приглашённых за период нет.\n"));

        List<BonusGrantsRow> grants = utmReportRepository.findBonusGrants(from, to);
        if (grants.isEmpty()) {
            sb.append("Бонусных дней не выдано.\n");
        } else {
            long totalDays = grants.stream().mapToLong(BonusGrantsRow::getDays).sum();
            sb.append("Выдано Premium: <b>").append(totalDays).append(" дн.</b>\n");
            for (BonusGrantsRow grant : grants) {
                sb.append("• ").append(BONUS_LABELS.getOrDefault(grant.getPlanCode(), grant.getPlanCode()))
                        .append(": ").append(grant.getGrants()).append(" раз, ").append(grant.getDays()).append(" дн.\n");
            }
        }

        List<TopReferrerRow> top = utmReportRepository.findTopReferrers(from, to, TOP_REFERRERS);
        if (!top.isEmpty()) {
            sb.append("Топ пригласивших:\n");
            for (TopReferrerRow row : top) {
                String name = row.getUsername() != null ? "@" + ReportHtml.escapeHtml(row.getUsername()) : "без username";
                sb.append("• ").append(name).append(" (id ").append(row.getReferrerAppUserId()).append("): пришли ")
                        .append(row.getInvited()).append(" · активны ").append(row.getActivated())
                        .append(" · оплатили ").append(row.getPaid()).append('\n');
            }
        }
        return sb.toString();
    }

    /** Доля part от total в процентах, «—» — если total = 0. */
    static String getPercent(long part, long total) {
        return total == 0 ? NO_SOURCE : Math.round(part * 100.0 / total) + "%";
    }

    private static String formatDay(Instant instant) {
        return DAY_FORMAT.format(instant.atZone(ZoneOffset.UTC));
    }
}
