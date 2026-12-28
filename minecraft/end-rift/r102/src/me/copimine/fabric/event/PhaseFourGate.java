package me.copimine.fabric.event;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R88 PhaseFourGate:
 * Enables the full Phase IV cinematic and 8-section big-arena collapse (radius 34 -> 58)
 * for BOTH official event runs and admin/test runs whenever a signed arena-phase-bridge plan
 * is installed on the server (such as prod and map74), while gracefully falling back to
 * restoreDecor in synthetic test arenas that lack a signed collapse plan.
 */
public final class PhaseFourGate {
    private static final Path BRIDGE_CFG = Path.of("config/copimine/arena-phase-bridge/phase-bridge.properties");

    private PhaseFourGate() {}

    public static boolean shouldExpand(boolean official) {
        return official || Files.isRegularFile(BRIDGE_CFG);
    }
}
