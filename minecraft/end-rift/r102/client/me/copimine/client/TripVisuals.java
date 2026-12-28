package me.copimine.client;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import me.copimine.fabric.Protocol;
import net.minecraft.resources.Identifier;

/**
 * Client-side registry of active elixir visual states:
 * - Maps all 12 elixirs (+ legacy modes) to dedicated full-screen GLSL post-processing shaders,
 *   dynamic player scale deformations, psychedelic skin overlays, color tints, and VoiceChat DSP modes!
 */
public final class TripVisuals {
    public record Visual(UUID uuid, String mode, long start, long until) {}

    private static final Map<Integer, Visual> VISUALS = new ConcurrentHashMap<>();

    private static final Identifier RAINBOW = tex("textures/entity/trip_rainbow.png");
    private static final Identifier SOUL    = tex("textures/entity/trip_soul.png");
    private static final Identifier VOID    = tex("textures/entity/trip_void.png");
    private static final Identifier ASH     = tex("textures/entity/trip_ash.png");

    // Legacy 4 shaders (kept for backward compatibility)
    private static final Identifier EMBER   = fx("trip_ember");
    private static final Identifier CURRENT = fx("trip_current");
    private static final Identifier ECLIPSE = fx("trip_eclipse");
    private static final Identifier PRISM   = fx("trip_prism");

    // 12 dedicated elixir shaders!
    private static final Identifier FX_FETA      = fx("trip_feta");
    private static final Identifier FX_KOLA      = fx("trip_kola");
    private static final Identifier FX_GIRION    = fx("trip_girion");
    private static final Identifier FX_SBP       = fx("trip_sbp");
    private static final Identifier FX_SOS       = fx("trip_sos");
    private static final Identifier FX_DRUN      = fx("trip_drun");
    private static final Identifier FX_CHUPS     = fx("trip_chups");
    private static final Identifier FX_BORSHEVIK = fx("trip_borshevik");
    private static final Identifier FX_ASHVEIL   = fx("trip_ashveil");
    private static final Identifier FX_SOULFIRE  = fx("trip_soulfire");
    private static final Identifier FX_VOIDTEAR  = fx("trip_voidtear");
    private static final Identifier FX_ZHUZEVO   = fx("trip_zhuzevo");

    private TripVisuals() {}

    private static Identifier tex(String path) {
        return Identifier.fromNamespaceAndPath("copimineclient", path);
    }

    private static Identifier fx(String name) {
        return Identifier.fromNamespaceAndPath("copimine", name);
    }

    public static void accept(Protocol.TripVisual pkt) {
        if (pkt.ticks() <= 0 || "NONE".equals(pkt.mode())) {
            VISUALS.remove(pkt.entityId());
            return;
        }
        long now = System.currentTimeMillis();
        VISUALS.put(pkt.entityId(), new Visual(pkt.uuid(), pkt.mode(), now, now + pkt.ticks() * 50L));
    }

    public static Identifier localEffect(int entityId, UUID uuid) {
        Visual v = VISUALS.get(entityId);
        if (v == null || !uuid.equals(v.uuid())) return null;
        return switch (mode(entityId)) {
            case "FETA" -> FX_FETA;
            case "KOLA" -> FX_KOLA;
            case "GIRION" -> FX_GIRION;
            case "SBP" -> FX_SBP;
            case "SOS" -> FX_SOS;
            case "DRUN" -> FX_DRUN;
            case "CHUPS" -> FX_CHUPS;
            case "BORSHEVIK" -> FX_BORSHEVIK;
            case "ASHVEIL" -> FX_ASHVEIL;
            case "SOULFIRE" -> FX_SOULFIRE;
            case "VOIDTEAR" -> FX_VOIDTEAR;
            case "ZHUZEVO" -> FX_ZHUZEVO;
            case "GIANT", "ASH" -> EMBER;
            case "TINY", "SOUL" -> CURRENT;
            case "VOID" -> ECLIPSE;
            case "RAINBOW" -> PRISM;
            default -> null;
        };
    }

    public static void clear() {
        VISUALS.clear();
    }

    private static String mode(int entityId) {
        Visual v = VISUALS.get(entityId);
        if (v == null) return "";
        if (System.currentTimeMillis() >= v.until()) {
            VISUALS.remove(entityId);
            return "";
        }
        return v.mode();
    }

    /** Returns the active elixir mode string for a player UUID (used by TripVoicechatPlugin DSP!). */
    public static String modeFor(UUID uuid) {
        if (uuid == null) return "";
        long now = System.currentTimeMillis();
        for (var it = VISUALS.entrySet().iterator(); it.hasNext(); ) {
            Visual v = it.next().getValue();
            if (now >= v.until()) {
                it.remove();
                continue;
            }
            if (uuid.equals(v.uuid())) return v.mode();
        }
        return "";
    }

    public static float scale(int entityId) {
        Visual v = VISUALS.get(entityId);
        if (v == null) return 1.0f;
        long now = System.currentTimeMillis();
        if (now >= v.until()) {
            VISUALS.remove(entityId);
            return 1.0f;
        }
        double t = (now - v.start()) / 1000.0;
        float target = switch (v.mode()) {
            case "SOS", "GIANT" -> 1.92f;
            case "CHUPS" -> 0.48f;
            case "FETA" -> 0.64f + 0.08f * (float) Math.sin(t * 14.0);
            case "TINY" -> 0.55f;
            case "KOLA" -> 1.00f + 0.22f * (float) Math.sin(t * 5.2);
            case "GIRION" -> 1.05f + 0.36f * (float) Math.sin(t * 2.8);
            case "SBP" -> 1.14f + 0.06f * (float) Math.sin(t * 8.0);
            case "BORSHEVIK" -> 1.28f;
            case "ASHVEIL", "ASH" -> 1.52f;
            case "SOULFIRE", "SOUL" -> 1.24f;
            case "VOIDTEAR", "VOID" -> 0.66f;
            case "DRUN" -> 0.92f + 0.24f * (float) Math.cos(t * 3.5);
            case "ZHUZEVO" -> 0.85f + 0.30f * (float) Math.sin(t * 4.6);
            default -> 1.0f;
        };
        return 1.0f + (target - 1.0f) * strength(v, now);
    }

    private static float strength(Visual v, long now) {
        long dur = Math.max(1L, v.until() - v.start());
        long edge = Math.min(900L, Math.max(120L, dur / 4L));
        double in = Math.clamp((now - v.start()) / (double) edge, 0.0, 1.0);
        double out = Math.clamp((v.until() - now) / (double) edge, 0.0, 1.0);
        double u = Math.min(in, out);
        return (float) (u * u * (3.0 - 2.0 * u));
    }

    public static Identifier texture(int entityId) {
        return switch (mode(entityId)) {
            case "RAINBOW", "DRUN", "CHUPS", "SBP" -> RAINBOW;
            case "SOUL", "SOULFIRE" -> SOUL;
            case "VOID", "VOIDTEAR" -> VOID;
            case "ASH", "ASHVEIL" -> ASH;
            default -> null;
        };
    }

    public static int tint(int entityId) {
        String m = mode(entityId);
        if (m.isEmpty()) return 0;
        long now = System.currentTimeMillis();
        double t = now * 0.004;
        return switch (m) {
            case "RAINBOW", "DRUN", "CHUPS" -> rainbowArgb(t);
            case "FETA" -> argb(190, 245, 255);
            case "KOLA" -> argb(255, 165, 115);
            case "GIRION" -> argb(130, 255, 145);
            case "SBP" -> argb(255, 224, 95);
            case "SOS", "GIANT" -> argb(255, 128, 102);
            case "BORSHEVIK" -> argb(122, 232, 118);
            case "ASH", "ASHVEIL" -> argb(255, 152, 92);
            case "SOUL", "SOULFIRE" -> argb(115, 238, 255);
            case "VOID", "VOIDTEAR" -> argb(168, 92, 255);
            case "ZHUZEVO" -> argb(164, 178, 72);
            default -> 0;
        };
    }

    private static int rainbowArgb(double t) {
        int r = (int) (145 + 105 * Math.sin(t));
        int g = (int) (145 + 105 * Math.sin(t + 2.094));
        int b = (int) (145 + 105 * Math.sin(t + 4.189));
        return argb(r, g, b);
    }

    private static int argb(int r, int g, int b) {
        return 0xFF000000 | (Math.clamp(r, 0, 255) << 16) | (Math.clamp(g, 0, 255) << 8) | Math.clamp(b, 0, 255);
    }

    public static float pitchFor(UUID uuid) {
        return switch (modeFor(uuid)) {
            case "FETA", "TINY" -> 1.56f;
            case "KOLA" -> 1.24f;
            case "GIRION" -> 0.90f;
            case "SBP" -> 1.15f;
            case "SOS", "GIANT" -> 0.58f;
            case "DRUN", "RAINBOW" -> 1.08f + 0.36f * (float) Math.sin(System.currentTimeMillis() * 0.0028);
            case "CHUPS" -> 1.28f;
            case "BORSHEVIK" -> 0.96f;
            case "ASHVEIL", "ASH" -> 0.72f;
            case "SOULFIRE", "SOUL" -> 1.18f;
            case "VOIDTEAR", "VOID" -> 0.86f;
            case "ZHUZEVO" -> 0.76f;
            default -> 1.0f;
        };
    }
}
