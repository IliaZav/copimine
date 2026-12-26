package me.copimine.fabric.election;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Persistent single-treasury economy, impeachment, config, billboard, order,
 * event, and voice-clip metadata store for the CopiMine civic system.
 *
 * Strictly integer-only AR math with zero burned AR, zero multi-pocket funds,
 * zero 2-signature bureaucracy, and zero 48-hour spending freezes.
 */
final class CivicStateStore {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_RECENT_OPS = 200;
    private static final int MAX_RECEIPTS = 512;
    private static final int MAX_BILLBOARDS = 64;
    private static final int MAX_VOICE_CLIPS = 100;

    static final Set<String> VALID_WORLDS = Set.of("overworld", "the_nether", "the_end");
    static final Set<String> VALID_FACINGS = Set.of("north", "south", "east", "west");

    record OpRecord(String id, String from, String to, long amount, String kind, String note, long at, boolean logged) {}
    record Receipt(String opId, String payloadHash, int status, String code, String jsonData, long at) {}

    private static final class Persisted {
        // Single shared treasury (integer AR)
        long treasury = 0;
        long presidentTreasury = 0;
        long orderEscrow = 0;
        long eventEscrow = 0;
        long dailyUsed = 0;
        String dailyDayUtc = "";
        List<OpRecord> recentOps = new ArrayList<>();
        LinkedHashMap<String, Receipt> receipts = new LinkedHashMap<>();

        // Impeachment state machine
        String impeachState = "NONE"; // NONE | PETITION | VOTING
        String impeachTarget = "";
        String impeachReason = "";
        int impeachActivePlayers = 0;
        long impeachEndsAt = 0;
        long impeachCooldownUntil = 0;
        int impeachYes = 0;
        int impeachNo = 0;
        LinkedHashSet<String> impeachSigners = new LinkedHashSet<>();
        LinkedHashMap<String, String> impeachVotes = new LinkedHashMap<>();

        // Synced civic config (mirrors site civic_store.DEFAULT_CONFIG)
        LinkedHashMap<String, Object> config = defaultConfigMap();

        // Synced registries
        List<Map<String, Object>> billboards = new ArrayList<>();
        List<Map<String, Object>> orders = new ArrayList<>();
        List<Map<String, Object>> events = new ArrayList<>();
        List<Map<String, Object>> voiceClips = new ArrayList<>();
    }

    private final Path file;
    private Persisted state;

    CivicStateStore(Path file) {
        this.file = file;
        this.state = loadOrEmpty(file);
        normalizeConfigDefaults();
        rolloverDayUtcLocked(utcToday());
    }

    static LinkedHashMap<String, Object> defaultConfigMap() {
        var m = new LinkedHashMap<String, Object>();
        m.put("prize_cap", 300);
        m.put("shop_tax_pct", 5);
        m.put("daily_limit_pct", 15);
        m.put("daily_limit_min", 50);
        m.put("daily_limit_max", 200);
        m.put("withdraw_log_threshold", 20);
        m.put("voice_max_sec", 10);
        m.put("voice_cd_min", 60);
        m.put("impeach_threshold_pct", 40);
        m.put("impeach_active_days", 7);
        m.put("impeach_min_hours", 2);
        m.put("impeach_vote_hours", 24);
        m.put("impeach_quorum_pct", 50);
        m.put("impeach_cooldown_hours", 48);
        m.put("pres_cut_after_prize_cap", false);
        m.put("order_afk_close_hours", 48);
        m.put("max_drafts_per_term", 5);
        m.put("billboard_refresh_sec", 4);
        m.put("term_days", 14);
        m.put("video_default_source", "server");
        return m;
    }

    private static String utcToday() {
        return LocalDate.now(ZoneOffset.UTC).toString();
    }

    private static Persisted loadOrEmpty(Path path) {
        if (path == null || !Files.exists(path)) return new Persisted();
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            Persisted loaded = JSON.fromJson(raw, Persisted.class);
            if (loaded == null) return new Persisted();
            if (loaded.recentOps == null) loaded.recentOps = new ArrayList<>();
            if (loaded.receipts == null) loaded.receipts = new LinkedHashMap<>();
            if (loaded.impeachSigners == null) loaded.impeachSigners = new LinkedHashSet<>();
            if (loaded.impeachVotes == null) loaded.impeachVotes = new LinkedHashMap<>();
            if (loaded.config == null) loaded.config = defaultConfigMap();
            if (loaded.billboards == null) loaded.billboards = new ArrayList<>();
            if (loaded.orders == null) loaded.orders = new ArrayList<>();
            if (loaded.events == null) loaded.events = new ArrayList<>();
            if (loaded.voiceClips == null) loaded.voiceClips = new ArrayList<>();
            if (loaded.impeachState == null) loaded.impeachState = "NONE";
            if (loaded.impeachTarget == null) loaded.impeachTarget = "";
            if (loaded.impeachReason == null) loaded.impeachReason = "";
            if (loaded.dailyDayUtc == null) loaded.dailyDayUtc = "";
            return loaded;
        } catch (IOException | JsonParseException e) {
            System.err.println("CivicStateStore load warning: " + e.getClass().getSimpleName());
            return new Persisted();
        }
    }

    private void normalizeConfigDefaults() {
        var defaults = defaultConfigMap();
        for (var e : defaults.entrySet()) {
            state.config.putIfAbsent(e.getKey(), e.getValue());
        }
        // Coerce Gson Double numbers back into Integer for clean JSON output.
        for (var key : new ArrayList<>(state.config.keySet())) {
            Object v = state.config.get(key);
            if (v instanceof Number n && !(v instanceof Integer) && !(v instanceof Long)) {
                state.config.put(key, n.intValue());
            }
        }
    }

    private void persist() throws IOException {
        if (file == null) return;
        Path parent = file.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
        Files.writeString(tmp, JSON.toJson(state), StandardCharsets.UTF_8);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private boolean rolloverDayUtcLocked(String today) {
        if (!today.equals(state.dailyDayUtc)) {
            state.dailyDayUtc = today;
            state.dailyUsed = 0;
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Pure integer-only AR math (exact parity with site civic_store.py)
    // ------------------------------------------------------------------

    static Map<String, Long> shopSplit(long price, int taxPct) {
        if (price < 0 || taxPct < 0 || taxPct > 25) throw new IllegalArgumentException("invalid_shop_split");
        long toTreasury = (price * taxPct) / 100L;
        long shopKeep = price - toTreasury;
        return Map.of("price", price, "taxPct", (long) taxPct, "toTreasury", toTreasury, "shopKeep", shopKeep);
    }

    static long dailyWithdrawalLimit(long treasury, int pct, int minAr, int maxAr) {
        if (treasury < 0 || pct < 0 || minAr < 0 || maxAr < minAr) throw new IllegalArgumentException("invalid_daily_limit");
        long raw = (treasury * pct) / 100L;
        long clamped = Math.max(minAr, Math.min(maxAr, raw));
        return Math.min(treasury, clamped);
    }

    static Map<String, Object> eventTicketSplit(long totalEscrow, int prizeCap, boolean presCutAfterCap, int participants) {
        if (totalEscrow < 0 || prizeCap < 0 || participants < 0) throw new IllegalArgumentException("invalid_event_split");
        long sCap = prizeCap == 0 ? 0L : (prizeCap * 100L + 29L) / 30L;
        if (participants < 3) {
            var out = new LinkedHashMap<String, Object>();
            out.put("total", totalEscrow);
            out.put("held", false);
            out.put("refunded", totalEscrow);
            out.put("sCap", sCap);
            out.put("toPrize", 0L);
            out.put("toPresident", 0L);
            out.put("toTreasury", 0L);
            return out;
        }
        long toPrize = Math.min(prizeCap, (totalEscrow * 30L) / 100L);
        long presBase = presCutAfterCap ? totalEscrow : Math.min(totalEscrow, sCap);
        long toPres = (presBase * 5L) / 100L;
        long toTreasury = totalEscrow - toPrize - toPres;
        var out = new LinkedHashMap<String, Object>();
        out.put("total", totalEscrow);
        out.put("held", true);
        out.put("refunded", 0L);
        out.put("sCap", sCap);
        out.put("presBase", presBase);
        out.put("toPrize", toPrize);
        out.put("toPresident", toPres);
        out.put("toTreasury", toTreasury);
        return out;
    }

    int cfgInt(String key, int fallback) {
        Object v = state.config.get(key);
        if (v instanceof Number n) return n.intValue();
        return fallback;
    }

    boolean cfgBool(String key, boolean fallback) {
        Object v = state.config.get(key);
        if (v instanceof Boolean b) return b;
        return fallback;
    }

    private void appendOp(String id, String from, String to, long amount, String kind, String note, long nowMs, boolean logged) {
        state.recentOps.add(0, new OpRecord(id, from, to, amount, kind, note, nowMs, logged));
        if (state.recentOps.size() > MAX_RECENT_OPS) {
            state.recentOps.subList(MAX_RECENT_OPS, state.recentOps.size()).clear();
        }
    }

    private void recordReceipt(String opId, String payloadHash, int status, String code, Object data, long nowMs) {
        if (opId == null || opId.isBlank()) return;
        state.receipts.put(opId, new Receipt(opId, payloadHash, status, code, JSON.toJson(data), nowMs));
        while (state.receipts.size() > MAX_RECEIPTS) {
            var it = state.receipts.keySet().iterator();
            if (it.hasNext()) { it.next(); it.remove(); } else break;
        }
    }

    private ElectionModule.BridgeReply checkReceipt(String opId, String payloadHash) {
        if (opId == null || opId.isBlank()) return null;
        Receipt prev = state.receipts.get(opId);
        if (prev == null) return null;
        if (!prev.payloadHash().equals(payloadHash)) {
            return new ElectionModule.BridgeReply(409, Map.of(), "idempotency_conflict");
        }
        Object parsed = JSON.fromJson(prev.jsonData(), Object.class);
        return new ElectionModule.BridgeReply(prev.status(), parsed == null ? Map.of() : parsed, prev.code());
    }

    // ------------------------------------------------------------------
    // Views
    // ------------------------------------------------------------------

    synchronized Map<String, Object> fundsView() {
        rolloverDayUtcLocked(utcToday());
        int pct = cfgInt("daily_limit_pct", 15);
        int lo = cfgInt("daily_limit_min", 50);
        int hi = cfgInt("daily_limit_max", 200);
        int logThr = cfgInt("withdraw_log_threshold", 20);
        long lim = dailyWithdrawalLimit(state.treasury, pct, lo, hi);
        var ops = new ArrayList<Map<String, Object>>();
        int limit = Math.min(40, state.recentOps.size());
        for (int i = 0; i < limit; i++) {
            var o = state.recentOps.get(i);
            var row = new LinkedHashMap<String, Object>();
            row.put("id", o.id());
            row.put("from", o.from());
            row.put("to", o.to());
            row.put("amount", o.amount());
            row.put("kind", o.kind());
            row.put("note", o.note());
            row.put("at", o.at());
            row.put("logged", o.logged());
            ops.add(row);
        }
        var f = new LinkedHashMap<String, Object>();
        f.put("model", "single_treasury");
        f.put("treasury", state.treasury);
        f.put("presidentTreasury", state.presidentTreasury);
        f.put("orderEscrow", state.orderEscrow);
        f.put("eventEscrow", state.eventEscrow);
        f.put("dailyLimit", lim);
        f.put("dailyLimitPct", pct);
        f.put("dailyLimitMin", lo);
        f.put("dailyLimitMax", hi);
        f.put("dailyUsed", state.dailyUsed);
        f.put("dailyRemaining", Math.max(0L, lim - state.dailyUsed));
        f.put("withdrawLogThreshold", logThr);
        f.put("recentOps", ops);
        return f;
    }

    synchronized Map<String, Object> impeachmentView() {
        int pct = cfgInt("impeach_threshold_pct", 40);
        int active = Math.max(0, state.impeachActivePlayers);
        int required = active == 0 ? 0 : Math.max(1, (active * pct + 99) / 100);
        var m = new LinkedHashMap<String, Object>();
        m.put("state", state.impeachState);
        m.put("targetPresident", state.impeachTarget);
        m.put("signed", state.impeachSigners.size());
        m.put("required", required);
        m.put("activePlayers", active);
        m.put("yesCount", state.impeachYes);
        m.put("noCount", state.impeachNo);
        m.put("endsAt", state.impeachEndsAt);
        m.put("freezeUntil", 0L);
        m.put("reason", state.impeachReason);
        m.put("raidAlert", "VOTING".equals(state.impeachState));
        return m;
    }

    synchronized List<Map<String, Object>> ordersView() {
        return List.copyOf(state.orders);
    }

    synchronized List<Map<String, Object>> contractsFor(String uuid) {
        if (uuid == null || uuid.isBlank()) return List.of();
        String needle = uuid.toLowerCase(Locale.ROOT);
        var out = new ArrayList<Map<String, Object>>();
        for (var o : state.orders) {
            Object assignees = o.get("assignees");
            if (assignees instanceof List<?> list) {
                for (Object a : list) {
                    if (a != null && needle.equalsIgnoreCase(String.valueOf(a))) {
                        out.add(o);
                        break;
                    }
                }
            }
        }
        return out;
    }

    synchronized List<Map<String, Object>> eventsView() {
        return List.copyOf(state.events);
    }

    synchronized List<Map<String, Object>> voiceClipsView() {
        return List.copyOf(state.voiceClips);
    }

    synchronized Map<String, Object> configView() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(state.config));
    }

    // ------------------------------------------------------------------
    // Treasury operations (single_treasury, integer-only AR)
    // ------------------------------------------------------------------

    synchronized ElectionModule.BridgeReply deposit(
            String opId, long amount, Long shopPrice, String from, String kind, String note, long nowMs, String utcDay) {
        String cleanKind = clean(kind == null || kind.isBlank() ? "deposit" : kind, 32);
        String cleanFrom = clean(from == null || from.isBlank() ? "server" : from, 32);
        String cleanNote = clean(note == null ? "" : note, 160);
        String hash = cleanKind + "|" + cleanFrom + "|" + amount + "|" + (shopPrice == null ? "" : shopPrice) + "|" + cleanNote;
        var prior = checkReceipt(opId, hash);
        if (prior != null) return prior;

        long delta;
        Map<String, Object> result = new LinkedHashMap<>();
        if ("shop_tax".equalsIgnoreCase(cleanKind) && shopPrice != null) {
            if (shopPrice < 0) return err(400, "invalid_amount");
            var split = shopSplit(shopPrice, cfgInt("shop_tax_pct", 5));
            delta = split.get("toTreasury");
            result.put("shopKeep", split.get("shopKeep"));
            result.put("taxPct", split.get("taxPct"));
        } else {
            if (amount < 0) return err(400, "invalid_amount");
            delta = amount;
        }
        if (delta == 0 && !"shop_tax".equalsIgnoreCase(cleanKind)) {
            return err(400, "invalid_amount");
        }
        rolloverDayUtcLocked(utcDay == null || utcDay.isBlank() ? utcToday() : utcDay);
        state.treasury = Math.addExact(state.treasury, delta);
        String id = (opId == null || opId.isBlank()) ? UUID.randomUUID().toString() : opId;
        if (delta > 0) {
            appendOp(id, cleanFrom, "TREASURY", delta, cleanKind, cleanNote, nowMs, false);
        }
        result.put("deposited", delta);
        result.put("treasury", state.treasury);
        result.put("dailyLimit", dailyWithdrawalLimit(state.treasury, cfgInt("daily_limit_pct", 15), cfgInt("daily_limit_min", 50), cfgInt("daily_limit_max", 200)));
        recordReceipt(opId, hash, 200, "", result, nowMs);
        try {
            persist();
            return new ElectionModule.BridgeReply(200, result, "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    synchronized ElectionModule.BridgeReply withdraw(
            String opId, long amount, String to, String kind, String note, long nowMs, String utcDay) {
        if (amount <= 0) return err(400, "invalid_amount");
        String cleanKind = clean(kind == null || kind.isBlank() ? "withdraw" : kind, 32);
        String cleanTo = clean(to == null || to.isBlank() ? "city" : to, 32);
        String cleanNote = clean(note == null ? "" : note, 160);
        String hash = "W|" + cleanKind + "|" + cleanTo + "|" + amount + "|" + cleanNote;
        var prior = checkReceipt(opId, hash);
        if (prior != null) return prior;

        rolloverDayUtcLocked(utcDay == null || utcDay.isBlank() ? utcToday() : utcDay);
        if (amount > state.treasury) {
            return err(409, "insufficient_treasury");
        }
        int pct = cfgInt("daily_limit_pct", 15);
        int lo = cfgInt("daily_limit_min", 50);
        int hi = cfgInt("daily_limit_max", 200);
        int logThr = cfgInt("withdraw_log_threshold", 20);
        long lim = dailyWithdrawalLimit(state.treasury, pct, lo, hi);
        if (state.dailyUsed + amount > lim) {
            var detail = new LinkedHashMap<String, Object>();
            detail.put("dailyLimit", lim);
            detail.put("dailyUsed", state.dailyUsed);
            detail.put("dailyRemaining", Math.max(0L, lim - state.dailyUsed));
            return new ElectionModule.BridgeReply(409, detail, "daily_limit_exceeded");
        }
        state.treasury -= amount;
        state.dailyUsed += amount;
        boolean logged = amount >= logThr;
        String id = (opId == null || opId.isBlank()) ? UUID.randomUUID().toString() : opId;
        appendOp(id, "TREASURY", cleanTo, amount, cleanKind, cleanNote, nowMs, logged);

        var result = new LinkedHashMap<String, Object>();
        result.put("withdrawn", amount);
        result.put("treasury", state.treasury);
        result.put("dailyLimit", dailyWithdrawalLimit(state.treasury, pct, lo, hi));
        result.put("dailyUsed", state.dailyUsed);
        result.put("logged", logged);
        recordReceipt(opId, hash, 200, "", result, nowMs);
        try {
            persist();
            return new ElectionModule.BridgeReply(200, result, "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    synchronized ElectionModule.BridgeReply settleEvent(
            String opId, String eventId, long totalEscrow, int participants, String note, long nowMs) {
        if (totalEscrow < 0 || participants < 0) return err(400, "invalid_event_split");
        String cleanEvent = clean(eventId == null ? "event" : eventId, 48);
        String cleanNote = clean(note == null ? "" : note, 160);
        String hash = "E|" + cleanEvent + "|" + totalEscrow + "|" + participants + "|" + cleanNote;
        var prior = checkReceipt(opId, hash);
        if (prior != null) return prior;

        var split = eventTicketSplit(totalEscrow, cfgInt("prize_cap", 300), cfgBool("pres_cut_after_prize_cap", false), participants);
        boolean held = Boolean.TRUE.equals(split.get("held"));
        long toPres = ((Number) split.get("toPresident")).longValue();
        long toTreasury = ((Number) split.get("toTreasury")).longValue();
        long toPrize = ((Number) split.get("toPrize")).longValue();

        state.eventEscrow = Math.max(0L, state.eventEscrow - totalEscrow);
        String id = (opId == null || opId.isBlank()) ? UUID.randomUUID().toString() : opId;
        if (held) {
            state.treasury = Math.addExact(state.treasury, toTreasury);
            state.presidentTreasury = Math.addExact(state.presidentTreasury, toPres);
            if (toTreasury > 0) appendOp(id + ":t", cleanEvent, "TREASURY", toTreasury, "event", cleanNote, nowMs, false);
            if (toPres > 0) appendOp(id + ":p", cleanEvent, "PRESIDENT", toPres, "event_pres", cleanNote, nowMs, false);
        } else if (totalEscrow > 0) {
            appendOp(id + ":r", cleanEvent, "REFUND", totalEscrow, "refund", cleanNote, nowMs, false);
        }
        var result = new LinkedHashMap<>(split);
        result.put("treasury", state.treasury);
        result.put("presidentTreasury", state.presidentTreasury);
        result.put("eventId", cleanEvent);
        result.put("prizeCheck", toPrize);
        recordReceipt(opId, hash, 200, "", result, nowMs);
        try {
            persist();
            return new ElectionModule.BridgeReply(200, result, "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    // ------------------------------------------------------------------
    // Impeachment state machine
    // ------------------------------------------------------------------

    synchronized ElectionModule.BridgeReply signImpeach(
            String actorUuid, String actorName, String reason, String opId,
            boolean presidentActive, String presidentName, String presidentUuid,
            int activePlayers, long nowMs) {
        String cleanReason = clean(reason == null ? "" : reason, 200);
        String hash = "IS|" + actorUuid + "|" + cleanReason;
        var prior = checkReceipt(opId, hash);
        if (prior != null) return prior;

        if (!presidentActive || presidentName == null || presidentName.isBlank()) {
            return err(409, "impeach_not_active");
        }
        if ("NONE".equals(state.impeachState) && nowMs < state.impeachCooldownUntil) {
            return err(409, "impeach_cooldown");
        }
        if ("VOTING".equals(state.impeachState)) {
            return err(409, "impeach_already_voting");
        }
        if (presidentUuid != null && presidentUuid.equalsIgnoreCase(actorUuid)) {
            return err(403, "self_impeach_forbidden");
        }
        if (state.impeachSigners.contains(actorUuid)) {
            return err(409, "already_signed");
        }
        if ("NONE".equals(state.impeachState)) {
            state.impeachState = "PETITION";
            state.impeachTarget = presidentName;
            state.impeachReason = cleanReason.isEmpty() ? "Петиция граждан" : cleanReason;
            state.impeachSigners.clear();
            state.impeachVotes.clear();
            state.impeachYes = 0;
            state.impeachNo = 0;
        }
        state.impeachActivePlayers = Math.max(1, activePlayers);
        state.impeachSigners.add(actorUuid);
        int pct = cfgInt("impeach_threshold_pct", 40);
        int required = Math.max(1, (state.impeachActivePlayers * pct + 99) / 100);
        if (state.impeachSigners.size() >= required) {
            state.impeachState = "VOTING";
            int voteHours = cfgInt("impeach_vote_hours", 24);
            state.impeachEndsAt = nowMs + voteHours * 3_600_000L;
        }
        var view = impeachmentView();
        recordReceipt(opId, hash, 200, "", view, nowMs);
        try {
            persist();
            return new ElectionModule.BridgeReply(200, view, "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    synchronized ElectionModule.BridgeReply voteImpeach(String voterUuid, String choice, String opId, long nowMs) {
        String c = choice == null ? "" : choice.strip().toLowerCase(Locale.ROOT);
        if (!c.equals("remove") && !c.equals("keep")) return err(400, "invalid_choice");
        String hash = "IV|" + voterUuid + "|" + c;
        var prior = checkReceipt(opId, hash);
        if (prior != null) return prior;

        if (!"VOTING".equals(state.impeachState)) return err(409, "impeach_not_active");
        if (state.impeachEndsAt > 0 && nowMs >= state.impeachEndsAt) return err(409, "impeach_not_active");
        if (state.impeachVotes.containsKey(voterUuid)) return err(409, "already_voted");

        state.impeachVotes.put(voterUuid, c);
        if (c.equals("remove")) state.impeachYes++;
        else state.impeachNo++;

        var view = impeachmentView();
        recordReceipt(opId, hash, 200, "", view, nowMs);
        try {
            persist();
            return new ElectionModule.BridgeReply(200, view, "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    synchronized ElectionModule.BridgeReply cancelImpeach(String actorName, String reason, String opId, long nowMs) {
        String cleanReason = clean(reason == null ? "" : reason, 200);
        String hash = "IC|" + actorName + "|" + cleanReason;
        var prior = checkReceipt(opId, hash);
        if (prior != null) return prior;

        resetImpeachLocked(nowMs);
        var view = impeachmentView();
        recordReceipt(opId, hash, 200, "", view, nowMs);
        try {
            persist();
            return new ElectionModule.BridgeReply(200, view, "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    /** Returns true if voting window finished and president should be removed. */
    synchronized boolean resolveExpiredImpeach(long nowMs) {
        if (!"VOTING".equals(state.impeachState) || state.impeachEndsAt <= 0 || nowMs < state.impeachEndsAt) {
            return false;
        }
        int quorumPct = cfgInt("impeach_quorum_pct", 50);
        int active = Math.max(1, state.impeachActivePlayers);
        int quorum = Math.max(1, (active * quorumPct + 99) / 100);
        int total = state.impeachYes + state.impeachNo;
        boolean remove = total >= quorum && state.impeachYes > state.impeachNo;
        resetImpeachLocked(nowMs);
        try { persist(); } catch (IOException ignored) {}
        return remove;
    }

    synchronized void clearImpeachOnTermEnd() {
        if (!"NONE".equals(state.impeachState)) {
            state.impeachState = "NONE";
            state.impeachTarget = "";
            state.impeachReason = "";
            state.impeachEndsAt = 0;
            state.impeachYes = 0;
            state.impeachNo = 0;
            state.impeachSigners.clear();
            state.impeachVotes.clear();
            try { persist(); } catch (IOException ignored) {}
        }
    }

    private void resetImpeachLocked(long nowMs) {
        state.impeachState = "NONE";
        state.impeachTarget = "";
        state.impeachReason = "";
        state.impeachEndsAt = 0;
        state.impeachYes = 0;
        state.impeachNo = 0;
        state.impeachSigners.clear();
        state.impeachVotes.clear();
        int cdHours = cfgInt("impeach_cooldown_hours", 48);
        state.impeachCooldownUntil = nowMs + cdHours * 3_600_000L;
    }

    // ------------------------------------------------------------------
    // Config, billboards & voice clips
    // ------------------------------------------------------------------

    synchronized ElectionModule.BridgeReply updateConfig(JsonObject raw) {
        var next = new LinkedHashMap<>(state.config);
        try {
            int[][] specs = {
            };
            Map<String, int[]> ranges = new LinkedHashMap<>();
            ranges.put("prize_cap", new int[]{0, 1000});
            ranges.put("shop_tax_pct", new int[]{0, 25});
            ranges.put("daily_limit_pct", new int[]{5, 50});
            ranges.put("daily_limit_min", new int[]{0, 500});
            ranges.put("daily_limit_max", new int[]{50, 1000});
            ranges.put("withdraw_log_threshold", new int[]{1, 200});
            ranges.put("voice_max_sec", new int[]{3, 60});
            ranges.put("voice_cd_min", new int[]{1, 240});
            ranges.put("impeach_threshold_pct", new int[]{10, 80});
            ranges.put("impeach_active_days", new int[]{1, 30});
            ranges.put("impeach_min_hours", new int[]{0, 50});
            ranges.put("impeach_vote_hours", new int[]{6, 72});
            ranges.put("impeach_quorum_pct", new int[]{10, 90});
            ranges.put("impeach_cooldown_hours", new int[]{0, 168});
            ranges.put("order_afk_close_hours", new int[]{12, 168});
            ranges.put("max_drafts_per_term", new int[]{1, 30});
            ranges.put("billboard_refresh_sec", new int[]{2, 30});
            ranges.put("term_days", new int[]{7, 30});
            for (var e : ranges.entrySet()) {
                if (raw.has(e.getKey()) && !raw.get(e.getKey()).isJsonNull()) {
                    var el = raw.get(e.getKey());
                    if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
                        return err(400, "invalid_config");
                    }
                    int val = el.getAsInt();
                    if (val < e.getValue()[0] || val > e.getValue()[1]) return err(400, "invalid_config");
                    next.put(e.getKey(), val);
                }
            }
            if (raw.has("pres_cut_after_prize_cap") && !raw.get("pres_cut_after_prize_cap").isJsonNull()) {
                var el = raw.get("pres_cut_after_prize_cap");
                if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isBoolean()) return err(400, "invalid_config");
                next.put("pres_cut_after_prize_cap", el.getAsBoolean());
            }
            if (raw.has("video_default_source") && !raw.get("video_default_source").isJsonNull()) {
                String src = raw.get("video_default_source").getAsString().strip();
                if (!src.equals("server") && !src.equals("youtube")) return err(400, "invalid_config");
                next.put("video_default_source", src);
            }
            int minLim = ((Number) next.get("daily_limit_min")).intValue();
            int maxLim = ((Number) next.get("daily_limit_max")).intValue();
            if (minLim > maxLim) return err(400, "invalid_config");
            state.config = next;
            persist();
            return new ElectionModule.BridgeReply(200, Map.of("saved", true, "config", configView()), "");
        } catch (RuntimeException | IOException e) {
            return err(e instanceof IOException ? 503 : 400, e instanceof IOException ? "civic_storage_unavailable" : "invalid_config");
        }
    }

    synchronized ElectionModule.BridgeReply replaceBillboards(JsonArray items) {
        if (items == null || items.size() > MAX_BILLBOARDS) return err(400, "invalid_billboard");
        var out = new ArrayList<Map<String, Object>>();
        for (var el : items) {
            if (!el.isJsonObject()) return err(400, "invalid_billboard");
            var obj = el.getAsJsonObject();
            String id = obj.has("id") ? clean(obj.get("id").getAsString(), 64) : UUID.randomUUID().toString();
            String label = obj.has("label") ? clean(obj.get("label").getAsString(), 64) : "";
            String world = obj.has("world") ? obj.get("world").getAsString().strip() : "overworld";
            String facing = obj.has("facing") ? obj.get("facing").getAsString().strip().toLowerCase(Locale.ROOT) : "north";
            if (label.length() < 2 || !VALID_WORLDS.contains(world) || !VALID_FACINGS.contains(facing)) {
                return err(400, "invalid_billboard");
            }
            var row = new LinkedHashMap<String, Object>();
            row.put("id", id);
            row.put("label", label);
            row.put("world", world);
            row.put("facing", facing);
            for (String k : new String[]{"x1", "y1", "z1", "x2", "y2", "z2"}) {
                if (!obj.has(k) || !obj.get(k).isJsonPrimitive() || !obj.get(k).getAsJsonPrimitive().isNumber()) {
                    return err(400, "invalid_billboard");
                }
                row.put(k, obj.get(k).getAsInt());
            }
            var mods = new ArrayList<String>();
            if (obj.has("modules") && obj.get("modules").isJsonArray()) {
                for (var m : obj.get("modules").getAsJsonArray()) {
                    if (m.isJsonPrimitive()) mods.add(clean(m.getAsString(), 24));
                }
            }
            row.put("modules", mods);
            row.put("syncStatus", "synced");
            out.add(row);
        }
        state.billboards = out;
        try {
            persist();
            return new ElectionModule.BridgeReply(200, out, "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    synchronized ElectionModule.BridgeReply deleteBillboard(String id) {
        if (id == null || id.isBlank()) return err(400, "invalid_billboard");
        boolean removed = state.billboards.removeIf(b -> id.equals(String.valueOf(b.get("id"))));
        try {
            persist();
            return new ElectionModule.BridgeReply(200, Map.of("deleted", removed), "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    synchronized ElectionModule.BridgeReply hideVoiceClip(String clipId) {
        if (clipId == null || clipId.isBlank()) return err(400, "invalid_clip");
        boolean found = false;
        for (var c : state.voiceClips) {
            if (clipId.equals(String.valueOf(c.get("id")))) {
                c.put("hidden", true);
                found = true;
                break;
            }
        }
        if (!found) {
            if (state.voiceClips.size() >= MAX_VOICE_CLIPS) state.voiceClips.remove(state.voiceClips.size() - 1);
            var row = new LinkedHashMap<String, Object>();
            row.put("id", clean(clipId, 64));
            row.put("hidden", true);
            state.voiceClips.add(0, row);
        }
        try {
            persist();
            return new ElectionModule.BridgeReply(200, Map.of("id", clipId, "hidden", true), "");
        } catch (IOException e) {
            return err(503, "civic_storage_unavailable");
        }
    }

    private static ElectionModule.BridgeReply err(int status, String code) {
        return new ElectionModule.BridgeReply(status, Map.of(), code);
    }

    private static String clean(String raw, int limit) {
        if (raw == null) return "";
        var sb = new StringBuilder(Math.min(raw.length(), limit));
        raw.codePoints().forEach(cp -> {
            if (sb.length() < limit && !Character.isISOControl(cp)) sb.appendCodePoint(cp);
        });
        return sb.toString().strip();
    }
}
