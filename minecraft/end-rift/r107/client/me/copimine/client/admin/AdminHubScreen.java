package me.copimine.client.admin;

import java.util.*;
import me.copimine.fabric.admin.AdminHubWire;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Unified CopiMine R107 In-Game Admin Panel:
 * Clean dark Linear-inspired layout with real Minecraft ItemStack icons,
 * 7 full-featured tabs (Overview, Players, World & Server, Event & Boss,
 * Brewing, Anti-Cheat & Moderation, Plugins & Console), live 1 Hz telemetry,
 * two-click confirmation for destructive operations, and zero clutter.
 */
public final class AdminHubScreen extends Screen {
    // Palette — Linear obsidian + CopiMine emerald
    private static final int C_BACKDROP   = 0xA807090D;
    private static final int C_SHELL      = 0xF50E1218;
    private static final int C_SIDEBAR    = 0xFF121720;
    private static final int C_TOPBAR     = 0xFF11161F;
    private static final int C_CARD       = 0xFF161D28;
    private static final int C_CARD_ALT   = 0xFF1A2230;
    private static final int C_BTN        = 0xFF1C2533;
    private static final int C_BTN_HOVER  = 0xFF253143;
    private static final int C_BTN_ACTIVE = 0xFF15382A;
    private static final int C_BORDER     = 0xFF273244;
    private static final int C_BORDER_HI  = 0xFF3A4B65;
    private static final int C_ACCENT     = 0xFF2FD184;
    private static final int C_ACCENT_DIM = 0xFF1B5E42;
    private static final int C_TEXT       = 0xFFEEF2F7;
    private static final int C_MUTED      = 0xFF93A1B5;
    private static final int C_QUIET      = 0xFF6B788B;
    private static final int C_DANGER_BG  = 0xFF3A1A20;
    private static final int C_DANGER_BD  = 0xFF8C3643;
    private static final int C_DANGER_TX  = 0xFFFF9EA6;
    private static final int C_WARN_BG    = 0xFF3B2E16;
    private static final int C_WARN_BD    = 0xFFC8963E;
    private static final int C_WARN_TX    = 0xFFFFD885;

    private record TabDef(int id, String label, ItemStack icon) {}
    private static final List<TabDef> TABS = List.of(
        new TabDef(0, "Обзор",        new ItemStack(Items.COMPASS)),
        new TabDef(1, "Игроки",       new ItemStack(Items.PLAYER_HEAD)),
        new TabDef(2, "Мир и сервер", new ItemStack(Items.GRASS_BLOCK)),
        new TabDef(3, "Ивент и босс", new ItemStack(Items.END_CRYSTAL)),
        new TabDef(4, "Варка",        new ItemStack(Items.CAULDRON)),
        new TabDef(5, "Античит",      new ItemStack(Items.SHIELD)),
        new TabDef(6, "Плагины",      new ItemStack(Items.COMMAND_BLOCK))
    );

    private record HotBtn(int x, int y, int w, int h, String id, String label, ItemStack icon,
                          int style, boolean confirm, Runnable onClick) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final int ST_NORMAL = 0;
    private static final int ST_ACCENT = 1;
    private static final int ST_DANGER = 2;
    private static final int ST_ON     = 3;

    private AdminHubWire.SyncFrame data;
    private int activeTab;
    private String selectedPlayer = "";
    private int playerScroll = 0;
    private int appealScroll = 0;
    private int tickCounter = 0;

    private String pendingConfirmId = null;
    private long pendingConfirmUntil = 0L;

    private String toastText = "";
    private boolean toastOk = true;
    private long toastUntil = 0L;

    private int shellX, shellY, shellW, shellH;
    private int sideW, topH, bodyX, bodyY, bodyW, bodyH;

    private EditBox inputPrimary;
    private EditBox inputSecondary;
    private String searchQuery = "";
    private String paramText = "";

    private final List<HotBtn> hotButtons = new ArrayList<>();

    public AdminHubScreen(AdminHubWire.SyncFrame initial) {
        super(Component.literal("CopiMine Admin Hub"));
        this.data = initial;
        this.activeTab = Math.clamp(initial.openTab(), 0, TABS.size() - 1);
        if (!initial.players().isEmpty()) {
            this.selectedPlayer = initial.players().getFirst().name();
        }
    }

    public void applySync(AdminHubWire.SyncFrame next) {
        this.data = next;
        if (next.openTab() >= 0 && next.openTab() < TABS.size()) {
            this.activeTab = next.openTab();
            rebuildInputs();
        }
        if (selectedPlayer.isEmpty() && !next.players().isEmpty()) {
            selectedPlayer = next.players().getFirst().name();
        }
    }

    public void showToast(boolean ok, String msg) {
        this.toastOk = ok;
        this.toastText = msg == null ? "" : msg;
        this.toastUntil = System.currentTimeMillis() + 5500L;
    }

    @Override
    protected void init() {
        super.init();
        shellW = Math.min(width - 24, 620);
        shellH = Math.min(height - 20, 360);
        shellW = Math.max(shellW, Math.min(width - 8, 420));
        shellH = Math.max(shellH, Math.min(height - 8, 240));
        shellX = (width - shellW) / 2;
        shellY = (height - shellH) / 2;
        sideW = shellW >= 520 ? 116 : 96;
        topH = 30;
        bodyX = shellX + sideW + 8;
        bodyY = shellY + topH + 8;
        bodyW = shellW - sideW - 16;
        bodyH = shellH - topH - 28;
        rebuildInputs();
    }

    private void rebuildInputs() {
        clearWidgets();
        inputPrimary = null;
        inputSecondary = null;
        if (font == null) return;

        if (activeTab == 0) {
            inputPrimary = new EditBox(font, bodyX + 8, bodyY + 124, bodyW - 140, 18, Component.literal("Текст объявления"));
            inputPrimary.setMaxLength(160);
            inputPrimary.setHint(Component.literal("Текст объявления или заголовка…"));
            inputPrimary.setValue(paramText);
            inputPrimary.setResponder(s -> paramText = s);
            addRenderableWidget(inputPrimary);
        } else if (activeTab == 1) {
            int listW = Math.min(164, bodyW / 3 + 12);
            inputPrimary = new EditBox(font, bodyX + 2, bodyY + 2, listW - 4, 17, Component.literal("Поиск игрока"));
            inputPrimary.setMaxLength(32);
            inputPrimary.setHint(Component.literal("Поиск ника…"));
            inputPrimary.setValue(searchQuery);
            inputPrimary.setResponder(s -> { searchQuery = s; playerScroll = 0; });
            addRenderableWidget(inputPrimary);

            int rightX = bodyX + listW + 8;
            int rightW = bodyW - listW - 8;
            inputSecondary = new EditBox(font, rightX + 6, bodyY + bodyH - 24, rightW - 12, 17, Component.literal("Причина / аргумент"));
            inputSecondary.setMaxLength(120);
            inputSecondary.setHint(Component.literal("Причина (варн/кик/бан) или ник для разбана…"));
            inputSecondary.setValue(paramText);
            inputSecondary.setResponder(s -> paramText = s);
            addRenderableWidget(inputSecondary);
        } else if (activeTab == 2) {
            inputPrimary = new EditBox(font, bodyX + 8, bodyY + 150, 120, 18, Component.literal("Радиус границы"));
            inputPrimary.setMaxLength(8);
            inputPrimary.setHint(Component.literal("Радиус (блоки)"));
            inputPrimary.setValue(String.valueOf(data.borderRadius()));
            addRenderableWidget(inputPrimary);
        } else if (activeTab == 6) {
            inputPrimary = new EditBox(font, bodyX + 8, bodyY + bodyH - 26, bodyW - 96, 18, Component.literal("Серверная команда"));
            inputPrimary.setMaxLength(200);
            inputPrimary.setHint(Component.literal("Команда без / (например: lp sync, spark tps, bluemap)…"));
            inputPrimary.setValue(paramText);
            inputPrimary.setResponder(s -> paramText = s);
            addRenderableWidget(inputPrimary);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (++tickCounter % 20 == 0) {
            AdminHubClient.requestRefresh(activeTab);
        }
        if (pendingConfirmId != null && System.currentTimeMillis() > pendingConfirmUntil) {
            pendingConfirmId = null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void addBtn(int x, int y, int w, int h, String id, String label, ItemStack icon, int style, boolean confirm, Runnable run) {
        hotButtons.add(new HotBtn(x, y, w, h, id, label, icon, style, confirm, run));
    }

    private String dimensionAction="", dimensionNonce="";private long dimensionUntil;
    public void offerDimension(AdminHubWire.ConfirmDimension notice){
        dimensionAction=notice.action();dimensionNonce=notice.nonce();dimensionUntil=System.nanoTime()+10_000_000_000L;
        showToast(true,notice.summary());
    }
    private void act(String action, String target, String a1, String a2) {
        if((action.equals("end_toggle")||action.equals("nether_toggle")) && action.equals(dimensionAction)&&System.nanoTime()<dimensionUntil)a2=dimensionNonce;
        dimensionAction="";dimensionNonce="";AdminHubClient.sendAction(action, target, a1, a2);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        hotButtons.clear();
        int mx = g.mouseX();
        int my = g.mouseY();

        // Full-screen dim backdrop
        g.fill(0, 0, width, height, C_BACKDROP);

        // Main shell + border
        g.fill(shellX, shellY, shellX + shellW, shellY + shellH, C_SHELL);
        g.outline(shellX, shellY, shellW, shellH, C_BORDER);

        // Top bar
        g.fill(shellX + 1, shellY + 1, shellX + shellW - 1, shellY + topH, C_TOPBAR);
        g.fill(shellX + 1, shellY + topH, shellX + shellW - 1, shellY + topH + 1, C_BORDER);

        // Brand + Live Telemetry Strip
        g.item(new ItemStack(Items.EMERALD), shellX + 7, shellY + 7);
        g.text(font, "CopiMine Admin", shellX + 26, shellY + 11, C_TEXT);

        int tpsColor = data.tps() >= 18.0f ? C_ACCENT : (data.tps() >= 14.0f ? C_WARN_TX : C_DANGER_TX);
        String tel = String.format(Locale.ROOT, "TPS %.1f  |  MSPT %.1fms  |  %d/%d  |  %d/%d MB",
            data.tps(), data.mspt(), data.onlineCount(), data.maxPlayers(), data.heapUsedMb(), data.heapMaxMb());
        int telX = shellX + sideW + 8;
        g.text(font, tel, telX, shellY + 11, tpsColor);

        // Top-right Refresh & Close buttons
        addBtn(shellX + shellW - 86, shellY + 5, 58, 20, "top_refresh", "Обновить", new ItemStack(Items.CLOCK), ST_NORMAL, false,
            () -> AdminHubClient.requestRefresh(activeTab));
        addBtn(shellX + shellW - 24, shellY + 5, 19, 20, "top_close", "✕", ItemStack.EMPTY, ST_DANGER, false, this::onClose);

        // Left sidebar
        g.fill(shellX + 1, shellY + topH + 1, shellX + sideW, shellY + shellH - 1, C_SIDEBAR);
        g.fill(shellX + sideW, shellY + topH + 1, shellX + sideW + 1, shellY + shellH - 1, C_BORDER);

        int ty = shellY + topH + 8;
        for (TabDef t : TABS) {
            boolean sel = (t.id == activeTab);
            int bx = shellX + 6;
            int bw = sideW - 12;
            int bh = 24;
            boolean hov = mx >= bx && mx < bx + bw && my >= ty && my < ty + bh;
            g.fill(bx, ty, bx + bw, ty + bh, sel ? C_BTN_ACTIVE : (hov ? C_BTN : 0x00000000));
            if (sel) {
                g.fill(bx, ty + 3, bx + 2, ty + bh - 3, C_ACCENT);
                g.outline(bx, ty, bw, bh, C_ACCENT_DIM);
            }
            g.item(t.icon, bx + 5, ty + 4);
            g.text(font, t.label, bx + 24, ty + 8, sel ? C_TEXT : (hov ? C_TEXT : C_MUTED));
            int tabId = t.id;
            hotButtons.add(new HotBtn(bx, ty, bw, bh, "tab_" + tabId, "", ItemStack.EMPTY, -1, false, () -> {
                if (activeTab != tabId) {
                    activeTab = tabId;
                    pendingConfirmId = null;
                    rebuildInputs();
                    AdminHubClient.requestRefresh(activeTab);
                }
            }));
            ty += bh + 4;
        }

        // Sidebar footer status
        String evShort = "Ивент: " + data.eventPhase();
        g.text(font, clip(evShort, 16), shellX + 8, shellY + shellH - 26, C_QUIET);
        g.text(font, "Заводы: " + data.activeStills(), shellX + 8, shellY + shellH - 14, C_QUIET);

        // Render active tab body
        switch (activeTab) {
            case 0 -> renderOverview(g);
            case 1 -> renderPlayers(g, mx, my);
            case 2 -> renderWorld(g);
            case 3 -> renderEvent(g);
            case 4 -> renderBrew(g);
            case 5 -> renderModeration(g);
            case 6 -> renderPlugins(g);
        }

        // Draw all registered custom buttons (with ItemStack icons & confirm highlight)
        drawHotButtons(g, mx, my);

        // Render native EditBox widgets on top
        super.extractRenderState(g);

        // Bottom feedback toast bar
        int toastY = shellY + shellH - 19;
        g.fill(shellX + sideW + 1, toastY - 1, shellX + shellW - 1, shellY + shellH - 1, C_TOPBAR);
        g.fill(shellX + sideW + 1, toastY - 1, shellX + shellW - 1, toastY, C_BORDER);
        if (System.currentTimeMillis() < toastUntil && !toastText.isEmpty()) {
            String prefix = toastOk ? "✓ " : "✕ ";
            g.text(font, prefix + clip(toastText, 78), shellX + sideW + 8, toastY + 5, toastOk ? C_ACCENT : C_DANGER_TX);
        } else {
            String hint = pendingConfirmId != null
                ? "Нажмите ещё раз для подтверждения опасного действия…"
                : "CopiMine R107 Unified Admin Hub · Высшие админы защищены · Esc — закрыть";
            g.text(font, hint, shellX + sideW + 8, toastY + 5, pendingConfirmId != null ? C_WARN_TX : C_QUIET);
        }
    }

    private void renderOverview(GuiGraphicsExtractor g) {
        // 4 KPI metric cards
        int gap = 6;
        int cw = (bodyW - gap * 3) / 4;
        int ch = 46;
        drawKpi(g, bodyX,               bodyY, cw, ch, Items.CLOCK,       "TPS / MSPT", String.format(Locale.ROOT, "%.1f / %.1fms", data.tps(), data.mspt()), data.tps() >= 18f ? C_ACCENT : C_WARN_TX);
        drawKpi(g, bodyX + (cw+gap),    bodyY, cw, ch, Items.PLAYER_HEAD, "Игроки",     data.onlineCount() + " / " + data.maxPlayers() + " (оп " + data.adminCount() + ")", C_TEXT);
        drawKpi(g, bodyX + (cw+gap)*2,  bodyY, cw, ch, Items.END_CRYSTAL, "Разлом",     data.eventPhase() + (data.eventWave() > 0 ? " W" + data.eventWave() : ""), C_TEXT);
        drawKpi(g, bodyX + (cw+gap)*3,  bodyY, cw, ch, Items.CAULDRON,    "Варка / Баны", data.activeStills() + " зав. · " + data.bannedCount() + " бан", C_TEXT);

        // Quick server controls row
        int qy = bodyY + ch + 8;
        drawSectionBox(g, bodyX, qy, bodyW, 56, "Быстрое управление сервером");
        int bw = (bodyW - 16 - 18) / 4;
        int by = qy + 22;
        addBtn(bodyX + 8,               by, bw, 24, "ov_wl",   "Whitelist: " + (data.whitelist() ? "ВКЛ" : "ВЫКЛ"), new ItemStack(Items.PAPER), data.whitelist() ? ST_ON : ST_NORMAL, false, () -> act("whitelist_toggle", "", "", ""));
        addBtn(bodyX + 8 + (bw+6),      by, bw, 24, "ov_pvp",  "PvP: " + (data.pvp() ? "ВКЛ" : "ВЫКЛ"), new ItemStack(Items.IRON_SWORD), data.pvp() ? ST_ON : ST_NORMAL, false, () -> act("gamerule_toggle", "", "pvp", ""));
        addBtn(bodyX + 8 + (bw+6)*2,    by, bw, 24, "ov_save", "Сохранить мир", new ItemStack(Items.WRITABLE_BOOK), ST_ACCENT, false, () -> act("save_all", "", "", ""));
        addBtn(bodyX + 8 + (bw+6)*3,    by, bw, 24, "ov_tps",  "Spark TPS", new ItemStack(Items.REDSTONE_TORCH), ST_NORMAL, false, () -> act("server_cmd", "", "spark tps", ""));

        // Broadcast / Title bar (EditBox sits at bodyY + 124)
        int cy = bodyY + 112;
        drawSectionBox(g, bodyX, cy, bodyW, 42, "Объявление игрокам");
        addBtn(bodyX + bodyW - 126, cy + 12, 58, 20, "ov_bcast", "В чат", new ItemStack(Items.BELL), ST_ACCENT, false,
            () -> act("broadcast", "", inputPrimary != null ? inputPrimary.getValue() : "", ""));
        addBtn(bodyX + bodyW - 64,  cy + 12, 58, 20, "ov_title", "Баннер", new ItemStack(Items.NAME_TAG), ST_NORMAL, false,
            () -> act("title_all", "", inputPrimary != null ? inputPrimary.getValue() : "", "Объявление CopiMine"));

        // Recent audit log feed
        int fy = cy + 48;
        int fh = Math.max(58, bodyY + bodyH - fy);
        drawSectionBox(g, bodyX, fy, bodyW, fh, "Журнал действий (последние операции)");
        int ly = fy + 18;
        if (data.recentFeed().isEmpty()) {
            g.text(font, "Действий пока нет.", bodyX + 10, ly, C_QUIET);
        } else {
            int maxLines = Math.max(1, (fh - 22) / 11);
            for (int i = 0; i < Math.min(maxLines, data.recentFeed().size()); i++) {
                g.text(font, clip(data.recentFeed().get(i), 76), bodyX + 10, ly + i * 11, C_MUTED);
            }
        }
    }

    private void renderPlayers(GuiGraphicsExtractor g, int mx, int my) {
        int listW = Math.min(164, bodyW / 3 + 12);
        int rightX = bodyX + listW + 8;
        int rightW = bodyW - listW - 8;

        // Left: filtered player list
        List<AdminHubWire.PlayerRow> filtered = filteredPlayers();
        int listTop = bodyY + 23;
        int listH = bodyH - 25;
        g.fill(bodyX, listTop, bodyX + listW, listTop + listH, C_CARD);
        g.outline(bodyX, listTop, listW, listH, C_BORDER);

        int rowH = 24;
        int visible = Math.max(1, (listH - 4) / rowH);
        playerScroll = Math.clamp(playerScroll, 0, Math.max(0, filtered.size() - visible));
        AdminHubWire.PlayerRow selRow = null;

        if (filtered.isEmpty()) {
            g.text(font, "Игроков не найдено", bodyX + 8, listTop + 10, C_QUIET);
        } else {
            for (int i = 0; i < visible && i + playerScroll < filtered.size(); i++) {
                var p = filtered.get(i + playerScroll);
                if (p.name().equalsIgnoreCase(selectedPlayer)) selRow = p;
                int ry = listTop + 2 + i * rowH;
                boolean sel = p.name().equalsIgnoreCase(selectedPlayer);
                boolean hov = mx >= bodyX + 2 && mx < bodyX + listW - 2 && my >= ry && my < ry + rowH - 2;
                g.fill(bodyX + 2, ry, bodyX + listW - 2, ry + rowH - 2, sel ? C_BTN_ACTIVE : (hov ? C_BTN : C_CARD_ALT));
                if (sel) g.outline(bodyX + 2, ry, listW - 4, rowH - 2, C_ACCENT_DIM);
                int dot = p.supreme() ? 0xFFFFB74D : (p.op() ? C_ACCENT : 0xFF64B5F6);
                g.fill(bodyX + 6, ry + 7, bodyX + 10, ry + 11, dot);
                g.text(font, clip(p.name(), 15), bodyX + 14, ry + 3, C_TEXT);
                String meta = String.format(Locale.ROOT, "%.0f♥ %dms %s", p.hp(), p.ping(), shortMode(p.mode()));
                g.text(font, meta, bodyX + 14, ry + 12, C_QUIET);
                String pName = p.name();
                hotButtons.add(new HotBtn(bodyX + 2, ry, listW - 4, rowH - 2, "psel_" + pName, "", ItemStack.EMPTY, -1, false,
                    () -> { selectedPlayer = pName; pendingConfirmId = null; }));
            }
        }
        if (selRow == null && !filtered.isEmpty()) {
            selRow = filtered.getFirst();
            selectedPlayer = selRow.name();
        }

        // Right: Selected player inspector + action buttons
        g.fill(rightX, bodyY, rightX + rightW, bodyY + bodyH, C_CARD);
        g.outline(rightX, bodyY, rightW, bodyH, C_BORDER);

        if (selRow == null) {
            g.text(font, "Выберите игрока слева (или введите ник внизу для разбана)", rightX + 10, bodyY + 14, C_MUTED);
            addBtn(rightX + 8, bodyY + bodyH - 48, 130, 20, "pl_unban_off", "Разбанить по нику", new ItemStack(Items.EMERALD), ST_ACCENT, false,
                () -> act("pardon", inputSecondary != null ? inputSecondary.getValue() : "", "", ""));
            return;
        }

        final AdminHubWire.PlayerRow target = selRow;
        String badges = (target.supreme() ? "[ВЫСШИЙ] " : (target.op() ? "[OP] " : ""))
            + (target.frozen() ? "[FREEZE] " : "") + (target.muted() ? "[MUTE] " : "")
            + (target.vanished() ? "[VANISH] " : "");
        g.item(new ItemStack(Items.PLAYER_HEAD), rightX + 8, bodyY + 6);
        g.text(font, target.name() + "  " + badges, rightX + 28, bodyY + 8, target.supreme() ? C_WARN_TX : C_TEXT);
        String stats = String.format(Locale.ROOT, "HP %.1f/%.0f · Еда %d · %dms · %s (%d, %d, %d) · AC VL:%d",
            target.hp(), target.maxHp(), target.food(), target.ping(), target.dim(), target.x(), target.y(), target.z(), target.acVl());
        g.text(font, clip(stats, 56), rightX + 28, bodyY + 19, C_MUTED);
        g.fill(rightX + 6, bodyY + 32, rightX + rightW - 6, bodyY + 33, C_BORDER);

        int cols = 3;
        int gap = 5;
        int bw = (rightW - 12 - gap * (cols - 1)) / cols;
        int bh = 21;
        int gx = rightX + 6;
        int gy = bodyY + 38;
        String reason = inputSecondary != null ? inputSecondary.getValue() : "";

        // Row 1: Teleport & Inspect
        addBtn(gx,            gy, bw, bh, "p_tpto",   "ТП к нему",   new ItemStack(Items.ENDER_PEARL), ST_NORMAL, false, () -> act("tp_to", target.name(), "", ""));
        addBtn(gx + (bw+gap), gy, bw, bh, "p_tphere", "ТП сюда",     new ItemStack(Items.ENDER_EYE),   ST_NORMAL, false, () -> act("tp_here", target.name(), "", ""));
        addBtn(gx + (bw+gap)*2, gy, bw, bh, "p_spec", "Наблюдать",   new ItemStack(Items.SPYGLASS),    ST_NORMAL, false, () -> act("spectate", target.name(), "", ""));

        // Row 2: Live Inventories & Survival
        gy += bh + 4;
        addBtn(gx,            gy, bw, bh, "p_inv",  "Инвентарь",     new ItemStack(Items.CHEST),       ST_ACCENT, false, () -> act("open_inv", target.name(), "", ""));
        addBtn(gx + (bw+gap), gy, bw, bh, "p_ec",   "Эндер-сундук",  new ItemStack(Items.ENDER_CHEST), ST_ACCENT, false, () -> act("open_ec", target.name(), "", ""));
        addBtn(gx + (bw+gap)*2, gy, bw, bh, "p_heal", "Хил + Еда",   new ItemStack(Items.GOLDEN_APPLE), ST_NORMAL, false, () -> act("heal", target.name(), "", ""));

        // Row 3: Gamemodes & Flight/Vanish
        gy += bh + 4;
        addBtn(gx,            gy, bw, bh, "p_gms",  "Выживание",     new ItemStack(Items.IRON_PICKAXE), "survival".equals(target.mode()) ? ST_ON : ST_NORMAL, false, () -> act("gamemode", target.name(), "survival", ""));
        addBtn(gx + (bw+gap), gy, bw, bh, "p_gmc",  "Креатив",       new ItemStack(Items.GRASS_BLOCK),  "creative".equals(target.mode()) ? ST_ON : ST_NORMAL, false, () -> act("gamemode", target.name(), "creative", ""));
        addBtn(gx + (bw+gap)*2, gy, bw, bh, "p_fly", "Полёт / Vanish", new ItemStack(Items.FEATHER),    target.vanished() ? ST_ON : ST_NORMAL, false, () -> act("fly", target.name(), "", ""));

        // Row 4: Utilities
        gy += bh + 4;
        addBtn(gx,            gy, bw, bh, "p_van",  target.vanished() ? "Выкл Vanish" : "Vanish", new ItemStack(Items.GLASS_BOTTLE), target.vanished() ? ST_ON : ST_NORMAL, false, () -> act("vanish", target.name(), "", ""));
        addBtn(gx + (bw+gap), gy, bw, bh, "p_eff",  "Снять эффекты", new ItemStack(Items.MILK_BUCKET),  ST_NORMAL, false, () -> act("clear_effects", target.name(), "", ""));
        addBtn(gx + (bw+gap)*2, gy, bw, bh, "p_ac0", "Сброс AC VL",  new ItemStack(Items.SHIELD),       ST_NORMAL, false, () -> act("ac_reset", target.name(), "", ""));

        // Row 5: Moderation (Freeze / Mute / Warn)
        gy += bh + 5;
        addBtn(gx,            gy, bw, bh, "p_frz",  target.frozen() ? "Разморозить" : "Заморозить", new ItemStack(Items.PACKED_ICE), target.frozen() ? ST_ON : ST_NORMAL, false, () -> act("freeze", target.name(), "", ""));
        addBtn(gx + (bw+gap), gy, bw, bh, "p_mute", target.muted() ? "Снять мут" : "Мут чата",      new ItemStack(Items.BARRIER),    target.muted() ? ST_ON : ST_NORMAL, false, () -> act("mute", target.name(), reason, ""));
        addBtn(gx + (bw+gap)*2, gy, bw, bh, "p_warn", "Предупредить", new ItemStack(Items.BELL),        ST_NORMAL, false, () -> act("warn", target.name(), reason, ""));

        // Row 6: Kick / TempBan / PermBan (Two-click confirm + Supreme guard!)
        gy += bh + 4;
        addBtn(gx,            gy, bw, bh, "p_kick", "Кик",           new ItemStack(Items.IRON_BOOTS),  ST_DANGER, true, () -> act("kick", target.name(), reason, ""));
        addBtn(gx + (bw+gap), gy, bw, bh, "p_tban", "Бан 1 день",    new ItemStack(Items.IRON_AXE),    ST_DANGER, true, () -> act("tempban", target.name(), reason, "1"));
        addBtn(gx + (bw+gap)*2, gy, bw, bh, "p_ban", "Пермабан",     new ItemStack(Items.NETHERITE_AXE), ST_DANGER, true, () -> act("ban", target.name(), reason, ""));

        // Row 7: Offline Pardon shortcut
        gy += bh + 4;
        if (gy + 19 < bodyY + bodyH - 26) {
            addBtn(gx, gy, bw + 34, 19, "p_unban", "Разбанить ник из поля", new ItemStack(Items.EMERALD), ST_ACCENT, false,
                () -> act("pardon", reason.isEmpty() ? target.name() : reason, "", ""));
        }
    }

    private void renderWorld(GuiGraphicsExtractor g) {
        int y = bodyY;
        // Time & Weather
        drawSectionBox(g, bodyX, y, bodyW, 50, "Время и погода  (текущее: " + (data.dayTime() % 24000) + ", " + (data.thundering() ? "гроза" : data.raining() ? "дождь" : "ясно") + ")");
        int bw = (bodyW - 16 - 30) / 7;
        int by = y + 20;
        addBtn(bodyX + 8,              by, bw, 22, "w_day",   "День",   new ItemStack(Items.SUNFLOWER),      ST_NORMAL, false, () -> act("time_set", "", "day", ""));
        addBtn(bodyX + 8 + (bw+5),     by, bw, 22, "w_noon",  "Полдень",new ItemStack(Items.GOLD_INGOT),     ST_NORMAL, false, () -> act("time_set", "", "noon", ""));
        addBtn(bodyX + 8 + (bw+5)*2,   by, bw, 22, "w_suns",  "Закат",  new ItemStack(Items.BLAZE_POWDER),   ST_NORMAL, false, () -> act("time_set", "", "sunset", ""));
        addBtn(bodyX + 8 + (bw+5)*3,   by, bw, 22, "w_night", "Ночь",   new ItemStack(Items.ENDER_PEARL),    ST_NORMAL, false, () -> act("time_set", "", "night", ""));
        addBtn(bodyX + 8 + (bw+5)*4,   by, bw, 22, "w_clr",   "Ясно",   new ItemStack(Items.GLOWSTONE_DUST), !data.raining() ? ST_ON : ST_NORMAL, false, () -> act("weather_set", "", "clear", ""));
        addBtn(bodyX + 8 + (bw+5)*5,   by, bw, 22, "w_rain",  "Дождь",  new ItemStack(Items.WATER_BUCKET),   data.raining() && !data.thundering() ? ST_ON : ST_NORMAL, false, () -> act("weather_set", "", "rain", ""));
        addBtn(bodyX + 8 + (bw+5)*6,   by, bw, 22, "w_thun",  "Гроза",  new ItemStack(Items.REDSTONE_TORCH),  data.thundering() ? ST_ON : ST_NORMAL, false, () -> act("weather_set", "", "thunder", ""));

        // Gamerules & Difficulty
        y += 56;
        drawSectionBox(g, bodyX, y, bodyW, 74, "Правила мира (GameRules) и сложность (" + data.difficulty() + ")");
        int gw = (bodyW - 16 - 20) / 5;
        by = y + 20;
        addBtn(bodyX + 8,            by, gw, 21, "gr_ki", "KeepInv",  new ItemStack(Items.TOTEM_OF_UNDYING), data.keepInv() ? ST_ON : ST_NORMAL, false, () -> act("gamerule_toggle", "", "keep_inv", ""));
        addBtn(bodyX + 8 + (gw+5),   by, gw, 21, "gr_mg", "MobGrief", new ItemStack(Items.CREEPER_HEAD),     data.mobGrief() ? ST_ON : ST_NORMAL, false, () -> act("gamerule_toggle", "", "mob_grief", ""));
        addBtn(bodyX + 8 + (gw+5)*2, by, gw, 21, "gr_ms", "MobSpawn", new ItemStack(Items.ZOMBIE_HEAD),      data.mobSpawn() ? ST_ON : ST_NORMAL, false, () -> act("gamerule_toggle", "", "mob_spawn", ""));
        addBtn(bodyX + 8 + (gw+5)*3, by, gw, 21, "gr_dt", "Цикл дня", new ItemStack(Items.CLOCK),            data.advanceTime() ? ST_ON : ST_NORMAL, false, () -> act("gamerule_toggle", "", "daylight", ""));
        addBtn(bodyX + 8 + (gw+5)*4, by, gw, 21, "gr_dw", "Погода",   new ItemStack(Items.FEATHER),          data.advanceWeather() ? ST_ON : ST_NORMAL, false, () -> act("gamerule_toggle", "", "weather", ""));

        by += 26;
        int dw = (bodyW - 16 - 15) / 4;
        addBtn(bodyX + 8,            by, dw, 21, "df_p", "Мирная",     new ItemStack(Items.POPPY),        "peaceful".equals(data.difficulty()) ? ST_ON : ST_NORMAL, false, () -> act("difficulty", "", "peaceful", ""));
        addBtn(bodyX + 8 + (dw+5),   by, dw, 21, "df_e", "Лёгкая",     new ItemStack(Items.WOODEN_SWORD), "easy".equals(data.difficulty()) ? ST_ON : ST_NORMAL, false, () -> act("difficulty", "", "easy", ""));
        addBtn(bodyX + 8 + (dw+5)*2, by, dw, 21, "df_n", "Нормальная", new ItemStack(Items.IRON_SWORD),   "normal".equals(data.difficulty()) ? ST_ON : ST_NORMAL, false, () -> act("difficulty", "", "normal", ""));
        addBtn(bodyX + 8 + (dw+5)*3, by, dw, 21, "df_h", "Сложная",    new ItemStack(Items.NETHERITE_SWORD), "hard".equals(data.difficulty()) ? ST_ON : ST_NORMAL, false, () -> act("difficulty", "", "hard", ""));

        // Dimensions, Border & Safe Entity Purge
        y += 80;
        drawSectionBox(g, bodyX, y, bodyW, 74, "Измерения, граница (радиус " + data.borderRadius() + ") и безопасная очистка");
        // Border EditBox sits at bodyX + 8, bodyY + 150 (y + 14)
        addBtn(bodyX + 134, y + 14, 92, 20, "w_bdr", "Задать границу", new ItemStack(Items.STRUCTURE_VOID), ST_ACCENT, false,
            () -> act("border_set", "", inputPrimary != null ? inputPrimary.getValue() : "", ""));
        addBtn(bodyX + 232, y + 14, (bodyW - 246) / 2, 20, "w_neth", "Незер: " + (data.netherOpen() ? "ОТКРЫТ" : "ЗАКРЫТ"), new ItemStack(Items.OBSIDIAN), data.netherOpen() ? ST_ON : ST_NORMAL, false, () -> act("nether_toggle", "", "", ""));
        addBtn(bodyX + 236 + (bodyW - 246) / 2, y + 14, (bodyW - 246) / 2, 20, "w_end", "Энд: " + (data.endOpen() ? "ОТКРЫТ" : "ЗАКРЫТ"), new ItemStack(Items.END_PORTAL_FRAME), data.endOpen() ? ST_ON : ST_NORMAL, false, () -> act("end_toggle", "", "", ""));

        int pw = (bodyW - 22) / 2;
        addBtn(bodyX + 8,      y + 42, pw, 22, "w_pdrop", "Удалить лежащий дроп", new ItemStack(Items.LAVA_BUCKET), ST_DANGER, true, () -> act("purge_drops", "", "", ""));
        addBtn(bodyX + 14 + pw, y + 42, pw, 22, "w_pmob",  "Очистить враждебных (безопасно)", new ItemStack(Items.DIAMOND_SWORD), ST_DANGER, true, () -> act("purge_hostiles", "", "", ""));
    }

    private void renderEvent(GuiGraphicsExtractor g) {
        int y = bodyY;
        String bossInfo = data.bossMaxHp() > 0 ? String.format(Locale.ROOT, "Босс HP: %.0f / %.0f", data.bossHp(), data.bossMaxHp()) : "Босс не активен";
        drawSectionBox(g, bodyX, y, bodyW, 48, "Разлом Энда · Фаза: " + data.eventPhase() + " · Волна: " + data.eventWave() + " · " + bossInfo);
        int bw = (bodyW - 16 - 20) / 5;
        addBtn(bodyX + 8,            y + 20, bw, 22, "ev_st",   "Старт",   new ItemStack(Items.NETHER_STAR), ST_ACCENT, false, () -> act("ev_cmd", "", "start", ""));
        addBtn(bodyX + 8 + (bw+5),   y + 20, bw, 22, "ev_res",  "Продолж.",new ItemStack(Items.EMERALD),     ST_NORMAL, false, () -> act("ev_cmd", "", "resume", ""));
        addBtn(bodyX + 8 + (bw+5)*2, y + 20, bw, 22, "ev_stop", "Стоп",    new ItemStack(Items.BARRIER),     ST_DANGER, true,  () -> act("ev_cmd", "", "stop", ""));
        addBtn(bodyX + 8 + (bw+5)*3, y + 20, bw, 22, "ev_desp", "Деспаун", new ItemStack(Items.TNT),         ST_DANGER, true,  () -> act("ev_cmd", "", "despawn", ""));
        addBtn(bodyX + 8 + (bw+5)*4, y + 20, bw, 22, "ev_tp",   "На арену",new ItemStack(Items.ENDER_PEARL), ST_NORMAL, false, () -> act("ev_tp_arena", "", "", ""));

        y += 54;
        drawSectionBox(g, bodyX, y, bodyW, 48, "Волны (1–7)");
        int ww = (bodyW - 16 - 30) / 7;
        for (int w = 1; w <= 7; w++) {
            int wave = w;
            addBtn(bodyX + 8 + (w - 1) * (ww + 5), y + 20, ww, 21, "ev_w" + w, "Волна " + w, ItemStack.EMPTY,
                data.eventWave() == w ? ST_ON : ST_NORMAL, false, () -> act("ev_cmd", "", "wave " + wave, ""));
        }

        y += 54;
        drawSectionBox(g, bodyX, y, bodyW, 74, "Босс: фазы, синематики, спецатаки и урон");
        int pw = (bodyW - 16 - 15) / 4;
        for (int p = 1; p <= 4; p++) {
            int ph = p;
            addBtn(bodyX + 8 + (p - 1) * (pw + 5), y + 20, pw, 21, "ev_p" + p, "Фаза " + p, new ItemStack(p == 4 ? Items.DRAGON_HEAD : Items.WITHER_SKELETON_SKULL),
                ST_NORMAL, false, () -> act("ev_cmd", "", "phase " + ph, ""));
        }
        int sw = (bodyW - 16 - 20) / 5;
        addBtn(bodyX + 8,            y + 46, sw, 21, "ev_c3",   "Синем. III", new ItemStack(Items.SPYGLASS),    ST_NORMAL, false, () -> act("ev_cmd", "", "cinematic 3", ""));
        addBtn(bodyX + 8 + (sw+5),   y + 46, sw, 21, "ev_c4",   "Синем. IV",  new ItemStack(Items.SPYGLASS),    ST_ACCENT, false, () -> act("ev_cmd", "", "cinematic 4", ""));
        addBtn(bodyX + 8 + (sw+5)*2, y + 46, sw, 21, "ev_sp1",  "Крест IV",   new ItemStack(Items.BLAZE_POWDER),ST_NORMAL, false, () -> act("ev_cmd", "", "special cross", ""));
        addBtn(bodyX + 8 + (sw+5)*3, y + 46, sw, 21, "ev_sp2",  "Схлопыван.", new ItemStack(Items.END_CRYSTAL), ST_NORMAL, false, () -> act("ev_cmd", "", "special implosion", ""));
        addBtn(bodyX + 8 + (sw+5)*4, y + 46, sw, 21, "ev_dmg",  "Урон -150",  new ItemStack(Items.NETHERITE_SWORD), ST_DANGER, false, () -> act("ev_cmd", "", "damage 150", ""));

        y += 80;
        drawSectionBox(g, bodyX, y, bodyW, 48, "Музыка ивента (треки композитора)");
        String[][] tracks = {
            {"Фаза I", "boss_awakening"}, {"Фаза II", "boss_rift"},
            {"Фаза III", "boss_overload"}, {"Фаза IV", "boss_last_seal"},
            {"Победа", "victory"}, {"Стоп", "stop"}
        };
        int tw = (bodyW - 16 - 25) / 6;
        for (int i = 0; i < tracks.length; i++) {
            String tr = tracks[i][1];
            addBtn(bodyX + 8 + i * (tw + 5), y + 20, tw, 21, "ev_m" + i, tracks[i][0],
                new ItemStack(i == 5 ? Items.BARRIER : Items.MUSIC_DISC_PIGSTEP), i == 5 ? ST_DANGER : ST_NORMAL, false,
                () -> act("ev_cmd", "", "music " + tr, ""));
        }
    }

    private void renderBrew(GuiGraphicsExtractor g) {
        int y = bodyY;
        drawSectionBox(g, bodyX, y, bodyW, 56, "Промышленная варка · Активных заводов: " + data.activeStills());
        int bw = (bodyW - 16 - 15) / 4;
        addBtn(bodyX + 8,            y + 22, bw, 24, "br_st",   "Статус цехов",   new ItemStack(Items.BOOK),         ST_NORMAL, false, () -> act("brew_cmd", "", "status", ""));
        addBtn(bodyX + 8 + (bw+5),   y + 22, bw, 24, "br_cool", "Охладить все",   new ItemStack(Items.BLUE_ICE),     ST_ACCENT, false, () -> act("brew_cmd", "", "cool", ""));
        addBtn(bodyX + 8 + (bw+5)*2, y + 22, bw, 24, "br_wash", "Смыть налёт",    new ItemStack(Items.WET_SPONGE),   ST_NORMAL, false, () -> act("brew_cmd", "", "wash", ""));
        addBtn(bodyX + 8 + (bw+5)*3, y + 22, bw, 24, "br_tp",   "ТП к заводу",    new ItemStack(Items.ENDER_PEARL),  ST_NORMAL, false, () -> act("brew_tp_nearest", "", "", ""));

        y += 64;
        drawSectionBox(g, bodyX, y, bodyW, 56, "Чертёжные наборы (/cmbrew blueprint 0..3)");
        String[] names = {"Чертёж #0 (Базовый)", "Чертёж #1 (Медный)", "Чертёж #2 (Кожух)", "Чертёж #3 (Цех)"};
        for (int i = 0; i < 4; i++) {
            int idx = i;
            addBtn(bodyX + 8 + i * (bw + 5), y + 22, bw, 24, "br_bp" + i, names[i], new ItemStack(Items.FILLED_MAP), ST_NORMAL, false,
                () -> act("brew_cmd", "", "blueprint " + idx, ""));
        }

        y += 64;
        drawSectionBox(g, bodyX, y, bodyW, 64, "Инструменты разработчика и тест варки");
        int hw = (bodyW - 22) / 2;
        addBtn(bodyX + 8,      y + 22, hw, 26, "br_kit", "Выдать набор деталей завода (котлы, трубы, краны, манометры)", new ItemStack(Items.CAULDRON), ST_ACCENT, false,
            () -> act("brew_kit", "", "", ""));
        addBtn(bodyX + 14 + hw, y + 22, hw, 26, "br_rel", "Перезагрузить рецепты / каталог", new ItemStack(Items.BREWING_STAND), ST_NORMAL, false,
            () -> act("server_cmd", "", "cmnarcotics reload", ""));
    }

    private void renderModeration(GuiGraphicsExtractor g) {
        int y = bodyY;
        drawSectionBox(g, bodyX, y, bodyW, 52, "Античит, модерация и чат  (банов на сервере: " + data.bannedCount() + ")");
        int bw = (bodyW - 16 - 15) / 4;
        addBtn(bodyX + 8,            y + 21, bw, 23, "md_grim", "GrimAC алерты",  new ItemStack(Items.SHIELD),        ST_NORMAL, false, () -> act("server_cmd", "", "grim alerts", ""));
        addBtn(bodyX + 8 + (bw+5),   y + 21, bw, 23, "md_blk",  "Аудит блоков",   new ItemStack(Items.SPYGLASS),      ST_NORMAL, false, () -> act("server_cmd", "", "cmadmin blocks", ""));
        addBtn(bodyX + 8 + (bw+5)*2, y + 21, bw, 23, "md_cm",   "Чат: " + (data.globalChatMuted() ? "ЗАКРЫТ" : "ОТКРЫТ"), new ItemStack(Items.WRITABLE_BOOK), data.globalChatMuted() ? ST_DANGER : ST_ON, false, () -> act("chat_mute_toggle", "", "", ""));
        addBtn(bodyX + 8 + (bw+5)*3, y + 21, bw, 23, "md_cc",   "Очистить чат",   new ItemStack(Items.PAPER),         ST_NORMAL, false, () -> act("chat_clear", "", "", ""));

        y += 58;
        int ah = Math.max(96, bodyY + bodyH - y);
        drawSectionBox(g, bodyX, y, bodyW, ah, "Локальные досье автобанов античита (апелляции CM-AC-XXXXXX)");
        if (data.appeals().isEmpty()) {
            g.text(font, "Записанных досье автобанов пока нет.", bodyX + 10, y + 22, C_QUIET);
            return;
        }
        int rowH = 22;
        int maxRows = Math.max(1, (ah - 24) / rowH);
        appealScroll = Math.clamp(appealScroll, 0, Math.max(0, data.appeals().size() - maxRows));
        for (int i = 0; i < maxRows && i + appealScroll < data.appeals().size(); i++) {
            var ap = data.appeals().get(i + appealScroll);
            int ry = y + 20 + i * rowH;
            g.fill(bodyX + 6, ry, bodyX + bodyW - 6, ry + rowH - 2, C_CARD_ALT);
            g.text(font, ap.code(), bodyX + 12, ry + 6, C_ACCENT);
            g.text(font, ap.player() + " · " + clip(ap.rule(), 22), bodyX + 94, ry + 6, C_TEXT);
            g.text(font, ap.created(), bodyX + bodyW - 168, ry + 6, C_QUIET);
            String target = ap.player();
            addBtn(bodyX + bodyW - 84, ry + 1, 74, 18, "ap_p_" + ap.code(), "Разбанить", new ItemStack(Items.EMERALD), ST_ACCENT, true,
                () -> act("ac_pardon", target, "", ""));
        }
    }

    private void renderPlugins(GuiGraphicsExtractor g) {
        int y = bodyY;
        int m = data.pluginMask();
        drawSectionBox(g, bodyX, y, bodyW, 84, "Установленные модули и плагины сервера");
        int bw = (bodyW - 16 - 15) / 4;
        int r1 = y + 20;
        int r2 = y + 48;
        addBtn(bodyX + 8,            r1, bw, 23, "pl_lp",   "LuckPerms Editor", new ItemStack(Items.NAME_TAG),      (m & AdminHubWire.SyncFrame.MOD_LUCKPERMS) != 0 ? ST_ON : ST_NORMAL, false, () -> act("server_cmd", "", "lp editor", ""));
        addBtn(bodyX + 8 + (bw+5),   r1, bw, 23, "pl_bm",   "BlueMap статус",   new ItemStack(Items.FILLED_MAP),    (m & AdminHubWire.SyncFrame.MOD_BLUEMAP) != 0 ? ST_ON : ST_NORMAL, false, () -> act("server_cmd", "", "bluemap", ""));
        addBtn(bodyX + 8 + (bw+5)*2, r1, bw, 23, "pl_sp",   "Spark Health",     new ItemStack(Items.REDSTONE_TORCH), (m & AdminHubWire.SyncFrame.MOD_SPARK) != 0 ? ST_ON : ST_NORMAL, false, () -> act("server_cmd", "", "spark health", ""));
        addBtn(bodyX + 8 + (bw+5)*3, r1, bw, 23, "pl_el",   "Выборы статус",    new ItemStack(Items.BELL),          ST_NORMAL, false, () -> act("server_cmd", "", "cmelection status", ""));

        addBtn(bodyX + 8,            r2, bw, 23, "pl_shop", "Лавка /cmshop",    new ItemStack(Items.EMERALD),       ST_NORMAL, false, () -> act("server_cmd", "", "cmshop", ""));
        addBtn(bodyX + 8 + (bw+5),   r2, bw, 23, "pl_eco",  "Казна / Банк",     new ItemStack(Items.GOLD_INGOT),    ST_NORMAL, false, () -> act("server_cmd", "", "cmeco status", ""));
        addBtn(bodyX + 8 + (bw+5)*2, r2, bw, 23, "pl_map",  "Фотокарты",        new ItemStack(Items.PAINTING),      (m & AdminHubWire.SyncFrame.MOD_PHOTOMAPS) != 0 ? ST_ON : ST_NORMAL, false, () -> act("server_cmd", "", "cmmap list", ""));
        addBtn(bodyX + 8 + (bw+5)*3, r2, bw, 23, "pl_lps",  "LP Sync",          new ItemStack(Items.EXPERIENCE_BOTTLE), ST_NORMAL, false, () -> act("server_cmd", "", "lp sync", ""));

        y += 92;
        drawSectionBox(g, bodyX, y, bodyW, 50, "Состояние подключённых подсистем");
        String statusLine =
            "GrimAC: " + onOff((m & AdminHubWire.SyncFrame.MOD_GRIM) != 0)
            + " · LuckPerms: " + onOff((m & AdminHubWire.SyncFrame.MOD_LUCKPERMS) != 0)
            + " · BlueMap: " + onOff((m & AdminHubWire.SyncFrame.MOD_BLUEMAP) != 0)
            + " · Spark: " + onOff((m & AdminHubWire.SyncFrame.MOD_SPARK) != 0);
        String statusLine2 =
            "VoiceChat: " + onOff((m & AdminHubWire.SyncFrame.MOD_VOICECHAT) != 0)
            + " · ServerCore: " + onOff((m & AdminHubWire.SyncFrame.MOD_SERVERCORE) != 0)
            + " · AntiXRay: " + onOff((m & AdminHubWire.SyncFrame.MOD_ANTIXRAY) != 0)
            + " · Президент: " + (data.president().isEmpty() ? "не выбран" : data.president());
        g.text(font, statusLine, bodyX + 10, y + 20, C_MUTED);
        g.text(font, statusLine2, bodyX + 10, y + 33, C_MUTED);

        // Universal server command runner at bottom (EditBox sits at bodyY + bodyH - 26)
        int cy = bodyY + bodyH - 42;
        drawSectionBox(g, bodyX, cy, bodyW, 42, "Произвольная серверная команда (с журналом аудита)");
        addBtn(bodyX + bodyW - 84, cy + 16, 76, 18, "pl_run", "Выполнить", new ItemStack(Items.COMMAND_BLOCK), ST_ACCENT, false,
            () -> {
                if (inputPrimary != null && !inputPrimary.getValue().isBlank()) {
                    act("server_cmd", "", inputPrimary.getValue(), "");
                    inputPrimary.setValue("");
                }
            });
    }

    private void drawKpi(GuiGraphicsExtractor g, int x, int y, int w, int h, net.minecraft.world.item.Item icon, String title, String value, int valCol) {
        g.fill(x, y, x + w, y + h, C_CARD);
        g.outline(x, y, w, h, C_BORDER);
        g.item(new ItemStack(icon), x + 6, y + 6);
        g.text(font, clip(title, 16), x + 25, y + 9, C_QUIET);
        g.text(font, clip(value, 19), x + 8, y + 29, valCol);
    }

    private void drawSectionBox(GuiGraphicsExtractor g, int x, int y, int w, int h, String title) {
        g.fill(x, y, x + w, y + h, C_CARD);
        g.outline(x, y, w, h, C_BORDER);
        g.text(font, title, x + 8, y + 6, C_MUTED);
    }

    private void drawHotButtons(GuiGraphicsExtractor g, int mx, int my) {
        for (HotBtn b : hotButtons) {
            if (b.style < 0) continue; // invisible hit target (sidebar / player row already painted)
            boolean hov = b.contains(mx, my);
            boolean armed = b.confirm && b.id.equals(pendingConfirmId);
            int bg, bd, tx;
            if (armed) {
                bg = C_WARN_BG; bd = C_WARN_BD; tx = C_WARN_TX;
            } else if (b.style == ST_DANGER) {
                bg = hov ? 0xFF52232B : C_DANGER_BG; bd = C_DANGER_BD; tx = C_DANGER_TX;
            } else if (b.style == ST_ACCENT) {
                bg = hov ? 0xFF1E573E : C_BTN_ACTIVE; bd = C_ACCENT; tx = 0xFFE6FFF3;
            } else if (b.style == ST_ON) {
                bg = hov ? 0xFF1E4F3A : 0xFF163B2B; bd = C_ACCENT_DIM; tx = C_ACCENT;
            } else {
                bg = hov ? C_BTN_HOVER : C_BTN; bd = hov ? C_BORDER_HI : C_BORDER; tx = C_TEXT;
            }
            g.fill(b.x, b.y, b.x + b.w, b.y + b.h, bg);
            g.outline(b.x, b.y, b.w, b.h, bd);
            String lbl = armed ? "Подтвердить?" : b.label;
            boolean hasIcon = b.icon != null && !b.icon.isEmpty() && b.w >= 48;
            int txStart = b.x + (hasIcon ? 20 : 4);
            if (hasIcon) {
                g.item(b.icon, b.x + 3, b.y + (b.h - 16) / 2);
            }
            int avail = Math.max(8, b.w - (hasIcon ? 24 : 8));
            String clipped = font.plainSubstrByWidth(lbl, avail);
            int textX = hasIcon ? txStart : b.x + (b.w - font.width(clipped)) / 2;
            g.text(font, clipped, textX, b.y + (b.h - 8) / 2, tx);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.isLeftMouse()) {
            double mx = event.x();
            double my = event.y();
            for (int i = hotButtons.size() - 1; i >= 0; i--) {
                HotBtn b = hotButtons.get(i);
                if (b.contains(mx, my)) {
                    if (b.confirm) {
                        if (!b.id.equals(pendingConfirmId)) {
                            pendingConfirmId = b.id;
                            pendingConfirmUntil = System.currentTimeMillis() + 4000L;
                            return true;
                        }
                        pendingConfirmId = null;
                    } else {
                        pendingConfirmId = null;
                    }
                    b.onClick.run();
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (activeTab == 1) {
            playerScroll -= (int) Math.signum(sy);
            return true;
        }
        if (activeTab == 5) {
            appealScroll -= (int) Math.signum(sy);
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Enter submits command on Plugins tab or broadcast on Overview tab
        if (event.key() == 257 || event.key() == 335) {
            if (activeTab == 6 && inputPrimary != null && inputPrimary.isFocused() && !inputPrimary.getValue().isBlank()) {
                act("server_cmd", "", inputPrimary.getValue(), "");
                inputPrimary.setValue("");
                return true;
            }
            if (activeTab == 0 && inputPrimary != null && inputPrimary.isFocused() && !inputPrimary.getValue().isBlank()) {
                act("broadcast", "", inputPrimary.getValue(), "");
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private List<AdminHubWire.PlayerRow> filteredPlayers() {
        String q = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return data.players();
        List<AdminHubWire.PlayerRow> out = new ArrayList<>();
        for (var p : data.players()) {
            if (p.name().toLowerCase(Locale.ROOT).contains(q)) out.add(p);
        }
        return out;
    }

    private static String shortMode(String m) {
        if (m == null) return "S";
        return switch (m.toLowerCase(Locale.ROOT)) {
            case "creative" -> "C";
            case "adventure" -> "A";
            case "spectator" -> "SP";
            default -> "S";
        };
    }

    private static String onOff(boolean v) { return v ? "ON" : "off"; }

    private static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
