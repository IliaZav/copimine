package me.copimine.fabric.anticheat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * R126 Typed, consent-scoped projection of an anti-cheat ban dossier.
 *  - Without extra consent (opt=false): projects strictly server-recorded incident facts
 *    (code, time, coords, rule, reason, ban duration, VL summary, recent flags, Grim 5m count, source).
 *  - With explicit player consent (opt=true): additionally projects launcher version, sanitized mod list,
 *    reported findings, and 60-second behavioral timeline samples.
 */
public final class AppealView {
    private AppealView() {}

    static void scalars(JsonObject dst, JsonObject src, String... names) {
        for (String k : names) {
            JsonElement e = src.get(k);
            if (e != null && e.isJsonPrimitive()) dst.add(k, e.deepCopy());
        }
    }

    public static JsonObject project(JsonObject src, boolean opt) {
        JsonObject out = new JsonObject();
        scalars(out, src,
            "appealCode", "createdAt", "playerUuid", "playerName", "dimension",
            "posX", "posY", "posZ", "ruleCode", "reason", "banDurationDays",
            "vlSummary", "grimRecent5m", "source"
        );

        JsonArray flags = new JsonArray();
        if (src.has("recentFlags") && src.get("recentFlags").isJsonArray()) {
            for (var e : src.getAsJsonArray("recentFlags")) {
                if (flags.size() >= 32) break;
                if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
                    String s = e.getAsString();
                    flags.add(s.length() > 180 ? s.substring(0, 180) : s);
                }
            }
        }
        out.add("recentFlags", flags);

        if (!opt) return out;

        scalars(out, src, "launcherVersion");

        JsonArray mods = new JsonArray();
        if (src.has("reportedMods") && src.get("reportedMods").isJsonArray()) {
            for (var e : src.getAsJsonArray("reportedMods")) {
                if (mods.size() >= 256) break;
                if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()
                        && e.getAsString().matches("[A-Za-z0-9_.+@:=\\-]{1,100}")) {
                    mods.add(e.getAsString());
                }
            }
        }
        out.add("reportedMods", mods);

        JsonArray findings = new JsonArray();
        if (src.has("reportedFindings") && src.get("reportedFindings").isJsonArray()) {
            for (var e : src.getAsJsonArray("reportedFindings")) {
                if (findings.size() >= 32) break;
                if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
                    String s = e.getAsString();
                    findings.add(s.length() > 160 ? s.substring(0, 160) : s);
                }
            }
        }
        out.add("reportedFindings", findings);

        JsonArray samples = new JsonArray();
        if (src.has("behaviorTimeline60s") && src.get("behaviorTimeline60s").isJsonArray()) {
            for (var e : src.getAsJsonArray("behaviorTimeline60s")) {
                if (samples.size() >= 120) break;
                if (!e.isJsonObject()) continue;
                JsonObject rec = new JsonObject();
                scalars(rec, e.getAsJsonObject(),
                    "tick", "dim", "x", "y", "z", "speedBps", "dyBps", "onGround", "airTicks", "attacks20t", "pingMs", "gameMode");
                samples.add(rec);
            }
        }
        out.add("behaviorTimeline60s", samples);
        return out;
    }
}
