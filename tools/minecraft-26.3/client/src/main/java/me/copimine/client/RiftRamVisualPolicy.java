package me.copimine.client;

import java.util.List;
import java.util.Locale;

/** Signed visual ids index the number of plates already lost by the Rift Ram. */
public final class RiftRamVisualPolicy {
    public static final String ARMOR0_VISUAL = "END_RIFT_RAM_ARMOR0_V1";
    public static final String ARMOR1_VISUAL = "END_RIFT_RAM_ARMOR1_V1";
    public static final String ARMOR2_VISUAL = "END_RIFT_RAM_ARMOR2_V1";
    public static final String ARMOR3_VISUAL = "END_RIFT_RAM_ARMOR3_V1";
    public static final String ARMOR4_VISUAL = "END_RIFT_RAM_ARMOR4_V1";
    public static final String ARMOR5_VISUAL = "END_RIFT_RAM_ARMOR5_V1";
    private static final List<String> VISUALS = List.of(ARMOR0_VISUAL, ARMOR1_VISUAL, ARMOR2_VISUAL,
            ARMOR3_VISUAL, ARMOR4_VISUAL, ARMOR5_VISUAL, "END_RIFT_RAM_ARMOR6_V1", "END_RIFT_RAM_ARMOR7_V1");

    private RiftRamVisualPolicy() {
    }

    public static String visualForArmorStage(int stage) {
        return VISUALS.get(Math.clamp(stage, 0, VISUALS.size() - 1));
    }

    /** Returns -1 for an unbound Ravager or an unrelated visual definition. */
    public static int stageForVisual(String visualId) {
        return visualId == null ? -1 : VISUALS.indexOf(visualId.trim().toUpperCase(Locale.ROOT));
    }

    /** Vanilla entity metadata is available on first tracking, before the bridge heartbeat. */
    public static String resolveVisual(String signedVisual, String translationKey) {
        if (signedVisual != null && !signedVisual.isBlank()) return signedVisual;
        String prefix = "copimine.rift.ram.stage.";
        if (translationKey == null || !translationKey.startsWith(prefix)
                || translationKey.length() != prefix.length()+1) return "";
        int stage = translationKey.charAt(prefix.length()) - '0';
        return stage >= 0 && stage < VISUALS.size() ? VISUALS.get(stage) : "";
    }

    public static boolean isRiftRamVisual(String visualId) {
        return stageForVisual(visualId) >= 0;
    }
}
