package me.copimine.client;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import me.copimine.fabric.platform.TabStatusWire;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * Custom CopiMine TAB overlay matching the exact brand layout:
 *  - Dark translucent centered plate with crisp double-line horizontal dividers
 *  - Pixel-art silver/steel 3D COPIMINE logo banner at top
 *  - Band 2: "Президент: <name|не выбран>" (orange value) & "Онлайн: N игроков | Админов: M"
 *  - Band 3: Player list rows with "<Name>  Ping: <ms>" + 5 green signal bars
 *  - Band 4: "TPS: <val> | MSPT: <val> | Ping: <myPing> ms" + bottom rule
 */
public final class CustomTabOverlay {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static final Identifier LOGO_TEX =
        Identifier.fromNamespaceAndPath("copimine", "textures/gui/tab/copimine_logo.png");

    private static final int BG_COLOR = 0xAA10130E;
    private static final int DIVIDER_TOP = 0xFF666B63;
    private static final int DIVIDER_SHADOW = 0xFF1D211B;
    private static final int LABEL_COLOR = 0xFFAEB5AC;
    private static final int PIPE_COLOR = 0xFF6A7068;
    private static final int VALUE_COLOR = 0xFFFFFFFF;
    private static final int PRESIDENT_COLOR = 0xFFFF9800;
    private static final int PING_TEXT_COLOR = 0xFFD4DAD2;
    private static final int BAR_LIT = 0xFF20E038;
    private static final int BAR_UNLIT = 0xFF2C332B;
    private static final int[] BAR_HEIGHTS = {2, 3, 5, 7, 9};
    private static final Component ELLIPSIS = Component.literal("\u2026");

    private static volatile TabStatusWire.TabStatus serverStatus;

    private CustomTabOverlay() {}

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> serverStatus = null);
        ClientPlayNetworking.registerGlobalReceiver(TabStatusWire.TabStatus.ID, (payload, ctx) ->
            serverStatus = payload);
    }

    public static boolean hasServerStatus() {
        return serverStatus != null;
    }

    public static void render(PlayerTabOverlay overlay, GuiGraphicsExtractor g, int screenWidth, List<PlayerInfo> players) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        TabStatusWire.TabStatus st = serverStatus;

        String president = (st != null && st.president() != null && !st.president().isBlank())
            ? st.president()
            : "не выбран";
        int onlineCount = st != null ? Math.max(st.onlinePlayers(), players.size()) : players.size();
        int adminCount = st != null ? Math.max(0, st.onlineAdmins()) : 0;
        float tpsVal = st != null ? st.tps() : 20.0f;
        float msptVal = st != null ? st.mspt() : 0.0f;
        int selfPing = resolveSelfPing(mc, players);

        String onlineWord = pluralPlayers(onlineCount);
        String tpsStr = Math.abs(tpsVal - Math.round(tpsVal)) < 0.05f
            ? String.valueOf(Math.round(tpsVal))
            : String.format(Locale.ROOT, "%.1f", tpsVal);
        String msptStr = String.format(Locale.ROOT, "%.2f", msptVal);

        Component presLine = Component.empty()
            .append(Component.literal("Президент: ").withColor(LABEL_COLOR))
            .append(Component.literal(president).withColor(PRESIDENT_COLOR));
        Component statsLine = Component.empty()
            .append(Component.literal("Онлайн: ").withColor(LABEL_COLOR))
            .append(Component.literal(String.valueOf(onlineCount)).withColor(VALUE_COLOR))
            .append(Component.literal(" " + onlineWord + " ").withColor(LABEL_COLOR))
            .append(Component.literal("| ").withColor(PIPE_COLOR))
            .append(Component.literal("Админов: ").withColor(LABEL_COLOR))
            .append(Component.literal(String.valueOf(adminCount)).withColor(VALUE_COLOR));
        Component footerLine = Component.empty()
            .append(Component.literal("TPS: ").withColor(LABEL_COLOR))
            .append(Component.literal(tpsStr).withColor(VALUE_COLOR))
            .append(Component.literal(" | ").withColor(PIPE_COLOR))
            .append(Component.literal("MSPT: ").withColor(LABEL_COLOR))
            .append(Component.literal(msptStr).withColor(VALUE_COLOR))
            .append(Component.literal(" | ").withColor(PIPE_COLOR))
            .append(Component.literal("Ping: ").withColor(LABEL_COLOR))
            .append(Component.literal(selfPing + " ms").withColor(VALUE_COLOR));

        int logoW = 152;
        int logoH = 31;
        int screenHeight = g.guiHeight();
        int maxRowsPerCol = Math.max(4, Math.min(16, (screenHeight - 132) / 13));
        int cols = players.isEmpty() ? 1 : Math.min(4, Math.max(1, (players.size() + maxRowsPerCol - 1) / maxRowsPerCol));
        int rowsPerCol = players.isEmpty() ? 0 : (players.size() + cols - 1) / cols;
        int visibleCount = Math.min(players.size(), cols * maxRowsPerCol);

        int maxColWidth = 0;
        for (int i = 0; i < visibleCount; i++) {
            PlayerInfo info = players.get(i);
            Component name = overlay.getNameForDisplay(info);
            String pingLbl = "Ping: " + Math.max(0, info.getLatency());
            int w = Math.min(150, font.width(name)) + 6 + font.width(pingLbl) + 3 + 14;
            if (w > maxColWidth) maxColWidth = w;
        }
        int colGap = 16;
        int playersBlockW = cols == 1 ? maxColWidth : cols * maxColWidth + (cols - 1) * colGap;
        int minContentW = Math.max(logoW + 16, Math.max(font.width(presLine), Math.max(font.width(statsLine), font.width(footerLine))));
        int contentW = Math.max(minContentW, playersBlockW);
        int panelW = Math.min(screenWidth - 12, contentW + 24);
        int left = (screenWidth - panelW) / 2;
        int right = left + panelW;
        int centerX = left + panelW / 2;

        int topPad = 12;
        int logoBandH = logoH + 10;
        int infoBandH = 29;
        int playersBandH = Math.max(28, rowsPerCol * 13 + 16);
        int footerBandH = 19;
        int bottomPad = 6;
        int totalH = topPad + logoBandH + 2 + infoBandH + 2 + playersBandH + 2 + footerBandH + 2 + bottomPad;
        int top = 8;

        // Main dark translucent panel
        g.fill(left, top, right, top + totalH, BG_COLOR);

        int y = top + topPad;
        // 1. Silver 3D pixel-art COPIMINE logo
        int logoX = centerX - logoW / 2;
        g.blit(GuiPipeline.TEXTURED, LOGO_TEX, logoX, y, 0.0f, 0.0f, logoW, logoH, logoW, logoH);
        y += logoBandH;

        drawDivider(g, left, right, y);
        y += 2;

        // 2. President & Online/Admins band
        g.centeredText(font, presLine, centerX, y + 4, VALUE_COLOR);
        g.centeredText(font, statsLine, centerX, y + 15, VALUE_COLOR);
        y += infoBandH;

        drawDivider(g, left, right, y);
        y += 2;

        // 3. Player rows with centered Name + Ping + 5 green signal bars
        int playersTop = y + (playersBandH - Math.max(1, rowsPerCol) * 13) / 2;
        if (cols == 1) {
            for (int i = 0; i < visibleCount; i++) {
                drawPlayerRow(overlay, g, font, players.get(i), left + 12, panelW - 24, playersTop + i * 13);
            }
        } else {
            int colW = Math.max(80, (panelW - 24 - (cols - 1) * colGap) / cols);
            for (int i = 0; i < visibleCount; i++) {
                int c = i / rowsPerCol;
                int r = i % rowsPerCol;
                int colLeft = left + 12 + c * (colW + colGap);
                drawPlayerRow(overlay, g, font, players.get(i), colLeft, colW, playersTop + r * 13);
            }
        }
        y += playersBandH;

        drawDivider(g, left, right, y);
        y += 2;

        // 4. Footer band: TPS | MSPT | Ping
        g.centeredText(font, footerLine, centerX, y + 6, VALUE_COLOR);
        y += footerBandH;

        drawDivider(g, left, right, y);
    }

    private static void drawDivider(GuiGraphicsExtractor g, int left, int right, int y) {
        g.fill(left, y, right, y + 1, DIVIDER_TOP);
        g.fill(left, y + 1, right, y + 2, DIVIDER_SHADOW);
    }

    private static void drawPlayerRow(PlayerTabOverlay overlay, GuiGraphicsExtractor g, Font font,
                                      PlayerInfo info, int cellLeft, int cellWidth, int y) {
        int latency = Math.max(0, info.getLatency());
        Component pingComp = Component.empty()
            .append(Component.literal("Ping: ").withColor(LABEL_COLOR))
            .append(Component.literal(String.valueOf(latency)).withColor(PING_TEXT_COLOR));
        int pingW = font.width(pingComp);
        int nameBudget = Math.max(24, cellWidth - pingW - 6 - 3 - 14);
        Component rawName = overlay.getNameForDisplay(info);
        FormattedCharSequence nameSeq = clipName(font, rawName, nameBudget);
        int nameW = font.width(nameSeq);
        int rowW = nameW + 6 + pingW + 3 + 14;
        int x = cellLeft + Math.max(0, (cellWidth - rowW) / 2);

        g.text(font, nameSeq, x, y + 2, VALUE_COLOR);
        int pingX = x + nameW + 6;
        g.text(font, pingComp, pingX, y + 2, VALUE_COLOR);
        drawPingBars(g, pingX + pingW + 3, y + 10, pingBars(info.getLatency()));
    }

    private static void drawPingBars(GuiGraphicsExtractor g, int left, int bottom, int lit) {
        for (int i = 0; i < BAR_HEIGHTS.length; i++) {
            int h = BAR_HEIGHTS[i];
            int color = i < lit ? BAR_LIT : BAR_UNLIT;
            int bx = left + i * 3;
            g.fill(bx, bottom - h, bx + 2, bottom, color);
        }
    }

    private static int pingBars(int latencyMs) {
        if (latencyMs < 0) return 0;
        if (latencyMs < 150) return 5;
        if (latencyMs < 300) return 4;
        if (latencyMs < 600) return 3;
        if (latencyMs < 1000) return 2;
        return 1;
    }

    private static int resolveSelfPing(Minecraft mc, List<PlayerInfo> players) {
        if (mc.player != null) {
            UUID myId = mc.player.getUUID();
            for (PlayerInfo p : players) {
                if (myId.equals(p.getProfile().id())) {
                    return Math.max(0, p.getLatency());
                }
            }
        }
        return 0;
    }

    private static String pluralPlayers(int n) {
        int m100 = Math.abs(n) % 100;
        int m10 = m100 % 10;
        if (m100 >= 11 && m100 <= 14) return "игроков";
        if (m10 == 1) return "игрок";
        if (m10 >= 2 && m10 <= 4) return "игрока";
        return "игроков";
    }

    private static FormattedCharSequence clipName(Font font, Component name, int budget) {
        if (font.width(name) <= budget) {
            return name.getVisualOrderText();
        }
        int ellW = font.width(ELLIPSIS);
        int keep = Math.max(1, budget - ellW);
        FormattedText head = font.substrByWidth(name, keep);
        FormattedCharSequence headSeq = net.minecraft.locale.Language.getInstance().getVisualOrder(head);
        return FormattedCharSequence.composite(headSeq, ELLIPSIS.getVisualOrderText());
    }
}
