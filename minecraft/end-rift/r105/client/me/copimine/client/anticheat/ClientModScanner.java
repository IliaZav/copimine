package me.copimine.client.anticheat;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import me.copimine.fabric.anticheat.AntiCheatWire;
import me.copimine.fabric.anticheat.BlacklistRules;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.Person;

/**
 * Client-side deep scanner inspecting FabricLoader mods, mods/ directory (including renamed JARs),
 * loaded cheat classes, JVM agent arguments, resourcepacks/, and active selected pack IDs.
 */
public final class ClientModScanner {
    public record ScanReport(
        int flags,
        String launcherVersion,
        String coreShaPrefix,
        List<String> findings,
        List<String> modSummary
    ) {}

    private ClientModScanner() {}

    public static ScanReport scan(Path gameDir, Collection<String> selectedPackIds) {
        List<BlacklistRules.Finding> rawFindings = new ArrayList<>();
        Set<String> modSummary = new LinkedHashSet<>();
        Set<Path> scannedJars = new LinkedHashSet<>();
        String coreShaPrefix = "";

        // 1. Inspect FabricLoader-loaded mods + their JAR origins
        try {
            for (ModContainer mc : FabricLoader.getInstance().getAllMods()) {
                ModMetadata meta = mc.getMetadata();
                String id = meta.getId();
                String ver = meta.getVersion() == null ? "" : meta.getVersion().getFriendlyString();
                if (modSummary.size() < 256) {
                    modSummary.add(id + "@" + ver);
                }

                boolean allowlisted = BlacklistRules.isAllowlistedModId(id);
                BlacklistRules.Finding idHit = BlacklistRules.matchText(id, "MOD_ID", id);
                if (idHit != null) rawFindings.add(idHit);
                BlacklistRules.Finding nameHit = BlacklistRules.matchText(meta.getName(), "MOD_NAME", id);
                if (nameHit != null) rawFindings.add(nameHit);

                if (!allowlisted) {
                    BlacklistRules.Finding descHit = BlacklistRules.matchText(meta.getDescription(), "MOD_DESC", id);
                    if (descHit != null) rawFindings.add(descHit);
                    for (Person author : meta.getAuthors()) {
                        BlacklistRules.Finding aHit = BlacklistRules.matchText(author.getName(), "MOD_AUTHOR", id);
                        if (aHit != null) rawFindings.add(aHit);
                    }
                }

                if (mc.getOrigin().getKind() != net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH) continue;
                for (Path originPath : mc.getOrigin().getPaths()) {
                    if (originPath == null) continue;
                    Path norm = originPath.toAbsolutePath().normalize();
                    if ("copimine_rift".equalsIgnoreCase(id) && coreShaPrefix.isEmpty() && Files.isRegularFile(norm)) {
                        scannedJars.add(norm);
                        String full = BlacklistRules.sha256Hex(norm).toLowerCase(Locale.ROOT);
                        coreShaPrefix = full.length() >= 16 ? full.substring(0, 16) : full;
                        continue;
                    }
                    if (Files.isRegularFile(norm) && norm.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                        if (scannedJars.add(norm)) {
                            rawFindings.addAll(BlacklistRules.inspectJar(norm));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        // 2. Scan <gameDir>/mods/ (depth <= 2) including renamed/unloaded JARs and executables
        if (gameDir != null) {
            Path modsDir = gameDir.resolve("mods");
            if (Files.isDirectory(modsDir)) {
                try (Stream<Path> walk = Files.walk(modsDir, 2)) {
                    walk.filter(Files::isRegularFile).forEach(p -> {
                        Path norm = p.toAbsolutePath().normalize();
                        String fname = norm.getFileName().toString();
                        String low = fname.toLowerCase(Locale.ROOT);
                        for (String ext : BlacklistRules.FORBIDDEN_MOD_EXEC_EXTS) {
                            if (low.endsWith(ext)) {
                                rawFindings.add(new BlacklistRules.Finding(
                                    BlacklistRules.Severity.SEVERE_CHEAT, "MOD_EXEC", fname, ext));
                                return;
                            }
                        }
                        if (low.endsWith(".jar") && scannedJars.add(norm)) {
                            rawFindings.addAll(BlacklistRules.inspectJar(norm));
                        }
                    });
                } catch (IOException ignored) {
                }
            }

            // 3. Scan <gameDir>/resourcepacks/ (ZIPs and unpacked dirs)
            Path rpDir = gameDir.resolve("resourcepacks");
            if (Files.isDirectory(rpDir)) {
                try (Stream<Path> list = Files.list(rpDir)) {
                    list.forEach(p -> rawFindings.addAll(BlacklistRules.inspectResourcePack(p)));
                } catch (IOException ignored) {
                }
            }
        }

        // 4. Probe currently selected resource pack IDs
        if (selectedPackIds != null) {
            for (String pid : selectedPackIds) {
                if (pid == null || pid.isBlank() || "vanilla".equals(pid)) continue;
                BlacklistRules.Finding pHit = BlacklistRules.matchText(pid, "ACTIVE_RP", pid);
                if (pHit != null && pHit.severity() != BlacklistRules.Severity.CLEAN) {
                    rawFindings.add(new BlacklistRules.Finding(
                        BlacklistRules.Severity.BLOCKED_MOD, "ACTIVE_RP", pid, pHit.detail()));
                }
            }
        }

        // 5. Probe JVM classloader for known cheat client entry classes
        ClassLoader cl = ClientModScanner.class.getClassLoader();
        for (String cname : BlacklistRules.knownCheatClassNames()) {
            try {
                Class.forName(cname, false, cl);
                rawFindings.add(new BlacklistRules.Finding(
                    BlacklistRules.Severity.SEVERE_CHEAT, "CLASSLOADER_CHEAT", cname, "loaded"));
            } catch (ClassNotFoundException | LinkageError ignored) {
            }
        }

        // 6. Inspect JVM input arguments for -javaagent / -agentlib / -agentpath
        try {
            List<String> jvmArgs = ManagementFactory.getRuntimeMXBean().getInputArguments();
            rawFindings.addAll(BlacklistRules.inspectJvmArgs(jvmArgs));
        } catch (Throwable ignored) {
        }

        List<BlacklistRules.Finding> deduped = BlacklistRules.deduplicate(rawFindings);
        List<String> encoded = new ArrayList<>(deduped.size());
        int flags = 0;
        for (BlacklistRules.Finding f : deduped) {
            encoded.add(f.encode());
            if (f.severity() == BlacklistRules.Severity.SEVERE_CHEAT) flags |= AntiCheatWire.FLAG_HAS_SEVERE;
            if (f.severity() == BlacklistRules.Severity.BLOCKED_MOD) flags |= AntiCheatWire.FLAG_HAS_BLOCKED;
        }
        String launcherVer = System.getenv("COPIMINE_LAUNCHER_VERSION");
        if (launcherVer == null) launcherVer = "";
        if (!launcherVer.isBlank()) flags |= AntiCheatWire.FLAG_FROM_LAUNCHER;

        return new ScanReport(flags, launcherVer, coreShaPrefix, encoded, new ArrayList<>(modSummary));
    }
}
