package me.copimine.fabric.anticheat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * R126 Server-side anti-cheat ban dossier store.
 *
 * Persists BOTH:
 *  - Core server incident metadata (always included in appeal review: code, time, coords, rule, reason, VL, recent flags, Grim 5m).
 *  - Extended diagnostic telemetry (launcher version, reported mods, findings, 60s behavior timeline),
 *    which stays strictly private on the game server (chmod 0600) and is ONLY projected over the bridge
 *    by AppealView.project(dossier, true) when the banned player explicitly gives opt-in consent.
 */
public final class AppealDossier {
    private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final SecureRandom RNG = new SecureRandom();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private AppealDossier() {}

    public static String generateCode() {
        StringBuilder sb = new StringBuilder(12);
        sb.append("CM-AC-");
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_ALPHABET[RNG.nextInt(CODE_ALPHABET.length)]);
        }
        return sb.toString();
    }

    public static Path appealsDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT)
            .resolve("copimine-anticheat")
            .resolve("appeals");
    }

    public static String writeBanDossier(
            MinecraftServer server,
            ServerPlayer player,
            String code,
            String reason,
            int banDurationDays,
            String launcherVersion,
            String coreShaPrefix,
            List<String> mods,
            List<String> findings,
            String vlSummary,
            List<ServerCheatGuard.BehaviorSample> behaviorTimeline,
            List<String> recentFlags) {
        if (server == null || player == null) return generateCode();
        int grim5m = 0;
        try { grim5m = GrimLiveFeed.recentCount(player.getUUID()); } catch (Throwable ignored) {}
        return writeFull(
            server,
            "server",
            player.getUUID(),
            player.getGameProfile().name(),
            player.level().dimension().identifier().toString(),
            round2(player.getX()),
            round2(player.getY()),
            round2(player.getZ()),
            code,
            reason,
            banDurationDays,
            launcherVersion,
            coreShaPrefix,
            mods,
            findings,
            vlSummary,
            grim5m,
            behaviorTimeline,
            recentFlags
        );
    }

    public static String writeLauncherBanDossier(
            MinecraftServer server,
            UUID playerUuid,
            String playerName,
            ServerPlayer onlinePlayer,
            String code,
            String reason,
            String detail,
            int banDurationDays,
            String launcherVersion,
            List<String> mods,
            String vlSummary,
            List<ServerCheatGuard.BehaviorSample> behaviorTimeline,
            List<String> recentFlags) {
        String dim = onlinePlayer != null ? onlinePlayer.level().dimension().identifier().toString() : "minecraft:overworld";
        double px = onlinePlayer != null ? round2(onlinePlayer.getX()) : 0.0;
        double py = onlinePlayer != null ? round2(onlinePlayer.getY()) : 64.0;
        double pz = onlinePlayer != null ? round2(onlinePlayer.getZ()) : 0.0;
        int grim5m = 0;
        try { grim5m = GrimLiveFeed.recentCount(playerUuid); } catch (Throwable ignored) {}
        List<String> flags = recentFlags == null || recentFlags.isEmpty()
            ? List.of("launcher_tray [" + (code == null ? "" : code) + "] " + (detail == null ? "" : detail))
            : recentFlags;
        List<String> findings = detail == null || detail.isBlank() ? List.of() : List.of(detail);
        return writeFull(
            server,
            "launcher_tray",
            playerUuid,
            playerName,
            dim,
            px, py, pz,
            code,
            reason,
            banDurationDays,
            launcherVersion,
            "",
            mods,
            findings,
            vlSummary == null || vlSummary.isBlank() ? "launcher_tray=" + code : vlSummary,
            grim5m,
            behaviorTimeline,
            flags
        );
    }

    private static String writeFull(
            MinecraftServer server,
            String source,
            UUID playerUuid,
            String playerName,
            String dimension,
            double posX, double posY, double posZ,
            String code,
            String reason,
            int banDurationDays,
            String launcherVersion,
            String coreShaPrefix,
            List<String> mods,
            List<String> findings,
            String vlSummary,
            int grimRecent5m,
            List<ServerCheatGuard.BehaviorSample> behaviorTimeline,
            List<String> recentFlags) {
        String appealCode = generateCode();
        if (server == null || playerUuid == null) return appealCode;
        try {
            Path dir = appealsDir(server);
            Files.createDirectories(dir);

            JsonObject root = new JsonObject();
            root.addProperty("schemaVersion", 2);
            root.addProperty("appealCode", appealCode);
            root.addProperty("status", "pending");
            root.addProperty("source", source == null ? "server" : source);
            root.addProperty("createdAt", Instant.now().toString());
            root.addProperty("playerName", playerName == null ? "" : playerName);
            root.addProperty("playerUuid", playerUuid.toString());
            root.addProperty("dimension", dimension == null || dimension.isBlank() ? "minecraft:overworld" : dimension);
            root.addProperty("posX", posX);
            root.addProperty("posY", posY);
            root.addProperty("posZ", posZ);
            root.addProperty("ruleCode", code == null ? "" : code);
            root.addProperty("reason", reason == null ? "" : reason);
            root.addProperty("banDurationDays", banDurationDays);
            root.addProperty("vlSummary", vlSummary == null ? "" : vlSummary);
            root.addProperty("grimRecent5m", Math.max(0, grimRecent5m));
            root.addProperty("launcherVersion", launcherVersion == null ? "" : launcherVersion);
            if (coreShaPrefix != null && !coreShaPrefix.isBlank()) {
                root.addProperty("coreShaPrefix", coreShaPrefix);
            }

            JsonArray flagsArr = new JsonArray();
            if (recentFlags != null) {
                int start = Math.max(0, recentFlags.size() - 32);
                for (int i = start; i < recentFlags.size(); i++) {
                    String f = recentFlags.get(i);
                    if (f != null && !f.isBlank()) flagsArr.add(f.length() > 180 ? f.substring(0, 180) : f);
                }
            }
            root.add("recentFlags", flagsArr);

            JsonArray modsArr = new JsonArray();
            if (mods != null) {
                for (String m : mods) {
                    if (modsArr.size() >= 256) break;
                    if (m != null && !m.isBlank()) modsArr.add(m.length() > 100 ? m.substring(0, 100) : m);
                }
            }
            root.add("reportedMods", modsArr);

            JsonArray findArr = new JsonArray();
            if (findings != null) {
                for (String f : findings) {
                    if (findArr.size() >= 32) break;
                    if (f != null && !f.isBlank()) findArr.add(f.length() > 160 ? f.substring(0, 160) : f);
                }
            }
            root.add("reportedFindings", findArr);

            JsonArray timelineArr = new JsonArray();
            if (behaviorTimeline != null) {
                int start = Math.max(0, behaviorTimeline.size() - 60);
                for (int i = start; i < behaviorTimeline.size(); i++) {
                    var s = behaviorTimeline.get(i);
                    if (s == null) continue;
                    JsonObject rec = new JsonObject();
                    rec.addProperty("tick", s.tick());
                    rec.addProperty("dim", s.dimension());
                    rec.addProperty("x", round2(s.x()));
                    rec.addProperty("y", round2(s.y()));
                    rec.addProperty("z", round2(s.z()));
                    rec.addProperty("speedBps", round2(s.speedBps()));
                    rec.addProperty("dyBps", round2(s.dyBps()));
                    rec.addProperty("onGround", s.onGround());
                    rec.addProperty("airTicks", s.airTicks());
                    rec.addProperty("attacks20t", s.attacks20t());
                    rec.addProperty("pingMs", s.pingMs());
                    rec.addProperty("gameMode", s.gameMode());
                    timelineArr.add(rec);
                }
            }
            root.add("behaviorTimeline60s", timelineArr);

            boolean posix = Files.getFileStore(dir).supportsFileAttributeView("posix");
            if (posix) Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
            for (int attempt = 0; attempt < 5; attempt++) {
                Path file = dir.resolve(appealCode + ".json");
                try {
                    if (posix) Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                    else Files.createFile(file);
                } catch (FileAlreadyExistsException taken) {
                    appealCode = generateCode();
                    root.addProperty("appealCode", appealCode);
                    continue;
                }
                Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
                return appealCode;
            }
        } catch (IOException failed) {
            System.getLogger(AppealDossier.class.getName()).log(System.Logger.Level.ERROR, "Could not persist anti-cheat incident record.");
        }
        return appealCode;
    }

    private static double round2(double v) {
        return Double.isFinite(v) ? Math.round(v * 100.0) / 100.0 : 0.0;
    }
}
