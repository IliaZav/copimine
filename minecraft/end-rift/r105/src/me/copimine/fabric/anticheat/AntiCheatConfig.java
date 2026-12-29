package me.copimine.fabric.anticheat;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/**
 * Runtime server configuration loaded from config/copimine/anticheat.properties.
 */
public final class AntiCheatConfig {
    private static final Path DEFAULT_PATH = Path.of("config", "copimine", "anticheat.properties");

    public final boolean enabled;
    public final boolean requireAttestation;
    public final int attestTimeoutTicks;
    public final boolean autoBanSevereCheats;
    public final int banDurationDays;
    public final boolean kickUtilityMods;
    public final boolean behavioralGuardEnabled;
    public final boolean exemptOps;
    public final Set<String> extraBlockedMods;
    public final Set<String> extraAllowedMods;

    private AntiCheatConfig(Properties p) {
        this.enabled = bool(p, "enabled", true);
        this.requireAttestation = bool(p, "requireAttestation", true);
        int sysTimeout = Integer.getInteger("copimine.ac.attestTimeoutTicks", -1);
        this.attestTimeoutTicks = sysTimeout > 0 ? sysTimeout : Math.max(20, intVal(p, "attestTimeoutTicks", 260));
        this.autoBanSevereCheats = bool(p, "autoBanSevereCheats", true);
        this.banDurationDays = Math.max(0, intVal(p, "banDurationDays", 0));
        this.kickUtilityMods = bool(p, "kickUtilityMods", true);
        this.behavioralGuardEnabled = bool(p, "behavioralGuardEnabled", true);
        this.exemptOps = bool(p, "exemptOps", true);
        this.extraBlockedMods = csvSet(p.getProperty("extraBlockedMods", ""));
        this.extraAllowedMods = csvSet(p.getProperty("extraAllowedMods", ""));
    }

    public static AntiCheatConfig load() {
        return loadFrom(DEFAULT_PATH);
    }

    public static AntiCheatConfig loadFrom(Path path) {
        Properties p = defaultProps();
        if (Files.isRegularFile(path)) {
            try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                p.load(r);
            } catch (IOException ignored) {
            }
        } else {
            try {
                if (path.getParent() != null) Files.createDirectories(path.getParent());
                try (Writer w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                    p.store(w, "CopiMine AntiCheat configuration");
                }
            } catch (IOException ignored) {
            }
        }
        return new AntiCheatConfig(p);
    }

    private static Properties defaultProps() {
        Properties p = new Properties();
        p.setProperty("enabled", "true");
        p.setProperty("requireAttestation", "true");
        p.setProperty("attestTimeoutTicks", "260");
        p.setProperty("autoBanSevereCheats", "true");
        p.setProperty("banDurationDays", "0");
        p.setProperty("kickUtilityMods", "true");
        p.setProperty("behavioralGuardEnabled", "true");
        p.setProperty("exemptOps", "true");
        p.setProperty("extraBlockedMods", "");
        p.setProperty("extraAllowedMods", "");
        return p;
    }

    private static boolean bool(Properties p, String k, boolean def) {
        String v = p.getProperty(k);
        if (v == null || v.isBlank()) return def;
        return Boolean.parseBoolean(v.trim());
    }

    private static int intVal(Properties p, String k, int def) {
        String v = p.getProperty(k);
        if (v == null || v.isBlank()) return def;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static Set<String> csvSet(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptySet();
        Set<String> out = new LinkedHashSet<>();
        for (String s : raw.split(",")) {
            String t = s.trim().toLowerCase(Locale.ROOT);
            if (!t.isEmpty()) out.add(t);
        }
        return Collections.unmodifiableSet(out);
    }
}
