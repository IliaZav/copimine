package me.copimine.client.moderation;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import me.copimine.fabric.moderation.GriefBlueprintWire.BlueprintFrame;
import me.copimine.fabric.moderation.GriefBlueprintWire.Checkpoint;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * R128 Interactive 3D Grief Zone Timeline & Rollback Control Screen.
 * Lets admins pick auto-detected grief burst point, scrub manual timestamps,
 * filter by culprit/mode, toggle the Litematica 3D ghost overlay, rollback or undo.
 */
public final class GriefZoneScreen extends Screen {
    private static final int W = 380, H = 256;
    private static final int BG = 0xff14191c, HEADER = 0xff1c2429, CARD = 0xff1b2226, BORDER = 0xff32414a;
    private static final int TEXT = 0xffeef6f2, MUTED = 0xff8ea39e, CYAN = 0xff45e0d0, GREEN = 0xff4be89a, GOLD = 0xfff5cb69, RED = 0xffff707a;
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss").withZone(ZoneId.systemDefault());

    private BlueprintFrame frame;
    private int x, y;
    private int cpOffset;
    private boolean rollbackArmed;

    public GriefZoneScreen(BlueprintFrame initial) {
        super(Component.literal("CopiMine · Антигриф-чертёж (3D)"));
        this.frame = initial == null ? BlueprintFrame.clear() : initial;
    }

    public void updateFrame(BlueprintFrame updated) {
        this.frame = updated == null ? BlueprintFrame.clear() : updated;
        this.rollbackArmed = false;
        if (cpOffset >= Math.max(1, this.frame.checkpoints().size())) cpOffset = 0;
        rebuildWidgets();
    }

    private String fit(String s, int maxW) {
        if (s == null) return "";
        return font.width(s) <= maxW ? s : font.plainSubstrByWidth(s, Math.max(1, maxW - font.width("…"))) + "…";
    }

    private Button btn(int rx, int ry, int w, int h, String label, int accent, Runnable run) {
        return addRenderableWidget(new FlatBtn(x + rx, y + ry, w, h, label, accent, run));
    }

    private final class FlatBtn extends Button {
        private final int accent;
        FlatBtn(int bx, int by, int bw, int bh, String label, int accent, Runnable run) {
            super(bx, by, bw, bh, Component.literal(label), b -> run.run(), DEFAULT_NARRATION);
            this.accent = accent;
        }
        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            int l = getX(), t = getY(), r = l + getWidth(), b = t + getHeight();
            boolean hot = active && (isHovered() || isFocused());
            int edge = hot ? accent : active ? BORDER : 0xff262f35;
            int fill = hot ? 0xff25333a : active ? 0xff1c2429 : 0xff161b1e;
            g.fill(l, t, r, b, edge);
            g.fill(l + 1, t + 1, r - 1, b - 1, fill);
            String txt = fit(getMessage().getString(), getWidth() - 8);
            g.text(font, txt, l + (getWidth() - font.width(txt)) / 2, t + (getHeight() - 8) / 2, active ? TEXT : MUTED);
        }
    }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = (height - H) / 2;

        btn(W - 26, 8, 18, 18, "×", RED, this::onClose);

        // Quick time nudge row
        long baseTime = frame.targetTimeMs() > 0 ? frame.targetTimeMs() : System.currentTimeMillis();
        btn(12, 72, 92, 18, "Авто (до всплеска)", GOLD, () -> GriefSchematicRenderer.sendAction("AUTO_SPIKE", 0L, ""));
        btn(108, 72, 36, 18, "-1ч", CYAN, () -> GriefSchematicRenderer.sendAction("SET_TIME", Math.max(0L, baseTime - 3_600_000L), ""));
        btn(147, 72, 38, 18, "-15м", CYAN, () -> GriefSchematicRenderer.sendAction("SET_TIME", Math.max(0L, baseTime - 900_000L), ""));
        btn(188, 72, 36, 18, "-5м", CYAN, () -> GriefSchematicRenderer.sendAction("SET_TIME", Math.max(0L, baseTime - 300_000L), ""));
        btn(227, 72, 36, 18, "-1м", CYAN, () -> GriefSchematicRenderer.sendAction("SET_TIME", Math.max(0L, baseTime - 60_000L), ""));
        btn(266, 72, 36, 18, "+1м", CYAN, () -> GriefSchematicRenderer.sendAction("SET_TIME", baseTime + 60_000L, ""));
        btn(305, 72, 36, 18, "+5м", CYAN, () -> GriefSchematicRenderer.sendAction("SET_TIME", baseTime + 300_000L, ""));
        btn(344, 72, 24, 18, "↻", CYAN, () -> GriefSchematicRenderer.sendAction("REFRESH", 0L, ""));

        // Filter row: Actor cycle + Mode cycle + 3D Ghost toggle
        String actorLbl = frame.actorFilter().isEmpty() ? "Игрок: Все" : "Игрок: " + frame.actorFilter();
        btn(12, 94, 126, 18, actorLbl, CYAN, () -> {
            List<String> actors = frame.actors();
            if (actors.isEmpty()) return;
            String cur = frame.actorFilter();
            int idx = cur.isEmpty() ? -1 : actors.indexOf(cur);
            String next = (idx + 1 >= actors.size()) ? "" : actors.get(idx + 1);
            GriefSchematicRenderer.sendAction("SET_ACTOR", 0L, next);
        }).active = !frame.actors().isEmpty();

        String modeLbl = switch (frame.mode()) {
            case "DAMAGE" -> "Режим: Сломанное";
            case "HAZARDS" -> "Режим: Лава/Лишнее";
            default -> "Режим: Всё";
        };
        btn(142, 94, 122, 18, modeLbl, CYAN, () -> {
            String next = switch (frame.mode()) {
                case "ALL" -> "DAMAGE";
                case "DAMAGE" -> "HAZARDS";
                default -> "ALL";
            };
            GriefSchematicRenderer.sendAction("SET_MODE", 0L, next);
        });

        btn(268, 94, 100, 18, GriefSchematicRenderer.isRenderEnabled() ? "Чертёж+HUD: ВКЛ" : "Чертёж+HUD: ВЫКЛ", GREEN, () -> {
            GriefSchematicRenderer.toggleRender();
            rebuildWidgets();
        });

        // Detected timeline checkpoints list (4 visible rows)
        List<Checkpoint> cps = frame.checkpoints();
        int visibleRows = 4;
        for (int i = 0; i < visibleRows; i++) {
            int idx = cpOffset + i;
            if (idx >= cps.size()) break;
            Checkpoint cp = cps.get(idx);
            boolean activeCp = Math.abs(frame.targetTimeMs() - cp.timeMs()) <= 2000L;
            String tag = (cp.autoSpike() ? "★ " : "") + TS_FMT.format(Instant.ofEpochMilli(cp.timeMs()))
                + "  •  " + cp.blockCount() + " бл.  •  " + cp.actors() + (cp.label().isEmpty() ? "" : " (" + cp.label() + ")");
            btn(12, 126 + i * 20, W - 24, 18, (activeCp ? "▶ " : "") + tag,
                cp.autoSpike() ? GOLD : activeCp ? GREEN : CYAN,
                () -> GriefSchematicRenderer.sendAction("SET_TIME", cp.timeMs(), ""));
        }

        if (cps.size() > visibleRows) {
            btn(W - 60, 114, 22, 11, "▲", CYAN, () -> { cpOffset = Math.max(0, cpOffset - 1); rebuildWidgets(); }).active = cpOffset > 0;
            btn(W - 34, 114, 22, 11, "▼", CYAN, () -> { cpOffset = Math.min(cps.size() - visibleRows, cpOffset + 1); rebuildWidgets(); }).active = cpOffset + visibleRows < cps.size();
        }

        // Bottom actions row
        Button rb = btn(12, 212, 174, 20,
            rollbackArmed ? "Подтвердить откат (" + frame.totalAffected() + " бл.)" : "Откатить зону до выбранного времени",
            rollbackArmed ? GOLD : GREEN,
            () -> {
                if (!rollbackArmed) {
                    rollbackArmed = true;
                    rebuildWidgets();
                } else {
                    rollbackArmed = false;
                    GriefSchematicRenderer.sendAction("ROLLBACK", frame.targetTimeMs(), "");
                }
            });
        rb.active = frame.hasPos1() && frame.hasPos2() && frame.totalAffected() > 0;

        btn(192, 212, 92, 20, "Отменить (Undo)", GOLD, () -> GriefSchematicRenderer.sendAction("UNDO", 0L, ""))
            .active = frame.canUndo();

        btn(290, 212, 78, 20, "Снять зону", RED, () -> {
            GriefSchematicRenderer.sendAction("CLEAR", 0L, "");
            onClose();
        });
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(x - 2, y - 2, x + W + 2, y + H + 2, 0xb0000000);
        g.fill(x, y, x + W, y + H, BORDER);
        g.fill(x + 1, y + 1, x + W - 1, y + H - 1, BG);
        g.fill(x + 1, y + 1, x + W - 1, y + 32, HEADER);
        g.fill(x + 12, y + 31, x + 96, y + 32, CYAN);

        g.text(font, "Антигриф · 3D Чертёж области", x + 12, y + 8, TEXT);
        String zoneStr = (frame.hasPos1() && frame.hasPos2())
            ? "Зона [" + Math.min(frame.pos1().getX(), frame.pos2().getX()) + ".." + Math.max(frame.pos1().getX(), frame.pos2().getX())
                + ", " + Math.min(frame.pos1().getY(), frame.pos2().getY()) + ".." + Math.max(frame.pos1().getY(), frame.pos2().getY())
                + ", " + Math.min(frame.pos1().getZ(), frame.pos2().getZ()) + ".." + Math.max(frame.pos1().getZ(), frame.pos2().getZ()) + "]"
            : "Выделите 2 точки жезлом (ЛКМ / ПКМ) или /cmgrief pos1, pos2";
        g.text(font, fit(zoneStr, W - 44), x + 12, y + 20, MUTED);

        // Summary box (y+36..y+67)
        g.fill(x + 12, y + 36, x + W - 12, y + 67, BORDER);
        g.fill(x + 13, y + 37, x + W - 13, y + 66, CARD);
        String timeStr = frame.targetTimeMs() > 0 ? TS_FMT.format(Instant.ofEpochMilli(frame.targetTimeMs())) : "—";
        String counts = "Точка отката: " + timeStr
            + "   •   ↑ Вернуть: " + frame.restoreCount()
            + "   ↓ Убрать: " + frame.removeCount()
            + "   ★ Лут/NBT: " + frame.containerCount();
        g.text(font, fit(counts, W - 36), x + 18, y + 42, GREEN);
        String spike = frame.autoSpikeSummary().isEmpty()
            ? "Автодетектор: всплесков разрушений в зоне не найдено."
            : frame.autoSpikeSummary();
        g.text(font, fit(spike, W - 36), x + 18, y + 54, GOLD);

        g.text(font, "Найденные моменты разрушений в зоне (кликни, чтобы сдвинуть чертёж):", x + 12, y + 115, MUTED);
        if (frame.checkpoints().isEmpty()) {
            g.fill(x + 12, y + 126, x + W - 12, y + 204, CARD);
            g.text(font, "Событий грифа внутри выделенной области пока нет.", x + 22, y + 158, MUTED);
        }

        // Footer legend
        g.text(font, "Цвета в мире:  ■ Зелёный = вернуть   ■ Красный = убрать   ■ Золотой = сундук с лутом", x + 12, y + 240, MUTED);
        super.extractRenderState(g);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
