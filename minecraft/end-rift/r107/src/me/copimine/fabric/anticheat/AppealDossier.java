package me.copimine.fabric.anticheat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.attribute.PosixFilePermissions;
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
 * Persists the minimum server-side incident metadata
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
            root.addProperty("schemaVersion", 2);
            root.addProperty("appealCode", appealCode);
            root.addProperty("createdAt", Instant.now().toString());
            root.addProperty("playerName", player.getGameProfile().name());
            root.addProperty("playerUuid", player.getUUID().toString());
            root.addProperty("dimension", player.level().dimension().identifier().toString());
            root.addProperty("posX", round2(player.getX()));
            root.addProperty("posY", round2(player.getY()));
            root.addProperty("posZ", round2(player.getZ()));
            root.addProperty("ruleCode", code == null ? "" : code);
            root.addProperty("reason", reason == null ? "" : reason);
            root.addProperty("banDurationDays", banDurationDays);
            // No consent has been given at ban time. Store only the server incident.
            // The game server itself serves this record over the guarded local bridge.
            boolean posix = Files.getFileStore(dir).supportsFileAttributeView("posix");
            if (posix) Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
            for (int attempt=0;attempt<5;attempt++) {
                Path file=dir.resolve(appealCode+".json");
                try {
                    if (posix) Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                    else Files.createFile(file);
                } catch (FileAlreadyExistsException taken) {
                    appealCode=generateCode();
                    root.addProperty("appealCode",appealCode);
                    continue;
                }
                Files.writeString(file,GSON.toJson(root),StandardCharsets.UTF_8);
                return appealCode;
            }
        } catch (IOException failed) {
            System.getLogger(AppealDossier.class.getName()).log(System.Logger.Level.ERROR,"Could not persist anti-cheat incident record.");
        }
        return appealCode;
    }

    private static double round2(double v) {
        return Double.isFinite(v) ? Math.round(v*100.0)/100.0 : 0.0;
    }
}
