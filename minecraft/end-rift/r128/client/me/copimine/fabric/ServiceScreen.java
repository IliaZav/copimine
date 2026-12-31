package me.copimine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import java.text.NumberFormat;
import java.util.*;
import me.copimine.fabric.PlayerMenu.Action;
import me.copimine.fabric.PlayerMenu.Args;
import static me.copimine.fabric.PlayerMenu.Action.*;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.items.EventItems;
import me.copimine.fabric.platform.PlatformBlocks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * R128 Pixel-Art Service Screen for Lavka (AR + CM catalog, direct in-game purchase, unified pickup)
 * and Village Bank (AR + CM balances, notes, transfers, history, leaderboard).
 */
public final class ServiceScreen extends Screen {
    private static final int W = 340, H = 248, PER_PAGE = 5, SHOP_ROWS = 4;
    private static final int PAPER = 0xfff8efe0, MUTED = 0xffa7b2ab, GOLD = 0xfff2cb6e, GREEN = 0xff5ce3a4, CM_PURPLE = 0xffc694ff, WARN = 0xfff38e82;
    private static final int INSET = 0xff151a1d, IRON = 0xff5c5342, RULE = 0xff384147;
    private static final List<String> SECTIONS = List.of("Все", "Инструменты", "Снаряжение", "Талисманы");

    private static final Identifier TEX_SHOP_BG = Identifier.fromNamespaceAndPath("copimine", "textures/gui/service_shop_panel.png");
    private static final Identifier TEX_BANK_BG = Identifier.fromNamespaceAndPath("copimine", "textures/gui/service_bank_panel.png");
    private static final Identifier TEX_COIN_AR = Identifier.fromNamespaceAndPath("copimine", "textures/gui/coin_ar.png");
    private static final Identifier TEX_COIN_CM = Identifier.fromNamespaceAndPath("copimine", "textures/gui/coin_cm.png");
    private static final Identifier TEX_SHOP_EMBLEM = Identifier.fromNamespaceAndPath("copimine", "textures/gui/icon_shop_emblem.png");
    private static final Identifier TEX_CM_EMBLEM = Identifier.fromNamespaceAndPath("copimine", "textures/gui/icon_donate_emblem.png");
    private static final Identifier TEX_BANK_EMBLEM = Identifier.fromNamespaceAndPath("copimine", "textures/gui/icon_bank_emblem.png");
    private static final Identifier TEX_CRATE_EMBLEM = Identifier.fromNamespaceAndPath("copimine", "textures/gui/icon_delivery_crate.png");

    private final String page;
    private final PlayerMenu.Grant grant;
    private final List<String> data;
    private final boolean modern;
    private final long opened = System.nanoTime();
    private final List<ServiceCatalogFrame.Entry> catalog;

    private int x, y, accent = GOLD, listPage;
    private String title = "", subtitle = "", hint = "", recipient = "", amount = "", withdrawAmount = "", program = "", chosen = "";
    private List<String> text = List.of();
    private List<ServiceCatalogFrame.Entry> filtered = List.of();
    private ServiceCatalogFrame.Entry product;
    private List<ServiceCatalogRules.Pickup> pickups = List.of();
    private final List<Runnable> repaintRows = new ArrayList<>();
    private final Map<String, ItemStack> icons = new HashMap<>();

    private boolean noteTab;
    private String currencyTab = "AR"; // "AR" or "CM" inside Lavka catalog
    private long arBalance, cmBalance;
    private int pendingCount;
    private EditBox finder;
    private String search = "";
    private int section;
    private final List<Button> actions = new ArrayList<>();
    private boolean armed, buyArmed, withdrawArmed, busy;
    private long busySince;
    private Button expiring, pendingFocus, shopFirst;

    public ServiceScreen(Panel f) { this(f, false); }
    public ServiceScreen(Panel f, boolean modern) { this(f, modern, List.of()); }
    public ServiceScreen(Panel f, boolean modern, List<ServiceCatalogFrame.Entry> catalog) {
        super(Component.literal("CopiMine: игровые службы"));
        this.page = f.page();
        this.data = f.lines();
        this.modern = modern;
        this.catalog = List.copyOf(catalog);
        this.grant = PlayerMenuClient.take(PlayerMenu.Page.of(f));
        if (page.equals("catalog")) {
            arBalance = parseLong(row(0));
            cmBalance = parseLong(row(1));
            pendingCount = (int) parseLong(row(2));
        } else if (page.equals("bank") && row(3).startsWith("CM:")) {
            cmBalance = parseLong(row(3).substring(3));
        }
        if (page.equals("vote")) program = row(9);
    }

    private static long parseLong(String s) {
        try { return s == null || s.isBlank() ? 0L : Long.parseLong(s.trim()); }
        catch (NumberFormatException e) { return 0L; }
    }

    private String row(int i) { return i < data.size() ? data.get(i) : ""; }
    private String fit(String s, int width) {
        if (s == null) return "";
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, Math.max(1, width - font.width("…"))) + "…";
    }
    private boolean isBankTheme() {
        return page.equals("bank") || page.equals("cash") || page.equals("confirm")
            || page.equals("bankHistory") || page.equals("bankTop") || page.equals("receipt") || page.equals("bankCashReceipt");
    }
    private void pending() {
        busy = true;
        busySince = System.nanoTime();
        actions.forEach(b -> b.active = false);
        if (finder != null) finder.setEditable(false);
    }
    private void sendStaff(String command) {
        var c = minecraft.getConnection();
        if (c == null || busy) return;
        if (!PlayerMenuClient.staff()) { hint = "Откройте меню заново через игровой блок."; return; }
        if (!modern) onClose();
        else pending();
        c.sendCommand(command);
    }
    private void request(Action action, String staffCommand) { request(action, PlayerMenu.None.INSTANCE, staffCommand); }
    private void request(Action action, Args args, String staffCommand) {
        if (busy) return;
        if (grant != null) {
            if (PlayerMenuClient.send(grant, action, args)) pending();
            else hint = "Откройте меню заново через игровой блок.";
        } else sendStaff(staffCommand);
    }
    private void toBank() {
        if (grant != null && grant.page().service == PlayerMenu.Service.SHOP) hint = "Откройте банковский терминал в мире.";
        else request(BANK_OPEN, "cmeco");
    }
    private void toShop() {
        if (grant != null && grant.page().service == PlayerMenu.Service.BANK) hint = "Откройте прилавок лавки в мире.";
        else request(SHOP_ORDERS, "cmshop list");
    }
    private void toCatalog() {
        if (grant != null && grant.page().service == PlayerMenu.Service.BANK) hint = "Откройте прилавок лавки в мире.";
        else request(SHOP_CATALOG, "cmshop catalog");
    }
    private Button btn(int left, int top, int w, String label, Runnable task) {
        Button b = addRenderableWidget(new PixelButton(x + left, y + top, w, 19, label, task));
        actions.add(b);
        return b;
    }

    private final class PixelButton extends Button {
        PixelButton(int bx, int by, int bw, int bh, String label, Runnable task) {
            super(bx, by, bw, bh, Component.literal(label), b -> task.run(), DEFAULT_NARRATION);
        }
        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            int l = getX(), t = getY(), r = l + getWidth(), b = t + getHeight();
            boolean hot = active && (isHovered() || isFocused());
            int edge = hot ? accent : active ? (isBankTheme() ? 0xff465764 : IRON) : 0xff2b3135;
            int face = hot ? (isBankTheme() ? 0xff243940 : 0xff3b3426) : active ? (isBankTheme() ? 0xff1e272e : 0xff2b2822) : 0xff1b1f22;
            int hi = hot ? (isBankTheme() ? 0xff32525b : 0xff524733) : (isBankTheme() ? 0xff293640 : 0xff3a352c);
            g.fill(l, t, r, b, edge);
            g.fill(l + 1, t + 1, r - 1, b - 1, face);
            g.fill(l + 1, t + 1, r - 1, t + 2, hi);
            g.fill(l + 1, b - 2, r - 1, b - 1, 0xff121619);
            if (isFocused() && active) g.fill(l, t + 3, l + 2, b - 3, accent);
            String label = fit(getMessage().getString(), getWidth() - 8);
            g.text(font, label, l + (getWidth() - font.width(label)) / 2, t + (getHeight() - 8) / 2, active ? PAPER : MUTED);
        }
    }

    private EditBox field(int left, int top, int w, String label, int len, String value, java.util.function.Consumer<String> action) {
        var e = addRenderableWidget(new EditBox(font, x + left, y + top, w, 18, Component.literal(label)));
        e.setMaxLength(len); e.setHint(Component.literal(label)); e.setValue(value); e.setResponder(action);
        e.setTextColor(PAPER);
        return e;
    }
    private void field(int left, int w, String label, int len, String value, java.util.function.Consumer<String> action) {
        field(left, 173, w, label, len, value, action);
    }
    private int count() { return text.size(); }
    private void pagination() {
        if (count() <= PER_PAGE || catalogPage() || queuePage() || page.equals("bank")) return;
        btn(232, 148, 28, "‹", () -> changePage(-1)).active = listPage > 0;
        btn(296, 148, 28, "›", () -> changePage(1)).active = (listPage + 1) * PER_PAGE < count();
    }
    private void changePage(int delta) {
        if (!busy) { listPage = ServiceUi.pageIndex(listPage, delta, count(), PER_PAGE); rebuildWidgets(); }
    }
    private boolean catalogPage() { return page.equals("catalog"); }
    private boolean queuePage() { return page.equals("orders") || page.equals("orderItems"); }
    private boolean enhancedQueue() { return page.equals("orderItems"); }
    private static String num(long value) { return NumberFormat.getIntegerInstance(Locale.of("ru", "RU")).format(value); }

    private ItemStack icon(String id) {
        if (id == null || id.isBlank()) return ItemStack.EMPTY;
        if (id.equals("ar_note")) return cachedStack(id, EventItems.NOTE);
        Item art = Artifacts.ITEMS.get(id);
        if (art != null) return cachedStack(id, art);
        Identifier cand = id.contains(":") ? Identifier.tryParse(id) : Identifier.fromNamespaceAndPath("minecraft", id);
        if (cand != null && BuiltInRegistries.ITEM.containsKey(cand)) {
            Item it = BuiltInRegistries.ITEM.getValue(cand);
            if (it != null && it != Items.AIR) return cachedStack(id, it);
        }
        return ItemStack.EMPTY;
    }

    private ItemStack cachedStack(String id, Item item) {
        ItemStack existing = icons.get(id);
        if (existing != null) return existing;
        if (item == null || !item.builtInRegistryHolder().areComponentsBound()) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item);
        icons.put(id, stack);
        return stack;
    }

    private static int category(ServiceCatalogFrame.Entry e) {
        var item = Artifacts.ITEMS.get(e.id());
        if (item == null) return 3;
        return switch (item.ability()) {
            case BELL, BRIDGE, COMPASS, DIG, FARM, FOREST, HAMMER, MINER, PROSPECT, REPAIR, SHIFT, TORCH, VEIN, WIDE -> 1;
            case BELT, BLAST, BLINK, BOOST, CLOAK, DRAGON, DUTY, HELM, SCYTHE, TANK, TREASURY, WINGS -> 2;
            default -> 3;
        };
    }

    private void collectCatalog() {
        filtered = catalog.stream()
            .filter(e -> currencyTab.equalsIgnoreCase(e.currency()))
            .filter(e -> (section == 0 || section == category(e))
                && ServiceCatalogRules.matches(e.label() + " " + e.id(), search))
            .toList();
        listPage = ServiceUi.pageIndex(listPage, 0, filtered.size(), SHOP_ROWS);
    }

    private void showWebsite() {
        ConfirmLinkScreen.confirmLinkNow(this, ServiceCatalogRules.websiteUri(product == null ? null : product.id()));
    }

    private List<String> itemHints(String item) {
        var real = Artifacts.ITEMS.get(item);
        ItemStack stack = icon(item);
        if (real == null || stack.isEmpty()) return List.of();
        var out = new ArrayList<String>();
        real.appendHoverText(stack, Item.TooltipContext.EMPTY, TooltipDisplay.DEFAULT, c -> out.add(c.getString()), TooltipFlag.NORMAL);
        return out;
    }

    private void focus(Button b) { pendingFocus = b; }
    private void shopPager(int entries, int footerY) {
        btn(254, footerY, 30, "‹", () -> shopPage(-1)).active = listPage > 0;
        btn(296, footerY, 30, "›", () -> shopPage(1)).active = (listPage + 1) * SHOP_ROWS < entries;
    }
    private void shopPage(int step) {
        if (busy) return;
        listPage = ServiceUi.pageIndex(listPage, step, catalogPage() ? filtered.size() : pickups.size(), SHOP_ROWS);
        if (catalogPage()) repaintRows.forEach(Runnable::run);
        else rebuildWidgets();
    }
    private void returnToShop() {
        if (busy) return;
        product = null; chosen = ""; armed = false; buyArmed = false;
        rebuildWidgets();
        focus(shopFirst);
    }

    private final class InventoryRow extends Button {
        private ItemStack stack = ItemStack.EMPTY;
        private String rowTitle = "", status = "", cur = "";
        private boolean ready;
        InventoryRow(int top, Runnable task) {
            super(x + 14, y + top, W - 28, 22, Component.empty(), b -> task.run(), DEFAULT_NARRATION);
        }
        void bind(String name, String right, ItemStack icon, boolean ready, String cur) {
            this.rowTitle = name; this.status = right; this.stack = icon; this.ready = ready; this.cur = cur;
            setMessage(Component.literal(name + " " + right));
            visible = true; active = !busy;
        }
        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            int l = getX(), t = getY(), r = l + getWidth(), b = t + getHeight();
            boolean hot = active && (isHovered() || isFocused());
            int rowAccent = "CM".equals(cur) ? CM_PURPLE : accent;
            g.fill(l, t, r, b, hot ? rowAccent : RULE);
            g.fill(l + 1, t + 1, r - 1, b - 1, hot ? 0xff363429 : 0xff222521);
            // Recessed pixel-art item slot
            g.fill(l + 3, t + 2, l + 22, b - 2, INSET);
            g.outline(l + 3, t + 2, 19, b - t - 4, 0xff3c423d);
            if (!stack.isEmpty()) g.item(stack, l + 5, t + 3);
            else g.fill(l + 10, t + 9, l + 15, t + 13, IRON);

            g.text(font, fit(rowTitle, 178), l + 28, t + 7, PAPER);
            int rightX = r - 16;
            if ("AR".equals(cur) || "CM".equals(cur)) {
                g.blit(GuiPipeline.TEXTURED, "CM".equals(cur) ? TEX_COIN_CM : TEX_COIN_AR, rightX - 12, t + 5, 0f, 0f, 12, 12, 12, 12);
                rightX -= 15;
            }
            String right = fit(status, 86);
            int priceCol = "CM".equals(cur) ? CM_PURPLE : ready ? GOLD : MUTED;
            g.text(font, right, rightX - font.width(right), t + 7, priceCol);
            g.text(font, "›", r - 10, t + 7, hot ? rowAccent : MUTED);
        }
    }

    private void catalogWidgets() {
        boolean isCm = "CM".equals(currencyTab);
        accent = isCm ? CM_PURPLE : GOLD;
        set("Лавка посёлка", isCm ? "ВИТРИНА CM  ·  РЕЛИКВИИ" : "ВИТРИНА AR  ·  АРТЕФАКТЫ",
            "Покупка прямо в лавке или на сайте copimine.ru");

        // 3 clear top tabs: Витрина AR | Витрина CM | Выдача (N)
        if (isCm) {
            btn(14, 52, 98, "Витрина AR", () -> { currencyTab = "AR"; product = null; buyArmed = false; listPage = 0; rebuildWidgets(); });
        } else {
            btn(118, 52, 98, "Витрина CM", () -> { currencyTab = "CM"; product = null; buyArmed = false; listPage = 0; rebuildWidgets(); });
        }
        String pickLbl = pendingCount > 0 ? "Выдача (" + pendingCount + ")" : "Выдача";
        btn(222, 52, 104, pickLbl, this::toShop);

        collectCatalog();
        if (product != null) {
            boolean prodCm = "CM".equals(product.currency());
            long bal = prodCm ? cmBalance : arBalance;
            boolean canAfford = bal >= product.price() && product.price() > 0 && !icon(product.id()).isEmpty();
            btn(14, 204, 88, "← К витрине", this::returnToShop);
            Button buyBtn = btn(108, 204, 140,
                buyArmed ? "Подтвердить (−" + num(product.price()) + " " + product.currency() + ")"
                         : "Купить за " + num(product.price()) + " " + product.currency(),
                () -> {
                    if (!canAfford) {
                        hint = "Недостаточно " + product.currency() + " на балансе (" + num(bal) + ").";
                        return;
                    }
                    if (!buyArmed) {
                        buyArmed = true;
                        hint = "Нажмите ещё раз для подтверждения покупки.";
                        rebuildWidgets();
                    } else {
                        buyArmed = false;
                        request(SHOP_BUY, new PlayerMenu.Text(product.currency() + ":" + product.id()),
                            "cmshop buy " + product.currency().toLowerCase(Locale.ROOT) + " " + product.id());
                    }
                });
            buyBtn.active = canAfford;
            btn(254, 204, 72, "На сайте", this::showWebsite);
            return;
        }

        btn(14, 76, 118, "Раздел: " + SECTIONS.get(section) + " ›", () -> {
            section = (section + 1) % SECTIONS.size(); listPage = 0; rebuildWidgets();
        });
        finder = field(138, 76, 188, "Поиск предмета…", 48, search, input -> {
            search = input; listPage = 0; collectCatalog(); repaintRows.forEach(Runnable::run);
        });

        for (int i = 0; i < SHOP_ROWS; i++) {
            int n = i;
            var widget = addRenderableWidget(new InventoryRow(100 + 24 * i, () -> {
                int index = listPage * SHOP_ROWS + n;
                if (index >= filtered.size()) return;
                product = filtered.get(index);
                buyArmed = false;
                rebuildWidgets();
            }));
            actions.add(widget);
            if (i == 0) shopFirst = widget;
            repaintRows.add(() -> {
                int index = listPage * SHOP_ROWS + n;
                if (index >= filtered.size()) { widget.setVisible(false); widget.active = false; return; }
                var entry = filtered.get(index);
                widget.bind(entry.label(), num(entry.price()) + " " + entry.currency(), icon(entry.id()), true, entry.currency());
            });
        }
        btn(14, 204, 84, "В банк", this::toBank);
        var previous = btn(254, 204, 30, "‹", () -> shopPage(-1));
        var next = btn(296, 204, 30, "›", () -> shopPage(1));
        repaintRows.add(() -> {
            previous.active = !busy && listPage > 0;
            next.active = !busy && (listPage + 1) * SHOP_ROWS < filtered.size();
        });
        repaintRows.forEach(Runnable::run);
    }

    private void queueWidgets() {
        accent = GOLD;
        set("Лавка посёлка", "ВЫДАЧА ПОКУПОК, КУПЮР И ПОДАРКОВ", "AR-покупки, CM-реликвии, снятые купюры и выдачи администрации.");
        if (enhancedQueue()) {
            btn(14, 52, 98, "Витрина AR", () -> { currencyTab = "AR"; toCatalog(); });
            btn(118, 52, 98, "Витрина CM", () -> { currencyTab = "CM"; toCatalog(); });
        } else {
            btn(14, 52, 130, "В банк", this::toBank);
        }

        pickups = data.stream().map(enhancedQueue() ? ServiceCatalogRules.Pickup::decode : ServiceCatalogRules.Pickup::decodeLegacy).toList();
        var selected = selectedPickup();
        if (selected != null) {
            btn(14, 204, 152, "← К списку выдачи", this::returnToShop);
            var claim = btn(174, 204, 152, armed ? "Подтвердить выдачу" : "Забрать в инвентарь", () -> {
                if (!selected.available() || !ServiceUi.order(selected.id())) return;
                if (!armed) { armed = true; rebuildWidgets(); focus(actions.getLast()); }
                else request(SHOP_CLAIM, new PlayerMenu.Text(selected.id()), "cmshop claim " + selected.id());
            });
            claim.active = selected.available() && ServiceUi.order(selected.id());
            return;
        }
        btn(14, 204, 88, "В банк", this::toBank);
        btn(108, 204, 102, "Обновить", this::toShop);
        for (int i = 0; i < SHOP_ROWS && listPage * SHOP_ROWS + i < pickups.size(); i++) {
            var order = pickups.get(listPage * SHOP_ROWS + i);
            var widget = addRenderableWidget(new InventoryRow(78 + 25 * i, () -> {
                if (order.id().isEmpty()) return;
                chosen = order.id(); armed = false; rebuildWidgets(); focus(actions.get(1));
            }));
            String badgeCur = order.label().startsWith("[CM]") ? "CM" : order.item().equals("ar_note") ? "AR" : "";
            widget.bind(order.label(), order.available() ? "Готово" : "Сверка", icon(order.item()), order.available(), badgeCur);
            if (order.id().isEmpty()) widget.active = false;
            actions.add(widget);
            if (i == 0) shopFirst = widget;
        }
        shopPager(pickups.size(), 204);
    }

    private ServiceCatalogRules.Pickup selectedPickup() {
        return chosen.isEmpty() ? null : pickups.stream().filter(o -> o.id().equals(chosen)).findFirst().orElse(null);
    }

    private void bankWidgets() {
        accent = GREEN;
        set("Банк посёлка", "РАСЧЁТНЫЙ ТЕРМИНАЛ  ·  AR & CM",
            noteTab ? "1 АР в руке = 1 АР на счёте. Без комиссии." : "Перевод AR сначала откроет окно подтверждения.");
        btn(14, 114, 86, noteTab ? "Перевод AR" : "Купюры AR", () -> { noteTab = !noteTab; hint = ""; rebuildWidgets(); });
        btn(106, 114, 68, "История", () -> request(BANK_HISTORY, "cmeco history"));
        btn(180, 114, 56, "Топ", () -> request(BANK_TOP, "cmeco top"));
        btn(242, 114, 84, "В Лавку", this::toShop);

        if (noteTab) {
            field(174, 166, 152, "Сумма снятия AR", 7, withdrawAmount, v -> withdrawAmount = v);
            btn(14, 165, 150, "Забрать готовую купюру", () -> {
                if (grant == null) { hint = "Откройте банковский терминал в мире."; return; }
                request(BANK_PICKUP, "");
            });
            btn(14, 202, 150, "Внести купюру из руки", () -> request(BANK_DEPOSIT, "cmeco deposit"));
            btn(174, 202, 152, "Снять купюру", () -> {
                if (ServiceUi.amount(withdrawAmount, 1_000_000L))
                    request(BANK_WITHDRAW, new PlayerMenu.Amount(Long.parseLong(withdrawAmount)), "cmeco withdraw " + withdrawAmount);
                else hint = "Сумма снятия: от 1 до 1 000 000 AR.";
            });
        } else {
            var playerName = field(14, 166, 134, "Ник получателя", 16, recipient, v -> recipient = v);
            btn(152, 166, 22, "›", () -> {
                var connection = minecraft.getConnection();
                if (connection == null || minecraft.player == null) return;
                var names = connection.getOnlinePlayers().stream().map(p -> p.getProfile())
                    .filter(p -> !p.id().equals(minecraft.player.getUUID()))
                    .map(p -> p.name()).filter(ServiceUi::nickname).sorted(String.CASE_INSENSITIVE_ORDER).toList();
                if (names.isEmpty()) { hint = "Других игроков в сети нет. Введите ник вручную."; return; }
                playerName.setValue(names.get((names.indexOf(recipient) + 1) % names.size()));
                hint = "Выбран игрок онлайн. Проверьте ник перед переводом.";
            }).setTooltip(Tooltip.create(Component.literal("Выбрать игрока онлайн")));
            field(180, 166, 146, "Сумма перевода AR", 10, amount, v -> amount = v);
            btn(14, 202, 150, "Внести купюру из руки", () -> request(BANK_DEPOSIT, "cmeco deposit"));
            btn(174, 202, 152, "Проверить перевод", () -> {
                if (!ServiceUi.nickname(recipient) || !ServiceUi.amount(amount, 1_000_000_000L)) {
                    hint = "Нужны ник и сумма от 1 до 1 000 000 000 AR."; return;
                }
                request(BANK_DRAFT, new PlayerMenu.Transfer(recipient, Long.parseLong(amount)), "cmeco payname " + recipient + " " + amount);
            });
        }
    }

    private void nav(String left, String right, Runnable a, Runnable b) {
        btn(14, 202, 152, left, a); btn(174, 202, 152, right, b);
    }
    private void closeOnly() { btn(14, 202, W - 28, "Закрыть", this::onClose); }
    private void set(String t, String s, String h) { title = t; subtitle = s; hint = h; }
    private void wrap(String s) { text = ServiceUi.wrap(s, 120, v -> font.plainSubstrByWidth(v, W - 48)); }
    private Button confirmation(String label, Action action, String command, String token) {
        Button button = btn(174, 202, 152, label, () -> {
            if (secondsRemaining() <= 0 || !ServiceUi.token(token)) return;
            if (action == null) sendStaff(command + token);
            else request(action, new PlayerMenu.Token(UUID.fromString(token)), command + token);
        });
        button.active = ServiceUi.token(token) && secondsRemaining() > 0;
        expiring = button;
        return button;
    }
    private long secondsRemaining() {
        long limit = page.equals("cash") ? 45 : 30;
        return Math.max(0, limit - (System.nanoTime() - opened) / 1_000_000_000L);
    }
    @Override
    public void tick() {
        super.tick();
        if (pendingFocus != null) {
            Button target = pendingFocus; pendingFocus = null;
            if (target.active && target.isVisible() && children().contains(target)) setInitialFocus(target);
        }
        if (expiring != null && secondsRemaining() == 0) expiring.active = false;
    }

    @Override
    protected void init() {
        x = (width - W) / 2; y = (height - H) / 2;
        actions.clear(); text = List.of(); expiring = null;
        repaintRows.clear(); finder = null; shopFirst = null; pendingFocus = null;
        Button close = btn(W - 32, 15, 20, "×", this::onClose); actions.remove(close);
        switch (page) {
            case "bank" -> bankWidgets();
            case "catalog" -> catalogWidgets();
            case "cash" -> {
                accent = GREEN;
                set("Снять " + row(0), "БАНК  ·  ПОДТВЕРЖДЕНИЕ", "Купюра поступит в свободный слот инвентаря.");
                text = List.of("Списание со счёта: " + row(0), "Номинал купюры: " + row(0), "Комиссия: 0 АР.");
                btn(14, 202, 152, "В банк", this::toBank);
                confirmation("Подтвердить снятие", BANK_CASH, "cmeco cash ", row(1));
            }
            case "orders", "orderItems" -> queueWidgets();
            case "shop" -> {
                set("Лавка посёлка", "ВЫДАЧА ПОКУПОК И КУПЮР", "Лавка выдаёт предметы с сайта и из каталога.");
                text = data;
                btn(14, 152, 86, "В банк", this::toBank);
                nav("Обновить", "Забрать следующий", this::toShop, () -> sendStaff("cmshop claim"));
                actions.getLast().active = data.stream().anyMatch(s -> !s.startsWith("Покупок к получению") && !s.startsWith("Нужна сверка"));
            }
            case "bankHistory", "bankTop" -> {
                accent = GREEN;
                set(page.equals("bankHistory") ? "История операций AR" : "Топ счетов посёлка",
                    "БАНК  ·  " + (page.equals("bankHistory") ? "ПОСЛЕДНИЕ ОПЕРАЦИИ" : "ТОП БАЛАНСОВ"),
                    page.equals("bankHistory") ? "Справа указан остаток после операции." : "Показаны только активные счета.");
                text = data;
                nav("В банк", "Обновить", this::toBank, () -> request(
                    page.equals("bankHistory") ? BANK_HISTORY : BANK_TOP,
                    page.equals("bankHistory") ? "cmeco history" : "cmeco top"));
            }
            case "issue", "confirm" -> {
                boolean admin = page.equals("issue");
                boolean debit = admin && row(1).startsWith("-");
                accent = debit ? WARN : GREEN;
                set(admin ? (debit ? "Списание AR" : "Начисление AR") : "Подтвердить перевод",
                    admin ? "АДМИНИСТРИРОВАНИЕ СЧЁТА" : "БАНК  ·  ПЕРЕВОД",
                    admin ? "Изменение останется в журнале." : "Подтвердите только если ник и сумма верны.");
                text = admin
                    ? List.of("Игрок: " + row(0), "Изменение: " + row(1) + " AR", "UUID: " + row(3))
                    : List.of("Получатель: " + row(0), "К списанию: " + row(1) + " AR");
                btn(14, 202, 152, "Отмена", admin ? this::onClose : this::toBank);
                confirmation(admin ? (debit ? "Списать" : "Начислить") : "Перевести",
                    admin ? null : BANK_CONFIRM, admin ? "cmeco approve " : "cmeco confirm ", row(2));
            }
            case "bankCashReceipt" -> {
                accent = GREEN;
                set("Купюра выдана", "БАНК  ·  КВИТАНЦИЯ", "Передайте купюру игроку или внесите её в банк.");
                String id = row(1);
                text = List.of("Номинал: " + row(0), "Номер выдачи: " + id);
                nav("В банк", "Копировать номер", this::toBank,
                    () -> { if (!id.isEmpty()) { minecraft.keyboardHandler.setClipboard(id); hint = "Номер скопирован."; } });
            }
            case "receipt", "pickupReceipt" -> {
                boolean bank = page.equals("receipt"); accent = GREEN;
                set(bank ? "Перевод принят" : "Предмет получен",
                    bank ? "БАНК  ·  КВИТАНЦИЯ" : "ЛАВКА  ·  КВИТАНЦИЯ", "Номер можно скопировать для проверки.");
                String id = row(bank ? 0 : 1);
                text = bank ? List.of("Получатель: " + row(1), "Сумма: " + row(2) + " AR", "Операция: " + id)
                            : List.of("Предмет: " + row(0), "Выдача: " + id);
                nav(bank ? "В банк" : "В лавку", "Копировать номер", bank ? this::toBank : this::toCatalog,
                    () -> { if (!id.isEmpty()) { minecraft.keyboardHandler.setClipboard(id); hint = "Номер скопирован."; } });
            }
            case "serviceNotice" -> {
                accent = GOLD;
                set("Ответ службы", "БАНК И ЛАВКА", "Если результат не ясен, проверьте историю.");
                wrap(row(1));
                if (row(0).equals("admin")) closeOnly();
                else nav("В банк", "В лавку", this::toBank, this::toCatalog);
            }
            case "vote" -> {
                accent = CM_PURPLE;
                int i = nonnegative(row(1)), n = nonnegative(row(2));
                set(n > 0 ? row(3) : "Выборы посёлка", row(0) + (n > 0 ? "  •  " + (i + 1) + " / " + n : ""),
                    row(6).isBlank() ? (n > 0 ? "Листайте кандидатов по карточкам." : "Список кандидатов пока пуст.") : row(6));
                if (!row(10).isBlank()) hint = row(10);
                if (!row(4).isBlank()) wrap(row(4).replaceAll("[\\p{Cntrl}§]", " "));
                if (!row(12).isBlank()) {
                    var withTally = new ArrayList<String>(); withTally.add(row(12)); withTally.addAll(text); text = withTally;
                }
                btn(14, 148, 74, "Итоги", () -> request(ELECTION_RESULTS, "cmelection results"));
                if (row(11).equals("1")) btn(94, 148, 108, withdrawArmed ? "Подтвердить" : "Снять заявку", () -> {
                    if (withdrawArmed) request(ELECTION_WITHDRAW, "cmelection withdraw");
                    else { withdrawArmed = true; rebuildWidgets(); hint = "Подтвердите снятие заявки."; }
                });
                String mode = modern ? row(8) : switch (row(7)) { case "APPLICATIONS" -> "apply"; case "CAMPAIGN" -> "edit"; default -> "browse"; };
                if ("apply".equals(mode) || "edit".equals(mode)) {
                    boolean apply = "apply".equals(mode), law = row(7).equals("PRESIDENT");
                    field(14, 173, W - 28, law ? "Заголовок | текст закона" : "Ваша программа", law ? 415 : 800, program, s -> { program = s; armed = false; });
                    btn(14, 202, W - 28, law ? "Передать закон комиссии" : apply ? "Подать заявку" : "Сохранить программу", () -> {
                        if (law) {
                            int bar = program.indexOf('|');
                            if (bar < 1 || program.substring(0, bar).strip().length() < 4 || program.substring(0, bar).strip().length() > 50
                                || program.substring(bar + 1).strip().length() < 10 || program.substring(bar + 1).strip().length() > 360) {
                                hint = "Заголовок 4–50 букв | текст 10–360 знаков."; return;
                            }
                            if (!armed) { armed = true; hint = "Проверьте текст и нажмите ещё раз."; return; }
                        }
                        if (program.isBlank()) { hint = "Напишите программу перед отправкой."; return; }
                        try {
                            request(apply ? ELECTION_APPLY : ELECTION_PROGRAM, new PlayerMenu.Text(program),
                                "cmelection " + (apply ? "apply " : "program ") + program);
                        } catch (IllegalArgumentException ex) { hint = "Используйте обычный текст, не больше 800 символов."; }
                    });
                } else {
                    btn(14, 202, 40, "‹", () -> browse(i - 1)).active = i > 0;
                    btn(W - 54, 202, 40, "›", () -> browse(i + 1)).active = i + 1 < n;
                    String key = row(5);
                    if (key.matches("[0-9]+-[0-9]+-[a-f0-9-]{36}")) btn(60, 202, W - 120, armed ? "За " + row(3) + "?" : "Опустить бюллетень", () -> {
                        if (armed) request(ELECTION_BALLOT, new PlayerMenu.Text(key), "cmelection ballot " + key);
                        else { armed = true; rebuildWidgets(); hint = "Подтвердите голос за " + row(3) + "."; }
                    });
                    else btn(60, 202, W - 120, "Обновить", () -> browse(i));
                }
            }
            case "offline" -> { accent = WARN; set("Служба недоступна", "COPIMINE", "Повторите запрос позже."); wrap(row(0)); closeOnly(); }
            case "lab" -> {
                accent = 0xffe6aa73; set(row(0), "АЛХИМИЯ  ·  РЕЗУЛЬТАТ", row(1));
                if (data.size() > 3) text = data.subList(2, data.size() - 1);
                btn(14, 202, W - 28, "Новая смесь", () -> request(LAB_OPEN, "cmlab"));
            }
            default -> { set("Игровые службы", "COPIMINE", ""); wrap(row(0)); closeOnly(); }
        }
        pagination();
        if (busy) actions.forEach(b -> b.active = false);
    }

    private void browse(int i) { if (i >= 0 && i <= 10000) request(ELECTION_BROWSE, new PlayerMenu.Index(i), "cmelection menu " + i); }
    private static int nonnegative(String s) { try { return Math.max(0, Integer.parseInt(s)); } catch (NumberFormatException e) { return 0; } }

    private void frame(GuiGraphicsExtractor g) {
        g.fill(x - 3, y - 3, x + W + 3, y + H + 3, 0xa8000000);
        // Blit our crisp 340x248 pixel-art GUI panel texture!
        Identifier bgTex = isBankTheme() ? TEX_BANK_BG : TEX_SHOP_BG;
        g.blit(GuiPipeline.TEXTURED, bgTex, x, y, 0f, 0f, W, H, W, H);

        // Pixel-art header emblem (24x24)
        Identifier emblem = isBankTheme() ? TEX_BANK_EMBLEM
            : queuePage() ? TEX_CRATE_EMBLEM
            : ("CM".equals(currencyTab) && catalogPage()) ? TEX_CM_EMBLEM : TEX_SHOP_EMBLEM;
        g.blit(GuiPipeline.TEXTURED, emblem, x + 14, y + 14, 0f, 0f, 24, 24, 24, 24);

        g.text(font, fit(title, 185), x + 44, y + 15, PAPER);
        g.text(font, fit(subtitle, 195), x + 44, y + 28, accent);

        // Live AR & CM currency pills in Lavka header
        if (catalogPage()) {
            drawBalancePill(g, x + W - 134, y + 14, TEX_COIN_AR, num(arBalance) + " AR", GREEN);
            drawBalancePill(g, x + W - 134, y + 28, TEX_COIN_CM, num(cmBalance) + " CM", CM_PURPLE);
        }
    }

    private void drawBalancePill(GuiGraphicsExtractor g, int px, int py, Identifier coin, String txt, int color) {
        int pw = Math.max(92, font.width(txt) + 22);
        g.fill(px, py, px + pw, py + 12, 0xcc111518);
        g.outline(px, py, pw, 12, 0xff344149);
        g.blit(GuiPipeline.TEXTURED, coin, px + 3, py + 1, 0f, 0f, 10, 10, 10, 10);
        g.text(font, txt, px + 16, py + 2, color);
    }

    private void bankDraw(GuiGraphicsExtractor g) {
        // Account card with AR & CM balances side-by-side
        g.fill(x + 14, y + 52, x + W - 14, y + 108, RULE);
        g.fill(x + 15, y + 53, x + W - 15, y + 107, INSET);
        boolean frozen = row(0).contains("заморожен"), known = !row(0).isBlank();
        String balance = known ? row(0).split(" • ", 2)[0] : "Нет ответа";

        // Left: AR Account + pixel-art AR coin
        g.fill(x + 22, y + 59, x + 46, y + 83, 0xff1c2b26);
        g.outline(x + 22, y + 59, 24, 24, 0xff2b5c47);
        g.blit(GuiPipeline.TEXTURED, TEX_COIN_AR, x + 26, y + 63, 0f, 0f, 16, 16, 16, 16);
        g.text(font, "Счёт AR", x + 52, y + 60, MUTED);
        g.text(font, fit(balance, 120), x + 52, y + 72, known && !frozen ? GREEN : PAPER);

        // Right: CM Balance + pixel-art CM coin
        g.fill(x + 186, y + 59, x + 210, y + 83, 0xff251c33);
        g.outline(x + 186, y + 59, 24, 24, 0xff5a3d80);
        g.blit(GuiPipeline.TEXTURED, TEX_COIN_CM, x + 190, y + 63, 0f, 0f, 16, 16, 16, 16);
        g.text(font, "Баланс CM", x + 216, y + 60, MUTED);
        g.text(font, num(cmBalance) + " CM", x + 216, y + 72, CM_PURPLE);

        // Status & inventory notes line
        g.fill(x + 22, y + 88, x + W - 22, y + 89, RULE);
        if (!row(1).isBlank()) g.text(font, fit(row(1), 210), x + 22, y + 94, PAPER);
        String state = frozen ? "Заморожен" : known ? "Активен" : "Оффлайн";
        g.text(font, state, x + W - 22 - font.width(state), y + 94, frozen ? WARN : known ? GREEN : MUTED);

        // Section label above transfer / withdraw form
        g.text(font, noteTab ? "Операции с купюрами AR" : "Перевод AR другому игроку", x + 14, y + 140, GOLD);
        if (noteTab) {
            var waiting = row(2);
            if (waiting.matches("[0-9]{1,19}") && !waiting.equals("0"))
                g.text(font, fit("Готовых купюр: " + waiting, 150), x + 14, y + 188, GREEN);
            g.text(font, "Сумма снятия", x + 174, y + 154, PAPER);
        } else {
            g.text(font, "Получатель", x + 14, y + 154, PAPER);
            g.text(font, "Сумма AR", x + 180, y + 154, PAPER);
            if (!recipient.isBlank() && ServiceUi.nickname(recipient) && ServiceUi.amount(amount, 1_000_000_000L))
                g.text(font, fit("→ " + recipient + "  (" + amount + " AR, комиссия 0)", 300), x + 14, y + 188, GREEN);
        }
    }

    private void activeTab(GuiGraphicsExtractor g, int left, int width, String label, int col) {
        g.fill(x + left, y + 52, x + left + width, y + 71, 0xff2f2d24);
        g.outline(x + left, y + 52, width, 19, col);
        g.fill(x + left + 1, y + 69, x + left + width - 1, y + 71, col);
        g.text(font, label, x + left + (width - font.width(label)) / 2, y + 58, PAPER);
    }

    private void detail(GuiGraphicsExtractor g, String name, ItemStack icon, String status, boolean good, String cur, List<String> lines) {
        g.fill(x + 14, y + 76, x + W - 14, y + 196, RULE);
        g.fill(x + 15, y + 77, x + W - 15, y + 195, INSET);
        g.fill(x + 22, y + 84, x + 54, y + 116, IRON);
        g.fill(x + 23, y + 85, x + 53, y + 115, 0xff242622);
        if (!icon.isEmpty()) g.item(icon, x + 30, y + 92);
        var names = ServiceUi.wrap(name, 2, v -> font.plainSubstrByWidth(v, 240));
        for (int i = 0; i < names.size(); i++) g.text(font, fit(names.get(i), 240), x + 62, y + 86 + i * 11, PAPER);

        int statusX = x + 62;
        if ("AR".equals(cur) || "CM".equals(cur)) {
            g.blit(GuiPipeline.TEXTURED, "CM".equals(cur) ? TEX_COIN_CM : TEX_COIN_AR, statusX, y + 108, 0f, 0f, 12, 12, 12, 12);
            statusX += 16;
        }
        g.text(font, fit(status, 224), statusX, y + 110, "CM".equals(cur) ? CM_PURPLE : good ? GOLD : WARN);
        g.fill(x + 22, y + 125, x + W - 22, y + 126, RULE);
        int dy = 132;
        for (String paragraph : lines) {
            var wrapped = ServiceUi.wrap(paragraph, 5, v -> font.plainSubstrByWidth(v, W - 48));
            for (String line : wrapped) {
                if (dy > 184) return;
                g.text(font, line, x + 22, y + dy, MUTED);
                dy += 11;
            }
        }
    }

    private void shopDraw(GuiGraphicsExtractor g) {
        if (catalogPage()) {
            boolean isCm = "CM".equals(currencyTab);
            if (isCm) activeTab(g, 118, 98, "Витрина CM", CM_PURPLE);
            else activeTab(g, 14, 98, "Витрина AR", GOLD);

            if (product != null) {
                ItemStack stack = icon(product.id());
                var lines = new ArrayList<>(itemHints(product.id()));
                if (stack.isEmpty()) lines.add("Предмет не распознан этой версией мода.");
                else lines.add("После покупки предмет выдастся сразу в свободный слот или будет ждать во вкладке «Выдача».");
                detail(g, product.label(), stack, num(product.price()) + " " + product.currency(),
                    !stack.isEmpty(), product.currency(), lines);
            } else {
                g.text(font, "Показано: " + filtered.size(), x + 106, y + 210, MUTED);
                if (filtered.isEmpty()) {
                    g.text(font, catalog.isEmpty() ? "Каталог пуст" : "Ничего не найдено по фильтру", x + 22, y + 120, PAPER);
                }
            }
        } else {
            if (enhancedQueue()) activeTab(g, 222, 104, "Выдача", GOLD);
            var selected = selectedPickup();
            if (selected != null) {
                boolean note = selected.item().equals("ar_note");
                String cur = selected.label().startsWith("[CM]") ? "CM" : note ? "AR" : "";
                detail(g, selected.label(), icon(selected.item()),
                    selected.available() ? "Готово к получению" : "Требуется сверка",
                    selected.available(), cur,
                    selected.available()
                        ? List.of(
                            note ? "Снятые AR выдаются защищённой купюрой." : "Предмет оплачен или выдан администрацией.",
                            "Освободите хотя бы один слот в инвентаре.",
                            armed ? "Нажмите «Подтвердить выдачу» для получения." : "После получения отобразится номер квитанции.")
                        : List.of("Запись сохранена, но предмет временно недоступен.", "Проверьте статус на сайте copimine.ru."));
            } else if (pickups.isEmpty()) {
                g.fill(x + 14, y + 80, x + W - 14, y + 184, INSET);
                g.text(font, "Ожидающих посылок, CM-реликвий и купюр нет.", x + 26, y + 122, MUTED);
            }
        }
        if (product == null && selectedPickup() == null) {
            int n = catalogPage() ? filtered.size() : pickups.size();
            if (n > 0) g.text(font, (listPage + 1) + "/" + ((n - 1) / SHOP_ROWS + 1), x + 286, y + 195, MUTED);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE && !busy && (product != null || selectedPickup() != null)) {
            returnToShop(); return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        if (page.equals("bank")) bankDraw(g);
        else if (catalogPage() || queuePage()) shopDraw(g);
        else {
            g.fill(x + 14, y + 52, x + W - 14, y + 144, INSET);
            g.outline(x + 14, y + 52, W - 28, 92, RULE);
            for (int i = 0; i < PER_PAGE && listPage * PER_PAGE + i < text.size(); i++) {
                int t = y + 55 + i * 17;
                if ((i & 1) == 0) g.fill(x + 16, t, x + W - 16, t + 16, 0xff21282d);
                g.text(font, fit(text.get(listPage * PER_PAGE + i), W - 44), x + 22, t + 4, PAPER);
            }
            if (count() == 0) g.text(font, page.equals("bankHistory") ? "Операций пока нет."
                : page.equals("vote") ? "Нет опубликованной программы." : "Нет данных для этого раздела.", x + 22, y + 66, MUTED);
            if (count() > PER_PAGE) g.text(font, (listPage + 1) + "/" + ((count() - 1) / PER_PAGE + 1), x + 266, y + 154, MUTED);
            if (expiring != null) g.text(font, secondsRemaining() == 0 ? "Срок истёк" : secondsRemaining() + " с до истечения",
                x + 22, y + 154, secondsRemaining() == 0 ? WARN : GOLD);
        }
        if (busy) {
            boolean late = System.nanoTime() - busySince > 12_000_000_000L;
            g.text(font, late ? "Нет ответа: нажмите Esc и проверьте историю." : "Ждём ответ сервера…", x + 14, y + H - 15, late ? WARN : GOLD);
        } else {
            g.text(font, fit(hint, W - 28), x + 14, y + H - 15, MUTED);
        }
        super.extractRenderState(g);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
