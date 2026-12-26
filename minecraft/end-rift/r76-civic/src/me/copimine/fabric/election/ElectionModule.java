package me.copimine.fabric.election;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import me.copimine.fabric.PublicFeed;
import me.copimine.fabric.PlayerMenu;
import net.minecraft.ChatFormatting;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import static net.minecraft.commands.Commands.*;

/**
 * Durable election state machine integrated with the single-treasury civic store.
 */
public final class ElectionModule implements DedicatedServerModInitializer {
    private static ElectionModule INSTANCE;
    private static volatile CivicStateStore CIVIC_INSTANCE;
    public enum Phase { IDLE, APPLICATIONS, REVIEW, CAMPAIGN, DEBATES, VOTING, COUNTING, SECOND_ROUND, PRESIDENT }
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("copimine/election.properties");
    private static final Path CIVIC_FILE = FabricLoader.getInstance().getConfigDir().resolve("copimine/civic-state.json");
    private Phase phase = Phase.IDLE;
    private int cycle = 1;
    private long termEnd;
    private UUID president;
    private String presidentName = "";
    private final LinkedHashMap<UUID, String> applications = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, String> candidates = new LinkedHashMap<>();
    private final LinkedHashSet<UUID> rejected = new LinkedHashSet<>();
    private final LinkedHashMap<UUID, UUID> votes = new LinkedHashMap<>();
    private final LinkedHashSet<UUID> secondRound = new LinkedHashSet<>();
    private final LinkedHashMap<UUID, String> names = new LinkedHashMap<>();
    private final List<History> history = new ArrayList<>();
    private Properties committed;
    final ElectionLedger ledger = new ElectionLedger();
    private final Set<UUID> duplicateAttempts = new HashSet<>();
    private record VoteReceipt(UUID voter, UUID candidate, BridgeReply reply) {}
    private final LinkedHashMap<UUID, VoteReceipt> siteVoteReceipts = new LinkedHashMap<>();
    volatile Map<String, Object> publicElection = Map.of();
    private static final Set<String> SUBJECTS = Set.of("approve", "reject", "publish_mandate", "dismiss_mandate", "repeal_mandate");
    private static final List<String> OPERATIONS = List.of("open", "review", "campaign", "debates", "voting",
            "count", "confirm", "annul", "approve", "reject", "publish_mandate", "dismiss_mandate", "repeal_mandate");
    public record BridgeReply(int status, Object data, String code) {}
    private static BridgeReply ok(Object body) { return new BridgeReply(200, body, ""); }
    private static BridgeReply error(int status, String code) { return new BridgeReply(status, Map.of(), code); }
    public record History(int cycle, String president, long endedAt) {}

    static CivicStateStore civic() {
        CivicStateStore c = CIVIC_INSTANCE;
        if (c == null) {
            synchronized (ElectionModule.class) {
                if (CIVIC_INSTANCE == null) CIVIC_INSTANCE = new CivicStateStore(CIVIC_FILE);
                c = CIVIC_INSTANCE;
            }
        }
        return c;
    }

    @Override public void onInitializeServer() {
        INSTANCE = this;
        civic();
        PlayerMenu.register(PlayerMenu.Service.ELECTION, this::physicalAction);
        try { committed = ElectionStore.read(FILE); restore(committed); }
        catch (IOException e) { throw new IllegalStateException("Cannot read election state", e); }
        publish();
        CivicRoles.start(this);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            CivicRoles.tick(server);
            if (server.getTickCount() % 200 == 0) {
                long now = System.currentTimeMillis();
                if (phase == Phase.PRESIDENT && now >= termEnd) {
                    int old = cycle;
                    clearCycle();
                    civic().clearImpeachOnTermEnd();
                    ledger.commitGame("system", "term_expired", Integer.toString(old), "Срок полномочий истёк", now);
                    if (commit(null)) duplicateAttempts.clear();
                } else if (termActive() && civic().resolveExpiredImpeach(now)) {
                    int old = cycle;
                    ledger.seal(cycle, round, "IMPEACHED", now, votes.size());
                    clearCycle();
                    ledger.commitGame("system", "president_impeached", Integer.toString(old), "Президент отстранён голосованием", now);
                    if (commit(null)) duplicateAttempts.clear();
                }
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            var root = literal("cmelection").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                    .executes(c -> status(c.getSource()));
            root.then(literal("menu").executes(c -> menu(c.getSource(), 0))
                .then(argument("index", IntegerArgument.integer(0, 1000))
                .executes(c -> menu(c.getSource(), IntegerArgument.getInteger(c, "index")))));
            root.then(literal("ballot").then(argument("key", StringArgument.word())
                .executes(c -> {
                    String key = StringArgument.getString(c, "key");
                    for (UUID id : candidates.keySet()) if (key.equals(ballotKey(id))) return vote(c.getSource(), id);
                    return electionFeedback(c.getSource(), "Бюллетень устарел. Проверьте текущий тур.", false);
                })));
            root.then(literal("status").executes(c -> status(c.getSource())));
            root.then(literal("apply").then(argument("program", net.minecraft.commands.arguments.MessageArgument.message())
                .executes(c -> apply(c.getSource(), net.minecraft.commands.arguments.MessageArgument.getMessage(c, "program").getString()))));
            root.then(literal("program").then(argument("program", net.minecraft.commands.arguments.MessageArgument.message())
                .executes(c -> editProgram(c.getSource(), net.minecraft.commands.arguments.MessageArgument.getMessage(c, "program").getString()))));
            root.then(literal("withdraw").executes(c -> withdraw(c.getSource())));
            root.then(literal("vote").then(argument("candidate", EntityArgument.player()).executes(c -> vote(c.getSource(),
                EntityArgument.getPlayer(c, "candidate").getUUID()))));
            root.then(literal("results").executes(c -> results(c.getSource())));
            var admin = literal("admin").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .executes(c -> adminMenu(c.getSource()))
                .then(literal("applications").executes(c -> applications(c.getSource(), 1))
                    .then(argument("page", IntegerArgument.integer(1))
                        .executes(c -> applications(c.getSource(), IntegerArgument.getInteger(c, "page")))))
                .then(literal("application").then(argument("applicant", UuidArgument.uuid())
                    .executes(c -> application(c.getSource(), UuidArgument.getUuid(c, "applicant")))))
                .then(literal("audit").executes(c -> auditMenu(c.getSource(), 0))
                    .then(argument("before", LongArgument.longArg(1))
                        .executes(c -> auditMenu(c.getSource(), LongArgument.getLong(c, "before")))));
            var op = argument("revision", LongArgument.longArg(0));
            for (var action : OPERATIONS) {
                var operation = literal(action);
                if (SUBJECTS.contains(action)) operation.then(argument("subject", UuidArgument.uuid())
                    .then(argument("reason", StringArgument.greedyString()).executes(c -> localAdmin(c.getSource(),
                        LongArgument.getLong(c, "revision"), action, UuidArgument.getUuid(c, "subject"),
                        StringArgument.getString(c, "reason")))));
                else operation.then(argument("reason", StringArgument.greedyString()).executes(c -> localAdmin(c.getSource(),
                        LongArgument.getLong(c, "revision"), action, null, StringArgument.getString(c, "reason"))));
                op.then(operation);
            }
            admin.then(literal("op").then(op));
            for (var action : List.of("open", "review", "campaign", "debates", "voting", "count"))
                admin.then(literal(action).executes(c -> localAdmin(c.getSource(), ledger.revision(), action, null, "Штатный переход этапа")));
            admin.then(literal("close").executes(c -> localAdmin(c.getSource(), ledger.revision(), "count", null, "Подсчёт текущего тура")));
            for (var action : List.of("confirm", "annul"))
                admin.then(literal(action).then(argument("reason", StringArgument.greedyString())
                        .executes(c -> localAdmin(c.getSource(), ledger.revision(), action, null, StringArgument.getString(c, "reason")))));
            root.then(admin);
            dispatcher.register(root);
            dispatcher.register(literal("president").executes(c -> {
                var p = player(c.getSource());
                if (!CivicRoles.president(p)) {
                    c.getSource().sendFailure(Component.literal("Кабинет доступен действующему президенту."));
                    return 0;
                }
                ElectionMenus.cabinet(this, p);
                return 1;
            }));
        });
    }

    private static final int REVIEW_PAGE_SIZE = 6;
    private static final String REVIEW_COMMAND = "/cmelection admin applications";
    private int round = 1;
    public static void openTribune(ServerPlayer player) {
        if (INSTANCE == null) { me.copimine.fabric.Panel.show(player, "offline", "Выборы ещё не инициализированы"); return; }
        if (player.isShiftKeyDown() && INSTANCE.votingOpen()) INSTANCE.showMenu(player, 0, "Урна • выберите кандидата и подтвердите голос.", false);
        else INSTANCE.civicMenu(player);
    }
    boolean votingOpen() { return phase == Phase.VOTING || phase == Phase.SECOND_ROUND; }
    private void physicalAction(ServerPlayer p, PlayerMenu.Request req) {
        if (PlayerMenu.anchor(p, PlayerMenu.Service.ELECTION) == null) return;
        var source = p.createCommandSourceStack();
        switch (req.action()) {
            case ELECTION_OPEN -> showMenu(p, 0, "", false);
            case ELECTION_BROWSE -> {
                if (req.args() instanceof PlayerMenu.Index i) showMenu(p, i.value(), "", false);
            }
            case ELECTION_APPLY, ELECTION_PROGRAM -> {
                if (!(req.args() instanceof PlayerMenu.Text text)) return;
                if (req.action() == PlayerMenu.Action.ELECTION_PROGRAM && activePresident(p.getUUID())) {
                    draft(source, text.value()); return;
                }
                if (!validProgram(text.value())) {
                    electionFeedback(source, "Введите программу: от 1 до 800 символов.", false);
                    return;
                }
                if (req.action() == PlayerMenu.Action.ELECTION_APPLY) apply(source, text.value());
                else if (editProgram(source, text.value()) == 1) showMenu(p, 0, "Программа обновлена.", false);
            }
            case ELECTION_WITHDRAW -> {
                if (!withdrawable(p.getUUID())) electionFeedback(source, "Ваше участие сейчас нельзя отменить.", false);
                else if (withdraw(source) == 1) showMenu(p, 0, "Участие отменено.", false);
                else showMenu(p, 0, "Не удалось снять заявку. Проверьте участие.", false);
            }
            case ELECTION_BALLOT -> {
                if (!(req.args() instanceof PlayerMenu.Text key)) return;
                for (var id : eligible()) if (ballotKey(id).equals(key.value())) { vote(source, id); return; }
                electionFeedback(source, "Бюллетень устарел. Проверьте текущий тур.", false);
            }
            case ELECTION_RESULTS -> civicMenu(p);
            default -> {}
        }
    }

    static boolean validProgram(String value) {
        return value != null && !value.isBlank() && value.length() <= 800
            && value.codePoints().noneMatch(Character::isISOControl);
    }
    private boolean withdrawable(UUID id) {
        return (phase == Phase.APPLICATIONS || phase == Phase.REVIEW || phase == Phase.CAMPAIGN || phase == Phase.DEBATES)
            && (applications.containsKey(id) || candidates.containsKey(id));
    }
    static String publicTally(Phase phase, String name, UUID id, Collection<UUID> votes) {
        if (phase != Phase.PRESIDENT || id == null) return "";
        return name + ": " + voteCount(votes.stream().filter(id::equals).count());
    }
    private static String voteCount(long n) {
        long units = n % 10, teens = n % 100;
        return n + " " + (teens >= 11 && teens <= 14 ? "голосов" : units == 1 ? "голос" : units >= 2 && units <= 4 ? "голоса" : "голосов");
    }
    private String ballotKey(UUID id) { return cycle + "-" + round + "-" + id; }
    private List<UUID> eligible() {
        return candidates.keySet().stream().filter(id -> secondRound.isEmpty() || secondRound.contains(id))
            .sorted(Comparator.comparing(this::name).thenComparing(Comparator.naturalOrder())).toList();
    }
    private int menu(CommandSourceStack src, int index) {
        var p = player(src); if (p == null) return 0;
        showMenu(p, index, "", true);
        return 1;
    }
    void showMenu(ServerPlayer p, int index, String feedback, boolean legacy) {
        var list = eligible();
        int i = Math.clamp(index, 0, Math.max(0, list.size() - 1));
        UUID id = list.isEmpty() ? null : list.get(i);
        boolean canVote = id != null && (phase == Phase.VOTING || phase == Phase.SECOND_ROUND)
                && !votes.containsKey(p.getUUID()) && !id.equals(p.getUUID());
        String stage = switch (phase) {
            case IDLE -> "Ожидание"; case APPLICATIONS -> "Регистрация"; case REVIEW -> "Рассмотрение";
            case CAMPAIGN -> "Кампания"; case DEBATES -> "Дебаты"; case VOTING, SECOND_ROUND -> "Голосование"; case COUNTING -> "Подсчёт";
            case PRESIDENT -> termActive() ? "Президент • " + presidentName : "Срок полномочий завершён";
        };
        var playerId = p.getUUID();
        String status = votes.containsKey(playerId) ? "Ваш голос принят" : applications.containsKey(playerId)
            ? "Ваша заявка на рассмотрении" : rejected.contains(playerId) ? "Ваша заявка отклонена" : "";
        int maxDrafts = civic().cfgInt("max_drafts_per_term", 5);
        String mode = phase == Phase.APPLICATIONS && !applications.containsKey(playerId) ? "apply" :
            (phase == Phase.CAMPAIGN && candidates.containsKey(playerId) || activePresident(playerId) && ledger.canDraft(cycle, maxDrafts)) ? "edit" : "browse";
        if (activePresident(playerId) && mode.equals("edit") && feedback.isEmpty())
            feedback = "Инициатива: заголовок | текст. Появится на доске после проверки.";
        var fields = new String[]{stage + "  /  тур " + round + "  /  голосов " + votes.size(),
            "" + i, "" + list.size(), id == null ? "Нет кандидатов" : name(id), id == null ? "" : candidates.get(id),
            canVote ? ballotKey(id) : "", status, phase.name(), mode,
            mode.equals("edit") && !activePresident(playerId) ? candidates.get(playerId) : "", feedback,
            withdrawable(playerId) ? "1" : "0", id == null || !termActive() ? "" : publicTally(phase, name(id), id, votes.values())};
        if (!me.copimine.fabric.Panel.menu(p, "vote", fields) && legacy)
            me.copimine.fabric.Panel.show(p, "vote", Arrays.copyOf(fields, 8));
    }
    private int electionFeedback(CommandSourceStack src, String message, boolean success) {
        if (src.getEntity() instanceof ServerPlayer p) showMenu(p, 0, message, false);
        if (success) src.sendSuccess(() -> Component.literal(message), false);
        else src.sendFailure(Component.literal(message));
        return success ? 1 : 0;
    }
    boolean termActive() { return phase == Phase.PRESIDENT && president != null && System.currentTimeMillis() < termEnd; }
    boolean activePresident(UUID id) { return termActive() && id.equals(president); }
    private void publish() {
        var results = new HashMap<UUID, Integer>();
        if (termActive()) votes.values().forEach(id -> results.merge(id, 1, Integer::sum));
        var view = new LinkedHashMap<String, Object>();
        view.put("phase", phase.name()); view.put("cycle", cycle); view.put("round", round);
        view.put("revision", ledger.revision()); view.put("turnout", votes.size());
        view.put("president", termActive() ? presidentName : ""); view.put("termEnd", termActive() ? termEnd : 0);
        view.put("candidates", eligible().stream().map(id -> Map.of("uuid", id.toString(), "name", name(id), "program", candidates.get(id),
                "votes", results.getOrDefault(id, termActive() ? 0 : -1))).toList());
        view.put("mandates", termActive() ? ledger.view(cycle, "PUBLISHED") : List.of());
        view.put("history", ledger.recentRounds());
        view.put("notice", switch (phase) {
            case IDLE -> "Новый цикл ещё не открыт.";
            case APPLICATIONS -> "Заявки и программы принимаются у трибуны.";
            case REVIEW -> "Избирательная комиссия рассматривает заявки.";
            case CAMPAIGN, DEBATES -> "Откройте программы кандидатов у трибуны.";
            case VOTING, SECOND_ROUND -> "Один тайный бюллетень за тур. Голосуйте у трибуны или на сайте.";
            case COUNTING -> "Голосование закрыто. Ждём официального подтверждения подсчёта.";
            case PRESIDENT -> termActive() ? "Инициативы президента публикуются после проверки комиссией." : "Срок полномочий завершён.";
        });
        publicElection = Map.copyOf(view);
        PublicFeed.publish("election", publicElection);
        PublicFeed.publish("elections/history", history);
    }

    public static BridgeReply publicBridge() { return INSTANCE == null ? error(503, "election_storage_unavailable") : ok(INSTANCE.publicElection); }

    public static BridgeReply civicStateBridge() {
        if (INSTANCE == null) return error(503, "election_storage_unavailable");
        var out = new LinkedHashMap<>(INSTANCE.publicElection);
        var store = civic();
        out.put("impeachment", store.impeachmentView());
        out.put("funds", store.fundsView());
        out.put("orders", store.ordersView());
        out.put("events", store.eventsView());
        out.put("admin", INSTANCE.adminState(0));
        return ok(out);
    }

    public static BridgeReply civicSignImpeach(UUID actorUuid, String actorName, String reason, String opId, int activePlayers, long nowMs) {
        if (INSTANCE == null) return error(503, "election_storage_unavailable");
        return civic().signImpeach(
                actorUuid.toString(),
                actorName,
                reason,
                opId,
                INSTANCE.termActive(),
                INSTANCE.presidentName,
                INSTANCE.president == null ? null : INSTANCE.president.toString(),
                activePlayers,
                nowMs);
    }

    public static BridgeReply adminBridge(ServerPlayer actor, long before) {
        if (!ElectionMenus.operator(actor)) return error(403, "election_actor_forbidden");
        if (INSTANCE == null) return error(503, "election_storage_unavailable");
        return ok(INSTANCE.adminState(before));
    }

    public static BridgeReply siteAdminBridge(long before) {
        if (INSTANCE == null) return error(503, "election_storage_unavailable");
        return ok(INSTANCE.adminState(before));
    }

    public static BridgeReply actionBridge(ServerPlayer actor, UUID op, long rev, String action, UUID subject, String reason) {
        if (!ElectionMenus.operator(actor)) return error(403, "election_actor_forbidden");
        if (INSTANCE == null) return error(503, "election_storage_unavailable");
        return INSTANCE.adminApply(new ElectionLedger.Request(op, actor.getUUID().toString(), "website", rev, action, subject, reason));
    }

    public static BridgeReply siteActionBridge(String actorLabel, UUID op, long rev, String action, UUID subject, String reason) {
        if (INSTANCE == null) return error(503, "election_storage_unavailable");
        return INSTANCE.adminApply(new ElectionLedger.Request(op, actorLabel, "site", rev, action, subject, reason));
    }

    public static BridgeReply siteVoteBridge(UUID voterUuid, String voterName, UUID candidateUuid, UUID opId) {
        if (INSTANCE == null) return error(503, "election_storage_unavailable");
        return INSTANCE.applySiteVote(voterUuid, voterName, candidateUuid, opId);
    }

    private BridgeReply applySiteVote(UUID voterUuid, String voterName, UUID candidateUuid, UUID opId) {
        if (opId != null) {
            var prior = siteVoteReceipts.get(opId);
            if (prior != null) {
                if (prior.voter().equals(voterUuid) && prior.candidate().equals(candidateUuid)) return prior.reply();
                return error(409, "idempotency_conflict");
            }
        }
        if (phase != Phase.VOTING && phase != Phase.SECOND_ROUND) return error(409, "voting_closed");
        if (!secondRound.isEmpty() && !secondRound.contains(candidateUuid)) return error(400, "election_invalid_action");
        if (!candidates.containsKey(candidateUuid)) return error(404, "election_invalid_action");
        if (candidateUuid.equals(voterUuid)) return error(409, "self_vote_forbidden");
        if (votes.containsKey(voterUuid)) {
            duplicateAttempts.add(voterUuid);
            return error(409, "already_voted");
        }
        votes.put(voterUuid, candidateUuid);
        if (voterName != null && !voterName.isBlank()) names.putIfAbsent(voterUuid, voterName);
        ledger.step();
        if (!commit(null)) return error(503, "election_storage_unavailable");
        var reply = ok(Map.of("accepted", true, "cycle", cycle, "round", round, "turnout", votes.size()));
        if (opId != null) {
            siteVoteReceipts.put(opId, new VoteReceipt(voterUuid, candidateUuid, reply));
            while (siteVoteReceipts.size() > 512) {
                var it = siteVoteReceipts.keySet().iterator();
                if (it.hasNext()) { it.next(); it.remove(); } else break;
            }
        }
        return reply;
    }

    Map<String, Object> adminState(long before) {
        var view = new LinkedHashMap<>(publicElection);
        view.put("applications", applications.keySet().stream().sorted()
                .limit(100).map(id -> Map.of("uuid", id.toString(), "name", name(id), "program", applications.get(id))).toList());
        view.put("controls", OPERATIONS.stream().filter(this::actionPossible).toList());
        view.put("audit", ledger.auditBefore(before));
        var alerts = new ArrayList<Map<String, Object>>();
        if (!duplicateAttempts.isEmpty()) alerts.add(Map.of("kind", "DUPLICATE_BALLOT_ATTEMPTS",
                "detail", "Повторные бюллетени отклонены для " + duplicateAttempts.size() + " уникальных участников в этом туре. Это сигнал к проверке, не доказательство накрутки."));
        if (ledger.pending() != null) alerts.add(Map.of("kind", ledger.pending().outcome(),
                "detail", "Подсчёт зафиксирован. Перед подтверждением сверьте журнал и число участников: " + ledger.pending().turnout()));
        view.put("alerts", alerts);
        view.put("drafts", termActive() ? ledger.view(cycle, "DRAFT") : List.of());
        return view;
    }

    static String label(String action) {
        return switch (action) {
            case "open" -> "Открыть заявки"; case "review" -> "Начать рассмотрение";
            case "campaign" -> "Открыть кампанию"; case "debates" -> "Начать дебаты"; case "voting" -> "Открыть голосование";
            case "count" -> "Закрыть голосование и подсчитать"; case "confirm" -> "Подтвердить подсчёт";
            case "annul" -> "Аннулировать с объяснением"; case "approve" -> "Допустить кандидата";
            case "reject" -> "Отклонить заявку"; case "publish_mandate" -> "Опубликовать инициативу";
            case "dismiss_mandate" -> "Отклонить инициативу"; case "repeal_mandate" -> "Отменить закон";
            default -> action;
        };
    }
    String suggestMutation(String action, UUID id) {
        return "/cmelection admin op " + ledger.revision() + " " + action + (id == null ? "" : " " + id) + " ";
    }
    boolean actionPossible(String a) {
        return switch (a) {
            case "open" -> phase == Phase.IDLE;
            case "review" -> phase == Phase.APPLICATIONS;
            case "approve", "reject" -> phase == Phase.REVIEW && !applications.isEmpty();
            case "campaign" -> phase == Phase.REVIEW && applications.isEmpty();
            case "debates" -> phase == Phase.CAMPAIGN;
            case "voting" -> phase == Phase.DEBATES && !candidates.isEmpty();
            case "count" -> phase == Phase.VOTING || phase == Phase.SECOND_ROUND;
            case "confirm" -> phase == Phase.COUNTING && ledger.pending() != null && !ledger.pending().outcome().equals("NO_VOTES");
            case "annul" -> phase != Phase.IDLE;
            case "publish_mandate", "dismiss_mandate" -> termActive() && !ledger.view(cycle, "DRAFT").isEmpty();
            case "repeal_mandate" -> termActive() && !ledger.view(cycle, "PUBLISHED").isEmpty();
            default -> false;
        };
    }
    private int localAdmin(CommandSourceStack src, long revision, String action, UUID subject, String reason) {
        String actor = src.getEntity() instanceof ServerPlayer p ? p.getUUID().toString() : "console";
        var response = adminApply(new ElectionLedger.Request(UUID.randomUUID(), actor, "game", revision, action, subject, reason));
        if (response.status() != 200) {
            src.sendFailure(Component.literal(switch (response.code()) {
                case "election_stale" -> "Меню устарело. Откройте его заново.";
                case "election_bad_phase" -> "Действие недоступно на этом этапе или объект уже обработан.";
                case "election_storage_unavailable" -> "Хранилище не подтвердило изменение.";
                default -> "Проверьте действие и укажите причину от 5 до 200 символов.";
            })); return 0;
        }
        src.sendSuccess(() -> Component.literal("Готово: " + label(action) + " • запись №" + ledger.revision()), false); return 1;
    }
    private BridgeReply adminApply(ElectionLedger.Request input) {
        if (input.operationId() == null || input.expectedRevision() < 0 || !OPERATIONS.contains(input.action())
                || !ElectionLedger.reason(input.reason()) || SUBJECTS.contains(input.action()) != (input.subject() != null))
            return error(400, "election_invalid_action");
        var req = new ElectionLedger.Request(input.operationId(), input.actor(), input.source(), input.expectedRevision(),
                input.action(), input.subject(), input.reason().strip());
        var previous = ledger.prior(req.operationId());
        if (previous != null) {
            var original = previous.request();
            boolean same = original.actor().equals(req.actor()) && original.source().equals(req.source())
                    && original.expectedRevision() == req.expectedRevision() && original.action().equals(req.action())
                    && Objects.equals(original.subject(), req.subject()) && original.reason().equals(req.reason());
            return same ? ok(previous.reply()) : error(409, "idempotency_conflict");
        }
        if (req.expectedRevision() != ledger.revision()) return error(409, "election_stale");
        if (!actionPossible(req.action())) return error(409, "election_bad_phase");
        var formerPhase = phase;
        long now = System.currentTimeMillis();
        long termMs = civic().cfgInt("term_days", 14) * 86_400_000L;
        switch (req.action()) {
            case "open" -> phase = Phase.APPLICATIONS;
            case "review" -> phase = Phase.REVIEW;
            case "campaign" -> phase = Phase.CAMPAIGN;
            case "debates" -> phase = Phase.DEBATES;
            case "voting" -> phase = Phase.VOTING;
            case "count" -> {
                var ids = new LinkedHashMap<UUID, String>();
                eligible().forEach(id -> ids.put(id, name(id)));
                if (!ids.keySet().containsAll(votes.values()) || votes.entrySet().stream().anyMatch(e -> e.getKey().equals(e.getValue())))
                    return error(409, "election_invalid_ballot_state");
                ledger.count(cycle, round, ids, votes.values(), now);
                phase = Phase.COUNTING;
            }
            case "confirm" -> {
                var pending = ledger.pending();
                if (pending.winner() == null) {
                    ledger.seal(cycle, round, "RUNOFF", now);
                    secondRound.clear(); secondRound.addAll(pending.finalists()); round++;
                    phase = Phase.SECOND_ROUND; votes.clear();
                } else {
                    ledger.seal(cycle, round, "CONFIRMED", now);
                    president = pending.winner(); presidentName = name(president); termEnd = now + termMs;
                    phase = Phase.PRESIDENT;
                }
                ledger.clearDecision();
            }
            case "annul" -> {
                ledger.seal(cycle, round, "ANNULLED", now, votes.size());
                clearCycle();
                civic().clearImpeachOnTermEnd();
            }
            case "approve", "reject" -> {
                var program = applications.remove(req.subject());
                if (program == null) return error(409, "election_bad_phase");
                if (req.action().equals("approve")) { candidates.put(req.subject(), program); rejected.remove(req.subject()); }
                else rejected.add(req.subject());
            }
            case "publish_mandate", "dismiss_mandate" -> {
                if (!ledger.moderate(cycle, req.subject(), req.action().equals("publish_mandate")))
                    return error(409, "election_bad_phase");
            }
            case "repeal_mandate" -> {
                if (!ledger.repeal(cycle, req.subject()))
                    return error(409, "election_bad_phase");
            }
            default -> { return error(400, "election_invalid_action"); }
        }
        var result = ledger.commitAdmin(req, cycle, phase.name(), now);
        if (!commit(null)) return error(503, "election_storage_unavailable");
        if (phase == Phase.IDLE || phase == Phase.SECOND_ROUND) { duplicateAttempts.clear(); siteVoteReceipts.clear(); }
        if (formerPhase != phase) PublicFeed.publishEvent("election." + switch (phase) {
            case APPLICATIONS -> "opened"; case VOTING, SECOND_ROUND -> "voting.started";
            case PRESIDENT -> "finished"; default -> "stage.changed"; }, Map.of("cycle", cycle, "round", round, "phase", phase.name(),
                "president", termActive() ? presidentName : "", "termEnd", termActive() ? termEnd : 0));
        if (phase == Phase.PRESIDENT && formerPhase != Phase.PRESIDENT)
            PublicFeed.publishEvent("president.changed", Map.of("president", presidentName, "uuid", president.toString(), "termEnd", termEnd));
        if (req.action().equals("publish_mandate"))
            ledger.view(cycle, "PUBLISHED").stream().filter(row -> row.id().equals(req.subject().toString())).findFirst()
                .ifPresent(row -> PublicFeed.publishEvent("president.law.published", Map.of(
                    "id", row.id(), "president", presidentName, "cycle", cycle, "title", row.title(), "body", row.body())));
        return ok(result);
    }
    private boolean commitCitizen(String actor, String action) {
        ledger.commitGame(actor, action, "", "", System.currentTimeMillis());
        return commit(null);
    }
    private int draft(CommandSourceStack src, String raw) {
        var p = player(src); if (p == null || !activePresident(p.getUUID()) || PlayerMenu.anchor(p, PlayerMenu.Service.ELECTION) == null) return 0;
        int div = raw.indexOf('|');
        int maxDrafts = civic().cfgInt("max_drafts_per_term", 5);
        var id = div <= 0 ? null : ledger.draft(cycle, raw.substring(0, div), raw.substring(div + 1), System.currentTimeMillis(), maxDrafts);
        if (id == null) return electionFeedback(src, "Одна заявка за раз, до " + maxDrafts + " за срок. Формат: заголовок (4–50) | текст (10–360).", false);
        ledger.commitGame(p.getUUID().toString(), "mandate_drafted", id.toString(), "", System.currentTimeMillis());
        if (!commit(src)) return 0;
        return electionFeedback(src, "Инициатива передана комиссии.", true);
    }
    private void civicMenu(ServerPlayer p) { ElectionMenus.publicMenu(this, p); }
    private int adminMenu(CommandSourceStack src) { return ElectionMenus.adminMenu(this, src); }
    int auditMenu(CommandSourceStack src, long before) { return ElectionMenus.auditMenu(this, src, before); }
    private int status(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("Выборы #" + cycle + " • " + phase
                + " • кандидатов " + candidates.size() + " • голосов " + votes.size()
                + (president == null ? "" : " • президент " + presidentName)), false);
        return 1;
    }
    private int apply(CommandSourceStack src, String program) {
        if (phase != Phase.APPLICATIONS) { return electionFeedback(src, "Приём заявок закрыт", false); }
        var p = player(src); if (p == null) return 0;
        if (applications.containsKey(p.getUUID())) { return electionFeedback(src, "Заявка уже подана", false); }
        if (!validProgram(program)) { return electionFeedback(src, "Программа 1..800 символов", false); }
        applications.put(p.getUUID(), program); names.put(p.getUUID(), p.getName().getString()); if (!commitCitizen(p.getUUID().toString(), "candidate_applied")) return electionFeedback(src, "Не удалось сохранить. Состояние не изменилось.", false);
        return electionFeedback(src, "Заявка принята. Ожидайте рассмотрения.", true);
    }
    private int editProgram(CommandSourceStack src, String program) {
        if (phase != Phase.CAMPAIGN) { return electionFeedback(src, "Программу можно менять только в кампании", false); }
        var p = player(src); if (p == null || !candidates.containsKey(p.getUUID())) {
            return electionFeedback(src, "Вы не зарегистрированный кандидат", false);
        }
        if (!validProgram(program)) {
            return electionFeedback(src, "Программа 1..800 символов", false);
        }
        candidates.put(p.getUUID(), program); if (!commitCitizen(p.getUUID().toString(), "program_edited")) return electionFeedback(src, "Не удалось сохранить. Состояние не изменилось.", false);
        src.sendSuccess(() -> Component.literal("Программа обновлена."), false); return 1;
    }
    private int withdraw(CommandSourceStack src) {
        if (phase != Phase.APPLICATIONS && phase != Phase.REVIEW && phase != Phase.CAMPAIGN && phase != Phase.DEBATES) {
            src.sendFailure(Component.literal("Список кандидатов уже зафиксирован")); return 0;
        }
        var p = player(src); if (p == null) return 0;
        if (applications.remove(p.getUUID()) == null && candidates.remove(p.getUUID()) == null) {
            src.sendFailure(Component.literal("Вы не участвуете")); return 0;
        }
        if (!commitCitizen(p.getUUID().toString(), "candidate_withdrew")) return 0;
        src.sendSuccess(() -> Component.literal("Участие отменено."), false); return 1;
    }
    int applications(CommandSourceStack src, int page) {
        var queue = applications.keySet().stream()
            .sorted(Comparator.comparing(this::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Comparator.naturalOrder()))
            .toList();
        int pages = Math.max(1, (queue.size() + REVIEW_PAGE_SIZE - 1) / REVIEW_PAGE_SIZE);
        if (page > pages) {
            src.sendFailure(Component.literal("Страницы " + page + " нет. Всего страниц: " + pages + "."));
            return 0;
        }
        src.sendSuccess(() -> Component.literal("Заявки на выборы #" + cycle + " • " + phase + " • " + queue.size()
            + " • страница " + page + "/" + pages), false);
        if (queue.isEmpty()) {
            src.sendSuccess(() -> Component.literal("Заявок на рассмотрении нет."), false);
            return 1;
        }
        int start = (page - 1) * REVIEW_PAGE_SIZE, end = Math.min(start + REVIEW_PAGE_SIZE, queue.size());
        for (var id : queue.subList(start, end)) {
            src.sendSuccess(() -> Component.literal(name(id) + " • " + id + "  ")
                .append(suggest("Открыть заявку", "/cmelection admin application " + id, ChatFormatting.AQUA)), false);
        }
        if (pages > 1) src.sendSuccess(() -> Component.empty()
            .append(page > 1 ? suggest("← Назад  ", REVIEW_COMMAND + " " + (page - 1), ChatFormatting.GRAY) : Component.empty())
            .append(page < pages ? suggest("Вперёд →", REVIEW_COMMAND + " " + (page + 1), ChatFormatting.GRAY) : Component.empty()), false);
        return 1;
    }
    int application(CommandSourceStack src, UUID id) {
        String program = applications.get(id);
        if (program == null) {
            src.sendFailure(Component.literal("Этой заявки больше нет. Откройте очередь заново."));
            return 0;
        }
        src.sendSuccess(() -> Component.literal("Заявка на выборы #" + cycle + " • " + name(id) + " • " + id), false);
        src.sendSuccess(() -> Component.literal(program), false);
        if (phase == Phase.REVIEW) {
            src.sendSuccess(() -> Component.empty().append(suggest("Допустить", suggestMutation("approve", id), ChatFormatting.GREEN))
                .append(Component.literal("  ·  ")).append(suggest("Отклонить", suggestMutation("reject", id), ChatFormatting.RED)), false);
        }
        return 1;
    }
    static Component suggest(String text, String command, ChatFormatting color) {
        return Component.literal(text).withStyle(style -> style.withColor(color)
            .withClickEvent(new ClickEvent.SuggestCommand(command)));
    }
    private int vote(CommandSourceStack src, UUID candidate) {
        if (phase != Phase.VOTING && phase != Phase.SECOND_ROUND) {
            return electionFeedback(src, "Голосование не открыто", false);
        }
        var p = player(src); if (p == null) return 0;
        if (!secondRound.isEmpty() && !secondRound.contains(candidate)) {
            return electionFeedback(src, "Кандидат не прошёл в текущий тур", false);
        }
        if (!candidates.containsKey(candidate)) { return electionFeedback(src, "Этот игрок не кандидат", false); }
        if (candidate.equals(p.getUUID())) { return electionFeedback(src, "Нельзя голосовать за себя", false); }
        if (votes.containsKey(p.getUUID())) {
            duplicateAttempts.add(p.getUUID());
            return electionFeedback(src, "Голос уже учтён", false);
        }
        votes.put(p.getUUID(), candidate); ledger.step(); if (!commit(src)) return electionFeedback(src, "Не удалось сохранить. Голос не учтён.", false);
        return electionFeedback(src, "Голос учтён.", true);
    }
    private int results(CommandSourceStack src) {
        var counts = new LinkedHashMap<UUID, Integer>();
        for (var v : votes.values()) counts.merge(v, 1, Integer::sum);
        src.sendSuccess(() -> Component.literal("Фаза " + phase + " • голосов " + votes.size()
                + (president == null ? "" : " • президент " + presidentName)), false);
        if (phase == Phase.PRESIDENT) counts.forEach((id, n) -> src.sendSuccess(() -> Component.literal(name(id) + ": " + n), false));
        return 1;
    }
    private void clearCycle() {
        if (president != null) history.add(new History(cycle, presidentName, System.currentTimeMillis()));
        if (history.size() > 50) history.subList(0, history.size() - 50).clear();
        president = null; presidentName = ""; termEnd = 0; names.clear(); round = 1;
        phase = Phase.IDLE; cycle++; applications.clear(); candidates.clear(); rejected.clear();
        votes.clear(); secondRound.clear(); siteVoteReceipts.clear();
    }
    private ServerPlayer player(CommandSourceStack src) {
        try { return src.getPlayerOrException(); }
        catch (Exception e) { src.sendFailure(Component.literal("Нужен игрок")); return null; }
    }
    String name(UUID id) {
        return names.getOrDefault(id, id.toString());
    }
    private boolean commit(CommandSourceStack src) {
        var next = snapshot();
        try {
            ElectionStore.write(FILE, next);
        } catch (IOException e) {
            restore(committed);
            if (src != null) src.sendFailure(Component.literal("Изменения не сохранены. Состояние выборов не изменилось."));
            System.err.println("Election state not committed: " + e.getClass().getSimpleName());
            return false;
        }
        committed = next;
        publish();
        return true;
    }
    private Properties snapshot() {
        var p = new Properties();
        p.setProperty("civic.v2", ledger.snapshot());
        p.setProperty("round", "" + round);
        rejected.forEach(id -> p.setProperty("reject." + id, "true"));
        p.setProperty("phase", phase.name()); p.setProperty("cycle", Integer.toString(cycle));
        p.setProperty("termEnd", Long.toString(termEnd));
        p.setProperty("president", president == null ? "" : president.toString());
        p.setProperty("presidentName", presidentName);
        for (var e : applications.entrySet()) p.setProperty("app." + e.getKey(), e.getValue());
        for (var e : candidates.entrySet()) p.setProperty("cand." + e.getKey(), e.getValue());
        for (var e : votes.entrySet()) p.setProperty("vote." + e.getKey(), e.getValue().toString());
        for (var e : names.entrySet()) p.setProperty("name." + e.getKey(), e.getValue());
        p.setProperty("second", String.join(",", secondRound.stream().map(UUID::toString).toList()));
        var h = history.stream().map(x -> x.cycle() + "|" + x.president() + "|" + x.endedAt())
                .reduce("", (a, b) -> a.isEmpty() ? b : a + ";" + b);
        p.setProperty("history", h);
        return p;
    }
    private void restore(Properties p) {
        applications.clear(); candidates.clear(); votes.clear(); names.clear();
        rejected.clear(); secondRound.clear(); history.clear(); president = null;
        try {
            ledger.read(p.getProperty("civic.v2"));
            phase = Phase.valueOf(p.getProperty("phase", "IDLE"));
            round = Integer.parseInt(p.getProperty("round", phase == Phase.SECOND_ROUND ? "2" : "1"));
            cycle = Integer.parseInt(p.getProperty("cycle", "1"));
            termEnd = Long.parseLong(p.getProperty("termEnd", "0"));
            var pres = p.getProperty("president", ""); if (!pres.isBlank()) president = UUID.fromString(pres);
            presidentName = p.getProperty("presidentName", "");
            for (var k : p.stringPropertyNames()) {
                if (k.startsWith("reject.")) rejected.add(UUID.fromString(k.substring(7)));
                if (k.startsWith("app.")) applications.put(UUID.fromString(k.substring(4)), p.getProperty(k));
                else if (k.startsWith("cand.")) candidates.put(UUID.fromString(k.substring(5)), p.getProperty(k));
                else if (k.startsWith("vote.")) votes.put(UUID.fromString(k.substring(5)),
                        UUID.fromString(p.getProperty(k)));
                else if (k.startsWith("name.")) names.put(UUID.fromString(k.substring(5)), p.getProperty(k));
            }
            var second = p.getProperty("second", "");
            if (!second.isBlank()) for (var id : second.split(",")) if (!id.isBlank()) secondRound.add(UUID.fromString(id));
            var h = p.getProperty("history", "");
            if (!h.isBlank()) for (var row : h.split(";")) {
                var parts = row.split("\\|", 3);
                if (parts.length == 3) history.add(new History(Integer.parseInt(parts[0]), parts[1], Long.parseLong(parts[2])));
            }
        } catch (Exception e) { throw new IllegalStateException("Invalid election state", e); }
    }
}
