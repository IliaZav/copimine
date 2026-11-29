package me.copimine.client;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Compact client-only health bar for the End Rift Guardian.
 *
 * <p>The primary bar is deliberately one vanilla anchor/width class: 220x24
 * pixels with the real supplied head, the Guardian's Russian name, the exact
 * authoritative HP readout, one segmented health strip, five phase ticks and
 * the Phase 6 shield pips. The old 360x140 ornamental panel was rejected by the
 * 2026-11-29 owner directive; nothing here blinks or pulses while idle.</p>
 *
 * <p>The server remains authoritative for health, phase and the shield ledger.
 * This class only renders a bounded snapshot received through the optional
 * bridge, so a missing client mod falls back to the ordinary Bukkit BossBar
 * unchanged. Animation happens only on real events: a short trailing chip when
 * true HP drops and one restrained sweep when the authoritative phase changes.</p>
 */
public final class EndRiftBossBarHud {
    private static final Identifier FRAME = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/gui/end_rift_guardian_compact_frame.png");
    private static final Identifier PORTRAIT = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/gui/end_rift_guardian_head_portrait.png");
    private static final Identifier PORTRAIT_AURA = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/gui/end_rift_guardian_portrait_aura.png");
    private static final Identifier STATE_GLYPHS = Identifier.fromNamespaceAndPath(
            "copimineclient", "textures/gui/end_rift_guardian_state_glyphs.png");

    // Compact geometry, pinned by tests: 220x24 stays inside the owner's
    // 210-230 x 22-26 allowance and the vanilla HUD anchor class.
    private static final int WIDTH = 220;
    private static final int HEIGHT = 24;
    private static final int SOURCE_WIDTH = 220;
    private static final int SOURCE_HEIGHT = 24;
    private static final int PORTRAIT_X = 2;
    private static final int PORTRAIT_Y = 2;
    private static final int PORTRAIT_SIZE = 20;
    private static final int TITLE_Y = 1;
    private static final int STATUS_Y = 15;
    private static final int INNER_LEFT = 26;
    private static final int INNER_RIGHT = 218;
    private static final int INNER_TOP = 11;
    private static final int INNER_BOTTOM = 15;
    private static final int NAME_X = 37;
    private static final int GLYPH_X = 26;
    private static final int GLYPH_SIZE = 9;
    private static final int SEGMENT_COUNT = 10;
    private static final int MAX_SHIELD_PIPS = 8;
    private static final int SHIELD_PIP_STEP = 6;

    /** Health thresholds for the five transitions between six boss phases. */
    private static final float[] PHASE_MARKERS = {0.20F, 0.30F, 0.45F, 0.60F, 0.80F};
    /** Pre-built text nodes: render() runs every frame and must not allocate. */
    private static final Component TITLE_COMPONENT = Component.literal("СТРАЖ РАЗЛОМА");
    private static final String[] SHORT_PHASE_LABELS =
            {"ПРОБУЖДЕНИЕ", "ОХОТА", "РАЗЛОМ", "ПЕРЕГРУЗКА", "ЯРОСТЬ", "ПЕЧАТЬ"};
    private static final Component[] PHASE_COMPONENTS =
            new Component[SHORT_PHASE_LABELS.length];
    private static final Component CAST_COMBAT = Component.literal(castLabel(""));
    private static final Component CAST_CHANNEL = Component.literal(castLabel("TELEGRAPHING"));
    private static final Component CAST_ATTACK = Component.literal(castLabel("EXECUTING"));
    private static final Component CAST_RECOVERY = Component.literal(castLabel("RECOVERY"));

    static {
        for (int i = 0; i < PHASE_COMPONENTS.length; i++) {
            PHASE_COMPONENTS[i] = Component.literal(
                    SHORT_PHASE_LABELS[Math.min(i, SHORT_PHASE_LABELS.length - 1)]);
        }
        if (PHASE_MARKERS.length != 5) {
            throw new IllegalStateException("End Rift phase markers must be five");
        }
    }

    /** Envelope of the trailing damage chip, in milliseconds. */
    private static final long DAMAGE_CHIP_MILLIS = 700L;
    /** One restrained sweep when the server accepts a new phase. */
    private static final long PHASE_SWEEP_MILLIS = 700L;

    private static String trackedBossIdentity = "";
    private static float lastProgress = Float.NaN;
    private static long lastProgressChangeMillis;
    private static float trailingProgress = Float.NaN;
    private static String lastPhaseId = "";
    private static long phaseChangedAtMillis;
    /** Cached health label; rebuilt only when the rounded server values change. */
    private static long cachedHealthKey = Long.MIN_VALUE;
    private static String cachedHealthText = "";
    private static Component cachedHealthComponent = CAST_COMBAT;
    /** Cached bar identity string; the instance and UUID only change on respawn. */
    private static String cachedTrackKey = "";
    private static String cachedInstanceId;
    private static String cachedBossUuid;

    private EndRiftBossBarHud() {
    }

    /** Wall clock independent of the world tick, so the HUD never drifts on pause. */
    private static long nowMillis() {
        return System.currentTimeMillis();
    }

    /**
     * Remember the previous health so a drop can be shown as a fading chip.
     *
     * <p>A boss bar that only ever shows the current value gives the party no
     * feedback that their burst connected. The chip is the difference between
     * the last drawn value and the current one, and it decays on its own
     * clock; it is presentation only and never feeds back into the server
     * authority.</p>
     */
    static void trackProgress(String identity, float progress) {
        if (!java.util.Objects.equals(trackedBossIdentity, identity)) {
            resetTrackingForTest();
            trackedBossIdentity = identity;
        }
        trackProgress(progress);
    }

    private static void trackProgress(float progress) {
        long now = nowMillis();
        if (Float.isNaN(lastProgress)) {
            lastProgress = progress;
            trailingProgress = progress;
            lastProgressChangeMillis = now;
            return;
        }
        if (progress < lastProgress - 0.0005F) {
            // The chip spans the whole burst: once a drop starts, the trailing
            // value is pinned to the highest health seen since the chip began,
            // so a second hit does not shrink the visible lost slice.
            trailingProgress = Float.isNaN(trailingProgress)
                    ? lastProgress : Math.max(trailingProgress, lastProgress);
            lastProgressChangeMillis = now;
        }
        lastProgress = progress;
        if (now - lastProgressChangeMillis > DAMAGE_CHIP_MILLIS) {
            trailingProgress = progress;
        }
    }

    /**
     * Draws the compact Guardian bar in the vanilla boss-bar slot.
     *
     * @param context GUI graphics
     * @param barX    the vanilla slot x the overlay assigned to this bar
     * @param barY    the vanilla slot y the overlay assigned to this bar
     */
    public static void render(GuiGraphicsExtractor context, int barX, int barY) {
        if (context == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null || client.gui.screen() != null) {
            return;
        }
        EndEventClientState.BossBarState state = ClientBridgeProtocol.endBossBar();
        if (state == null || !ClientBridgeProtocol.endEventState().hasActiveBossBar()) {
            return;
        }

        // Stay inside the vanilla slot: centre on the screen and keep the
        // overlay-assigned row so other boss bars still stack in order.
        int x = Math.max(0, (context.guiWidth() - WIDTH) / 2);
        if (barX > 0 && context.guiWidth() >= WIDTH + 8) {
            x = Math.max(0, Math.min(context.guiWidth() - WIDTH,
                    barX + 91 - WIDTH / 2));
        }
        int y = Math.max(0, barY);
        int phaseColor = phaseColor(state.phaseId());
        float progress = clampProgress(state.progress());
        int phase = phaseIndex(state.phaseId());
        boolean reduced = reducedMotion();
        long now = nowMillis();

        // Authored obsidian-metal frame; the health recess inside it is
        // transparent so the authoritative fill is always visible.
        context.blit(RenderPipelines.GUI_TEXTURED, FRAME, x, y,
                0F, 0F, WIDTH, HEIGHT,
                SOURCE_WIDTH, SOURCE_HEIGHT, SOURCE_WIDTH, SOURCE_HEIGHT);

        trackProgress(trackKey(state.instanceId(), state.bossUuid()), progress);
        String currentPhaseId = state.phaseId() == null ? "" : state.phaseId();
        if (!currentPhaseId.equals(lastPhaseId)) {
            // Trigger once per accepted server phase change. A late join starts
            // in the correct state with no replay of an old fanfare.
            if (!lastPhaseId.isEmpty()) {
                phaseChangedAtMillis = now;
            }
            lastPhaseId = currentPhaseId;
        }

        int trackWidth = INNER_RIGHT - INNER_LEFT;
        int filled = Math.round(trackWidth * progress);
        context.fill(x + INNER_LEFT, y + INNER_TOP,
                x + INNER_RIGHT, y + INNER_BOTTOM, 0xFF171526);
        // Fading chip over the health the boss just lost: the party sees its
        // damage register even when the bar is already past a phase marker.
        int chipFilled = Math.round(trackWidth * trailingProgress);
        if (chipFilled > filled) {
            long age = nowMillis() - lastProgressChangeMillis;
            float fade = 1.0F - Math.min(1.0F, age / (float) DAMAGE_CHIP_MILLIS);
            if (fade > 0.0F) {
                int alpha = (int) (fade * 140.0F) & 0xFF;
                context.fill(x + INNER_LEFT + filled, y + INNER_TOP,
                        x + INNER_LEFT + chipFilled, y + INNER_BOTTOM,
                        (alpha << 24) | 0x00FF6B7A);
            }
        }
        if (filled > 0) {
            drawSegmentedFill(context, x, y, filled, phaseColor);
            // A single bright top edge is enough to read the fill against the
            // dark obsidian; it never pulses while idle.
            context.fill(x + INNER_LEFT, y + INNER_TOP,
                    x + INNER_LEFT + filled, y + INNER_TOP + 1, brighten(phaseColor));
        }
        for (int notch = 1; notch < SEGMENT_COUNT; notch++) {
            int notchX = x + INNER_LEFT + Math.round(trackWidth * notch / (float) SEGMENT_COUNT);
            context.fill(notchX, y + INNER_TOP, notchX + 1, y + INNER_BOTTOM, 0xA0080914);
        }
        for (float marker : PHASE_MARKERS) {
            int markerX = x + INNER_LEFT + Math.round(trackWidth * marker);
            drawPhaseMarker(context, markerX, y, progress <= marker + 0.001F, phaseColor);
        }
        // One-shot sweep, triggered only by an accepted server phase change,
        // never by render-call count. Reduced motion renders no sweep.
        if (!reduced && phaseChangedAtMillis > 0L) {
            long age = now - phaseChangedAtMillis;
            if (age >= 0L && age < PHASE_SWEEP_MILLIS) {
                float t = age / (float) PHASE_SWEEP_MILLIS;
                int sweepX = x + INNER_LEFT + Math.round(trackWidth * t);
                int alpha = Math.max(0, (int) ((1.0F - t) * 130.0F));
                context.fill(sweepX - 1, y + INNER_TOP - 1, sweepX + 2,
                        y + INNER_BOTTOM + 1, (alpha << 24) | (phaseColor & 0x00FFFFFF));
            }
        }

        // Real supplied 37-cube head, exactly as extracted from the model.
        context.blit(RenderPipelines.GUI_TEXTURED, PORTRAIT,
                x + PORTRAIT_X, y + PORTRAIT_Y,
                0F, 0F, PORTRAIT_SIZE, PORTRAIT_SIZE, 128, 128, 128, 128);
        // A phase aura ring surrounds the identity without repainting it.
        context.blit(RenderPipelines.GUI_TEXTURED, PORTRAIT_AURA,
                x + PORTRAIT_X, y + PORTRAIT_Y,
                phase * 64F, 0F, PORTRAIT_SIZE, PORTRAIT_SIZE,
                64, 64, 64 * 6, 64);
        // Silhouette-first phase glyph so the six states stay distinguishable
        // without relying on colour alone.
        context.blit(RenderPipelines.GUI_TEXTURED, STATE_GLYPHS,
                x + GLYPH_X, y + TITLE_Y, phase * 16F, 0F,
                GLYPH_SIZE, GLYPH_SIZE, 16, 16, 96, 16);

        context.text(client.font, TITLE_COMPONENT, x + NAME_X, y + TITLE_Y, 0xFFF6E8FF);
        Component healthLabel = healthComponent(state.health(), state.maxHealth());
        context.text(client.font, healthLabel,
                x + INNER_RIGHT - client.font.width(cachedHealthText),
                y + TITLE_Y, 0xFFE7E8F2);
        context.text(client.font, PHASE_COMPONENTS[phase],
                x + INNER_LEFT, y + STATUS_Y, phaseColor);

        if (phase == 5 && state.shieldTotal() > 0) {
            drawShieldPips(context, x, y, state.shieldLiving(), state.shieldTotal());
        } else {
            Component cast = castComponent(state.castState());
            context.text(client.font, cast,
                    x + INNER_RIGHT - client.font.width(cast.getString()),
                    y + STATUS_Y, 0xFFBEB8D5);
        }
    }

    private static void drawSegmentedFill(GuiGraphicsExtractor context, int x, int y,
                                          int filled, int color) {
        int innerWidth = INNER_RIGHT - INNER_LEFT;
        for (int segment = 0; segment < SEGMENT_COUNT; segment++) {
            // Rounded boundaries distribute the remainder across the ten
            // segments so full health reaches both sides of the recess.
            int segmentLeft = Math.round(innerWidth * segment / (float) SEGMENT_COUNT);
            int segmentRight = Math.round(innerWidth * (segment + 1) / (float) SEGMENT_COUNT);
            int left = x + INNER_LEFT + segmentLeft;
            int right = Math.min(x + INNER_LEFT + filled,
                    x + INNER_LEFT + segmentRight);
            if (right > left) {
                context.fill(left, y + INNER_TOP, right, y + INNER_BOTTOM, color);
            }
        }
    }

    /** Test seam: how many stage pips are filled for a phase id. */
    static int stagePips(String phaseId) {
        return phaseIndex(phaseId) + 1;
    }

    /**
     * Last Seal shield readout: one pip per living defender, hollow for the
     * defenders this generation still requires. The values come from the
     * server's real cocoon ledger, never from a client guess.
     */
    private static void drawShieldPips(GuiGraphicsExtractor context, int x, int y,
                                       int living, int total) {
        int safeTotal = Math.max(0, Math.min(MAX_SHIELD_PIPS, total));
        int safeLiving = Math.max(0, Math.min(safeTotal, living));
        int start = x + INNER_RIGHT - safeTotal * SHIELD_PIP_STEP;
        for (int index = 0; index < safeTotal; index++) {
            int px = start + index * SHIELD_PIP_STEP;
            int py = y + STATUS_Y;
            boolean filled = index < safeLiving;
            int color = filled ? 0xFFF4F0FF : 0x80725F8C;
            context.fill(px + 1, py, px + 4, py + 1, color);
            context.fill(px, py + 1, px + 5, py + 4, color);
            context.fill(px + 1, py + 4, px + 4, py + 5, color);
        }
    }

    private static void drawPhaseMarker(GuiGraphicsExtractor context, int x, int frameY,
                                        boolean active, int color) {
        int markerColor = active ? brighten(color) : 0xFF6D6880;
        context.fill(x, frameY + INNER_TOP - 1, x + 1, frameY + INNER_BOTTOM + 1, markerColor);
    }

    /** Cached health label; formatted once per distinct rounded value. */
    private static Component healthComponent(int health, int maxHealth) {
        int safeMax = Math.max(1, maxHealth);
        int safeHealth = Math.max(0, Math.min(safeMax, health));
        long key = ((long) safeHealth << 32) ^ (safeMax & 0xFFFFFFFFL);
        if (key != cachedHealthKey) {
            cachedHealthKey = key;
            cachedHealthText = formatHealth(safeHealth, safeMax);
            cachedHealthComponent = Component.literal(cachedHealthText);
        }
        return cachedHealthComponent;
    }

    /** Cached bar identity; rebuilt only when the server rotates the instance. */
    private static String trackKey(String instanceId, String bossUuid) {
        if (!java.util.Objects.equals(instanceId, cachedInstanceId)
                || !java.util.Objects.equals(bossUuid, cachedBossUuid)) {
            cachedInstanceId = instanceId;
            cachedBossUuid = bossUuid;
            cachedTrackKey = String.valueOf(instanceId) + ":" + bossUuid;
        }
        return cachedTrackKey;
    }

    private static Component castComponent(String castState) {
        return switch (castState == null ? "" : castState) {
            case "TELEGRAPHING" -> CAST_CHANNEL;
            case "EXECUTING" -> CAST_ATTACK;
            case "RECOVERY" -> CAST_RECOVERY;
            default -> CAST_COMBAT;
        };
    }

    /**
     * Exact current / maximum HP with a thin-space thousands separator and an
     * explicit HP suffix. Rounding is defined: a still-living boss never reads
     * as zero, and the shown value never exceeds the authoritative maximum.
     */
    private static String formatHealth(int health, int maxHealth) {
        int safeMax = Math.max(1, maxHealth);
        int shown = Math.max(0, Math.min(safeMax, health));
        return String.format(Locale.ROOT, "%s / %s HP",
                groupDigits(shown), groupDigits(safeMax));
    }

    private static String groupDigits(int value) {
        String digits = Integer.toString(Math.max(0, value));
        int lead = digits.length() % 3;
        if (lead == 0) {
            lead = 3;
        }
        StringBuilder out = new StringBuilder(digits.length() + digits.length() / 3);
        out.append(digits, 0, lead);
        for (int index = lead; index < digits.length(); index += 3) {
            out.append(' ');
            out.append(digits, index, index + 3);
        }
        return out.toString();
    }

    private static String castLabel(String castState) {
        return switch (castState == null ? "" : castState) {
            case "TELEGRAPHING" -> "КАНАЛИЗАЦИЯ";
            case "EXECUTING" -> "АТАКА";
            case "RECOVERY" -> "ВОССТАНОВЛЕНИЕ";
            default -> "БОЙ";
        };
    }

    private static float clampProgress(double value) {
        return (float) Math.max(0.0D, Math.min(1.0D,
                Double.isFinite(value) ? value : 0.0D));
    }

    private static int phaseColor(String phaseId) {
        return switch (phaseId) {
            case "AWAKENING" -> 0xFF9A62FF;
            case "HUNT" -> 0xFF42C9FF;
            case "RIFT" -> 0xFFF34CDB;
            case "OVERLOAD" -> 0xFFFFC857;
            case "RAGE" -> 0xFFFF4F61;
            case "LAST_SEAL" -> 0xFFF4F4FF;
            default -> 0xFFB56CFF;
        };
    }

    // Test seams: the renderer itself needs a live GuiGraphics context, but the
    // chip arithmetic, geometry and phase thresholds are plain numbers and are
    // the parts that can actually regress unnoticed.
    static void resetTrackingForTest() {
        trackedBossIdentity = "";
        lastProgress = Float.NaN;
        trailingProgress = Float.NaN;
        lastProgressChangeMillis = 0L;
        lastPhaseId = "";
        phaseChangedAtMillis = 0L;
        cachedHealthKey = Long.MIN_VALUE;
        cachedHealthText = "";
        cachedHealthComponent = CAST_COMBAT;
        cachedTrackKey = "";
        cachedInstanceId = null;
        cachedBossUuid = null;
    }

    /** Index into the six-frame phase aura/glyph atlases. */
    static int phaseIndex(String phaseId) {
        return switch (phaseId == null ? "" : phaseId) {
            case "HUNT" -> 1;
            case "RIFT" -> 2;
            case "OVERLOAD" -> 3;
            case "RAGE" -> 4;
            case "LAST_SEAL" -> 5;
            default -> 0;
        };
    }

    private static boolean reducedMotion() {
        ClientConfig config = CopiMineClient.config();
        return config != null && config.reducedMotion();
    }

    static void trackProgressForTest(float progress) {
        trackProgress(progress);
    }

    static float trailingProgressForTest() {
        return trailingProgress;
    }

    static float clampProgressForTest(double value) {
        return clampProgress(value);
    }

    static float[] phaseMarkersForTest() {
        return PHASE_MARKERS.clone();
    }

    static int widthForTest() {
        return WIDTH;
    }

    static int heightForTest() {
        return HEIGHT;
    }

    static String healthTextForTest(int health, int maxHealth) {
        return formatHealth(health, maxHealth);
    }

    private static int brighten(int color) {
        int red = Math.min(255, ((color >> 16) & 0xFF) + 45);
        int green = Math.min(255, ((color >> 8) & 0xFF) + 45);
        int blue = Math.min(255, (color & 0xFF) + 45);
        return (color & 0xFF000000) | red << 16 | green << 8 | blue;
    }
}
