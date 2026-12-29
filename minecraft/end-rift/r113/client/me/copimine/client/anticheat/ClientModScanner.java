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
 * R113 Client-side deep scanner inspecting:
 *  1. FabricLoader mods & JAR origins
 *  2. mods/ directory (depth <= 2, renamed JARs & executables)
 *  3. resourcepacks/ & shaderpacks/ (X-Ray models/blockstates/textures & executables)
 *  4. Active selected resource pack IDs
 *  5. JVM classloader probe for known cheat / ghost / injector entry classes
 *  6. JVM input arguments (-javaagent / -agentlib / -agentpath) & injection env vars
 *  7. Active JVM thread names (catches runtime-injected cheat threads)
 *
 * Strictly JVM-internal & Minecraft gameDir only — zero OS-wide process snooping.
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

        // 2. Scan <gameDir>/mods/, resourcepacks/, shaderpacks/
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

            Path rpDir = gameDir.resolve("resourcepacks");
            if (Files.isDirectory(rpDir)) {
                try (Stream<Path> list = Files.list(rpDir)) {
                    list.forEach(p -> rawFindings.addAll(BlacklistRules.inspectResourcePack(p)));
                } catch (IOException ignored) {
                }
            }

            Path shDir = gameDir.resolve("shaderpacks");
            if (Files.isDirectory(shDir)) {
                try (Stream<Path> list = Files.list(shDir)) {
                    list.forEach(p -> rawFindings.addAll(BlacklistRules.inspectShaderPack(p)));
                } catch (IOException ignored) {
                }
            }
        }

        // 3. Probe currently selected resource pack IDs
        if (selectedPackIds != null) {
            for (String pid : selectedPackIds) {
                if (pid == null || pid.isBlank() || "vanilla".equals(pid)) continue;
                BlacklistRules.Finding pHit = BlacklistRules.matchText(pid, "ACTIVE_RP", pid);
                if (pHit != null && pHit.severity() != BlacklistRules.Severity.CLEAN) {
                    rawFindings.add(new BlacklistRules.Finding(
                        BlacklistRules.Severity.BLOCKED_MOD, "ACTIVE_RP", pid, pHit.detail()));
                } else {
                    String xHit = BlacklistRules.matchRpXrayText(pid);
                    if (xHit != null) {
                        rawFindings.add(new BlacklistRules.Finding(
                            BlacklistRules.Severity.BLOCKED_MOD, "ACTIVE_RP", pid, xHit));
                    }
                }
            }
        }

        // 4. Runtime JVM checks (classloader, JVM args, injection env vars, active threads)
        probeJvmRuntime(rawFindings);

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

    /** Ultra-fast (<1ms, zero disk I/O) runtime probe for mid-session injection detection. */
    public static boolean hasLiveRuntimeAnomaly() {
        List<BlacklistRules.Finding> hits = new ArrayList<>();
        probeJvmRuntime(hits);
        return !hits.isEmpty();
    }

    private static void probeJvmRuntime(List<BlacklistRules.Finding> rawFindings) {
        // Classloader probe for known hacked/ghost client entry classes
        ClassLoader cl = ClientModScanner.class.getClassLoader();
        for (String cname : BlacklistRules.knownCheatClassNames()) {
            try {
                Class.forName(cname, false, cl);
                rawFindings.add(new BlacklistRules.Finding(
                    BlacklistRules.Severity.SEVERE_CHEAT, "CLASSLOADER_CHEAT", cname, "loaded"));
            } catch (ClassNotFoundException | LinkageError ignored) {
            }
        }

        // JVM input arguments (-javaagent / -agentlib / -agentpath)
        try {
            List<String> jvmArgs = ManagementFactory.getRuntimeMXBean().getInputArguments();
            rawFindings.addAll(BlacklistRules.inspectJvmArgs(jvmArgs));
        } catch (Throwable ignored) {
        }

        // Injection environment variables inside the running client JVM
        for (String env : BlacklistRules.DANGEROUS_ENV_VARS) {
            try {
                String val = System.getenv(env);
                if (val != null && !val.isBlank()) {
                    String low = val.toLowerCase(Locale.ROOT);
                    if (low.contains("-javaagent") || low.contains("-agentlib") || low.contains("-agentpath")
                            || low.contains("xbootclasspath")) {
                        rawFindings.add(new BlacklistRules.Finding(
                            BlacklistRules.Severity.SEVERE_CHEAT, "JVM_ENV_INJECT", env, "agent"));
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // Active JVM threads probe (catches post-join runtime injectors spinning named threads)
        try {
            for (Thread t : Thread.getAllStackTraces().keySet()) {
                if (t == null) continue;
                BlacklistRules.Finding tf = BlacklistRules.matchThreadName(t.getName());
                if (tf != null) rawFindings.add(tf);
            }
        } catch (Throwable ignored) {
        }
    }
}
