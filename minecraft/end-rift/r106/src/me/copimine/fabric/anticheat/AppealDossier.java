package me.copimine.fabric.anticheat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Persists structured server-side anti-cheat evidence & 60s behavior timeline dossiers
 * whenever a player receives an automatic anti-cheat ban.
 *
 * The dossier stays strictly local on the game server until the banned player explicitly
 * submits an appeal with opt-in consent on copimine.ru using their appeal code.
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
        String appealCode = generateCode();
        if (server == null || player == null) return appealCode;
        try {
            Path dir = appealsDir(server);
            Files.createDirectories(dir);

            JsonObject root = new JsonObject();
            root.addProperty("schemaVersion", 1);
            root.addProperty("appealCode", appealCode);
            root.addProperty("createdAt", Instant.now().toString());
            root.addProperty("playerName", player.getGameProfile().name());
            root.addProperty("playerUuid", player.getUUID().toString());
            root.addProperty("dimension", player.level().dimension().identifier().toString());
            root.addProperty("posX", round2(player.getX()));
            root.addProperty("posY", round2(player.getY()));
            root.addProperty("posZ", round2(player.getZ()));
            root.addProperty("gameMode", player.gameMode.getGameModeForPlayer().getName());
            root.addProperty("pingMs", player.connection == null ? -1 : player.connection.latency());
            root.addProperty("ruleCode", code == null ? "" : code);
            root.addProperty("reason", reason == null ? "" : reason);
            root.addProperty("banDurationDays", banDurationDays);
            root.addProperty("launcherVersion", launcherVersion == null ? "" : launcherVersion);
            root.addProperty("coreShaPrefix", coreShaPrefix == null ? "" : coreShaPrefix);
            root.addProperty("vlSummary", vlSummary == null ? "" : vlSummary);

            JsonArray modsArr = new JsonArray();
            if (mods != null) {
                for (String m : mods) if (m != null && !m.isBlank()) modsArr.add(m);
            }
            root.add("reportedMods", modsArr);

            JsonArray findArr = new JsonArray();
            if (findings != null) {
                for (String f : findings) if (f != null && !f.isBlank()) findArr.add(f);
            }
            root.add("findings", findArr);

            JsonArray flagArr = new JsonArray();
            if (recentFlags != null) {
                for (String fl : recentFlags) if (fl != null && !fl.isBlank()) flagArr.add(fl);
            }
            root.add("recentFlags", flagArr);

            JsonArray timeline = new JsonArray();
            if (behaviorTimeline != null) {
                for (var s : behaviorTimeline) {
                    JsonObject row = new JsonObject();
                    row.addProperty("tick", s.tick());
                    row.addProperty("dim", s.dimension());
                    row.addProperty("x", round2(s.x()));
                    row.addProperty("y", round2(s.y()));
                    row.addProperty("z", round2(s.z()));
                    row.addProperty("yaw", round1(s.yaw()));
                    row.addProperty("pitch", round1(s.pitch()));
                    row.addProperty("speedBps", round2(s.speedBps()));
                    row.addProperty("dyBps", round2(s.dyBps()));
                    row.addProperty("onGround", s.onGround());
                    row.addProperty("airTicks", s.airTicks());
                    row.addProperty("pingMs", s.pingMs());
                    row.addProperty("attacks20t", s.attacks20t());
                    row.addProperty("mode", s.gameMode());
                    timeline.add(row);
                }
            }
            root.add("behaviorTimeline60s", timeline);

            Path file = dir.resolve(appealCode + ".json");
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
            // Make readable for copimine-site group (if configured) so consented appeal lookup works cleanly
            try {
                file.toFile().setReadable(true, false);
                dir.toFile().setReadable(true, false);
                dir.toFile().setExecutable(true, false);
            } catch (Throwable ignored) {
            }
        } catch (IOException ignored) {
        }
        return appealCode;
    }

    private static double round2(double v) {
        return Double.isFinite(v) ? Math.round(v * 100.0) / 100.0 : 0.0;
    }

    private static double round1(double v) {
        return Double.isFinite(v) ? Math.round(v * 10.0) / 10.0 : 0.0;
    }
}
