package me.copimine.fabric.election;

import com.google.gson.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.MinecraftServer;

/**
 * Fixed native bridge adapter for both `/api/v1/site/election*` and `/api/v1/civic/*`.
 * Authenticated loopback site requests with `source: "site"` can manage elections
 * without requiring an OP player to be logged into Minecraft.
 */
public final class CivicSiteRoutes {
    private static final String BASE = "/api/v1/site/election";
    private static final String CIVIC = "/api/v1/civic";
    private static final Set<String> ADMIN_KEYS = Set.of("actorUuid", "actorName", "beforeRevision", "source");
    private static final Set<String> ACTION_KEYS = Set.of("actorUuid", "actorName", "operationId", "expectedRevision", "action", "reason", "subject", "source");

    private CivicSiteRoutes() {}

    public static boolean ownsRead(String path) { return BASE.equals(path); }
    public static boolean ownsWrite(String path) { return (BASE + "/admin").equals(path) || (BASE + "/action").equals(path); }
    public static boolean ownsCivic(String path) { return CIVIC.equals(path) || path.startsWith(CIVIC + "/"); }

    public static ElectionModule.BridgeReply read() { return ElectionModule.publicBridge(); }

    public static ElectionModule.BridgeReply write(MinecraftServer server, String path, JsonObject body) {
        try {
            String source = optText(body, "source", 16);
            boolean siteAuth = "site".equals(source) || "website".equals(source);
            String actorLabel;
            if (siteAuth) {
                String uuidStr = optText(body, "actorUuid", 36);
                String actorName = optText(body, "actorName", 40);
                actorLabel = !actorName.isEmpty() ? actorName : (!uuidStr.isEmpty() ? uuidStr : "site-admin");
            } else {
                var actor = server.getPlayerList().getPlayer(uuid(body, "actorUuid"));
                if (!ElectionMenus.operator(actor)) return fail(403, "election_actor_forbidden");
                actorLabel = actor.getUUID().toString();
            }

            if ((BASE + "/admin").equals(path)) {
                if (!ADMIN_KEYS.containsAll(body.keySet())) return fail(400, "election_invalid_action");
                long before = body.has("beforeRevision") ? number(body, "beforeRevision") : 0;
                return siteAuth
                        ? ElectionModule.siteAdminBridge(before)
                        : ElectionModule.adminBridge(server.getPlayerList().getPlayer(uuid(body, "actorUuid")), before);
            }
            if (!(BASE + "/action").equals(path) || !ACTION_KEYS.containsAll(body.keySet())) {
                return fail(400, "election_invalid_action");
            }
            UUID opId = uuid(body, "operationId");
            long rev = number(body, "expectedRevision");
            String action = text(body, "action", 32);
            UUID subject = body.has("subject") && !body.get("subject").isJsonNull() && !body.get("subject").getAsString().isBlank()
                    ? uuid(body, "subject") : null;
            String reason = text(body, "reason", 200);
            if (siteAuth) {
                return ElectionModule.siteActionBridge(actorLabel, opId, rev, action, subject, reason);
            }
            var actor = server.getPlayerList().getPlayer(uuid(body, "actorUuid"));
            return ElectionModule.actionBridge(actor, opId, rev, action, subject, reason);
        } catch (IllegalArgumentException e) {
            return fail(400, "election_invalid_action");
        }
    }

    public static ElectionModule.BridgeReply handleCivic(
            MinecraftServer server, String method, String path, String rawQuery, JsonObject body) {
        try {
            String sub = path.length() > CIVIC.length() ? path.substring(CIVIC.length()) : "/";
            Map<String, String> query = parseQuery(rawQuery);
            long now = System.currentTimeMillis();

            if ("GET".equals(method)) {
                return switch (sub) {
                    case "/state" -> ElectionModule.civicStateBridge();
                    case "/voice-clips" -> new ElectionModule.BridgeReply(200, ElectionModule.civic().voiceClipsView(), "");
                    case "/contracts" -> new ElectionModule.BridgeReply(200, ElectionModule.civic().contractsFor(query.get("uuid")), "");
                    case "/config" -> new ElectionModule.BridgeReply(200, ElectionModule.civic().configView(), "");
                    default -> fail(404, "unsupported_action");
                };
            }
            if ("PUT".equals(method)) {
                JsonObject safeBody = body == null ? new JsonObject() : body;
                return switch (sub) {
                    case "/config" -> ElectionModule.civic().updateConfig(safeBody);
                    case "/billboards" -> ElectionModule.civic().replaceBillboards(
                            safeBody.has("items") && safeBody.get("items").isJsonArray()
                                    ? safeBody.getAsJsonArray("items") : new JsonArray());
                    default -> fail(404, "unsupported_action");
                };
            }
            if ("DELETE".equals(method)) {
                if ("/billboards".equals(sub)) {
                    return ElectionModule.civic().deleteBillboard(query.get("id"));
                }
                return fail(404, "unsupported_action");
            }
            if ("POST".equals(method)) {
                JsonObject b = body == null ? new JsonObject() : body;
                if (sub.startsWith("/voice-clips/") && sub.endsWith("/hide")) {
                    String cid = sub.substring("/voice-clips/".length(), sub.length() - "/hide".length());
                    return ElectionModule.civic().hideVoiceClip(cid);
                }
                return switch (sub) {
                    case "/vote" -> ElectionModule.siteVoteBridge(
                            uuid(b, "voterUuid"), optText(b, "voterName", 32), uuid(b, "candidateUuid"), uuid(b, "operationId"));
                    case "/impeach/sign" -> ElectionModule.civicSignImpeach(
                            uuid(b, "actorUuid"), optText(b, "actorName", 32), optText(b, "reason", 200),
                            optText(b, "operationId", 64), activeCount(server), now);
                    case "/impeach/vote" -> ElectionModule.civic().voteImpeach(
                            uuid(b, "voterUuid").toString(), text(b, "choice", 16), optText(b, "operationId", 64), now);
                    case "/impeach/cancel" -> ElectionModule.civic().cancelImpeach(
                            optText(b, "actorName", 40), text(b, "reason", 200), optText(b, "operationId", 64), now);
                    case "/treasury/deposit" -> ElectionModule.civic().deposit(
                            optText(b, "operationId", 64),
                            optLong(b, "amount", 0L),
                            b.has("price") && !b.get("price").isJsonNull() ? optLong(b, "price", 0L) : null,
                            optText(b, "from", 32),
                            optText(b, "kind", 32),
                            optText(b, "note", 160),
                            now,
                            optText(b, "utcDay", 16));
                    case "/treasury/withdraw" -> ElectionModule.civic().withdraw(
                            optText(b, "operationId", 64),
                            optLong(b, "amount", 0L),
                            optText(b, "to", 32),
                            optText(b, "kind", 32),
                            optText(b, "note", 160),
                            now,
                            optText(b, "utcDay", 16));
                    case "/treasury/event-settle" -> ElectionModule.civic().settleEvent(
                            optText(b, "operationId", 64),
                            optText(b, "eventId", 48),
                            optLong(b, "totalEscrow", 0L),
                            (int) optLong(b, "participants", 0L),
                            optText(b, "note", 160),
                            now);
                    default -> fail(404, "unsupported_action");
                };
            }
            return fail(405, "method_not_allowed");
        } catch (IllegalArgumentException e) {
            return fail(400, "election_invalid_action");
        }
    }

    private static int activeCount(MinecraftServer server) {
        if (server == null || server.getPlayerList() == null) return 1;
        return Math.max(1, server.getPlayerList().getPlayerCount());
    }

    private static Map<String, String> parseQuery(String raw) {
        var out = new HashMap<String, String>();
        if (raw == null || raw.isBlank()) return out;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
            String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            out.put(k, v);
        }
        return out;
    }

    private static String text(JsonObject body, String key, int length) {
        var v = body.get(key);
        if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isString()) throw new IllegalArgumentException();
        var value = v.getAsString();
        if (value.isEmpty() || value.length() > length || value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException();
        return value;
    }

    private static String optText(JsonObject body, String key, int length) {
        var v = body.get(key);
        if (v == null || v.isJsonNull()) return "";
        if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isString()) throw new IllegalArgumentException();
        var value = v.getAsString();
        if (value.length() > length || value.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException();
        return value.strip();
    }

    private static UUID uuid(JsonObject body, String key) {
        var value = text(body, key, 36);
        var id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
        return id;
    }

    private static long number(JsonObject body, String key) {
        var v = body.get(key);
        if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException();
        var value = v.getAsString();
        if (!value.matches("0|[1-9][0-9]{0,15}")) throw new IllegalArgumentException();
        long exact = Long.parseLong(value);
        if (exact > 9_007_199_254_740_991L) throw new IllegalArgumentException();
        return exact;
    }

    private static long optLong(JsonObject body, String key, long fallback) {
        if (!body.has(key) || body.get(key).isJsonNull()) return fallback;
        return number(body, key);
    }

    private static ElectionModule.BridgeReply fail(int status, String code) {
        return new ElectionModule.BridgeReply(status, Map.of(), code);
    }
}
