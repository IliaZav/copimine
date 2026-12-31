package me.copimine.client.admin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * R131 Upgraded Workshop UI Base for CopiMine's In-Game Admin Hub (/admin) and Dungeon Editor (/cmdungeon editor).
 *
 * New in R131:
 *  - Z-layered floating Dropdown Menus (dropdownBtn / openDropdown) with active checkmarks, group headers,
 *    scrollable viewport, click-outside & Esc dismissal, and full click/scroll capture
 *  - Clickable Breadcrumb trail & unified Top Navigation Chrome (Back/Forward + Quick-Jump + Refresh)
 *  - Mouse4 / Mouse5 and Alt+Left / Alt+Right back/forward history hooks + Ctrl+F search focus
 *  - Toggle chips & section pills for dense yet readable technical editors
 */
public abstract class WorkshopScreen extends Screen {
    protected static final int PAPER = 0xff10171e, RAIL = 0xff0b1016, CARD = 0xff151f28,
        LINE = 0xff2b3b47, WHITE = 0xffedf5f5, DIM = 0xff9bb0be,
        GREEN = 0xff62e2b8, GOLD = 0xffffc776, RED = 0xffff8f94, BLUE = 0xff7cc4ff,
        PURPLE = 0xffc49bff, ACTIVE = 0xff18473f;

    protected int left, top, w, h, x, y, wide, bottom, scroll, limit, caret;
    protected GuiGraphicsExtractor g;
    protected EditBox input;
    private String toast = "", hover = "", question = "";
    private long until, deadline;
    private int tone;
    private Runnable pending;

    private record Hit(int x, int y, int w, int h, Runnable fn) {}
    private final List<Hit> hits = new ArrayList<>();

    // Floating z-layered dropdown state
    public record DropOption(String label, String detail, int color, boolean active, boolean header, Runnable onPick) {
        public static DropOption item(String label, String detail, int color, boolean active, Runnable onPick) {
            return new DropOption(label, detail, color, active, false, onPick);
        }
        public static DropOption item(String label, boolean active, Runnable onPick) {
            return new DropOption(label, label, active ? GREEN : WHITE, active, false, onPick);
        }
        public static DropOption section(String title) {
            return new DropOption(title, "", GOLD, false, true, null);
        }
    }

    private record ActiveDropdown(int ax, int ay, int aw, List<DropOption> options, int scroll) {}
    private ActiveDropdown openDrop = null;
    private int dropRenderX, dropRenderY, dropRenderW, dropRenderH, dropVisibleRows, dropMaxScroll;
    private static final int DROP_ROW_H = 18;
    private static final int DROP_MAX_ROWS = 11;

    // Clickable breadcrumb item
    public record Crumb(String label, Runnable onClick) {}

    protected WorkshopScreen(String title) { super(Component.literal(title)); }
    protected abstract void controls();
    protected abstract void content();
    protected abstract String heading();
    protected abstract String caption();
    protected abstract void navigate(int delta);
    protected abstract void menu();

    /** Override in subclasses to support Mouse4/Mouse5 and Alt+Left/Alt+Right navigation. */
    protected void onHistoryBack() {}
    protected void onHistoryForward() {}
    protected List<Crumb> breadcrumbs() { return List.of(); }

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        super.init();
        w = Math.min(width - 10, 940);
        h = Math.min(height - 10, 530);
        left = (width - w) / 2;
        top = (height - h) / 2;
        x = left + (w >= 480 ? 124 : 40);
        wide = left + w - 10 - x;
        y = top + 36;
        bottom = top + h - 25;
        openDrop = null;
        reset();
    }

    protected final void reset() {
        clearWidgets();
        input = null;
        pending = null;
        openDrop = null;
        hits.clear();
        limit = 0;
        scroll = 0;
        controls();
    }

    protected final void closeDropdown() { openDrop = null; }
    protected final boolean hasOpenDropdown() { return openDrop != null; }

    protected final void openDropdown(int anchorX, int anchorY, int anchorW, List<DropOption> options) {
        if (options == null || options.isEmpty()) {
            openDrop = null;
            return;
        }
        int initScroll = 0;
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).active() && i >= DROP_MAX_ROWS) {
                initScroll = Math.max(0, i - 2);
                break;
            }
        }
        openDrop = new ActiveDropdown(anchorX, anchorY, Math.max(anchorW, 165), List.copyOf(options), initScroll);
        if (input != null) input.setFocused(false);
    }

    /** Renders a styled dropdown trigger button with down-arrow indicator and opens a floating menu on click. */
    protected void dropdownBtn(int a, int b, int width, int height, String label, String tip, int color, List<DropOption> options) {
        boolean isThisOpen = openDrop != null && openDrop.ax() == a && openDrop.ay() == b + height + 1;
        String shown = label.endsWith("▾") || label.endsWith("▴") ? label : label + (isThisOpen ? " ▴" : " ▾");
        btn(a, b, width, height, shown, tip, isThisOpen ? GREEN : color, () -> {
            if (isThisOpen) openDrop = null;
            else openDropdown(a, b + height + 1, Math.max(width, 180), options);
        });
    }

    /** Renders a clean on/off checkbox chip. */
    protected void toggleChip(int a, int b, int width, int height, String label, String tip, boolean checked, Runnable onToggle) {
        String mark = checked ? "[✓] " : "[ ] ";
        btn(a, b, width, height, mark + label, tip, checked ? GREEN : DIM, onToggle);
    }

    protected final void field(String hint, String value, int length, Consumer<String> onChange) {
        input = new EditBox(font, x, y, wide, 17, Component.literal(hint));
        input.setHint(Component.literal(hint));
        input.setMaxLength(length);
        input.setValue(value == null ? "" : value);
        input.setResponder(s -> { scroll = 0; pending = null; onChange.accept(s); });
        addRenderableWidget(input);
    }

    public void showToast(boolean ok, String message) {
        toast = message == null ? "" : message.replace('\n', ' ');
        tone = ok ? GREEN : RED;
        until = System.currentTimeMillis() + 7000;
    }

    protected void ask(String title, Runnable run) {
        openDrop = null;
        question = title;
        pending = run;
        deadline = System.currentTimeMillis() + 12000;
        hits.clear();
        if (input != null) input.setFocused(false);
    }

    protected String fit(String s, int width) {
        if (width <= 0 || s == null) return "";
        if (font.width(s) <= width) return s;
        return font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
    }

    protected void text(String s, int a, int b, int space, int color) { g.text(font, fit(s, space), a, b, color); }
    protected void area(int a, int b, int width, int height, int color) { g.fill(a, b, a + width, b + height, color); }
    protected void registerHit(int a, int b, int width, int height, Runnable run) {
        if (run != null) hits.add(new Hit(a, b, width, height, run));
    }
    protected void setHoverTip(String tip) { if (tip != null && !tip.isEmpty()) hover = tip; }

    /** Draws a subtle straight pixel line (Bresenham) for 2D blueprint logic wiring arrows. */
    protected void drawLine(int x0, int y0, int x1, int y1, int color, boolean dashed) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx - dy, step = 0;
        int cx = x0, cy = y0;
        int guard = 0;
        while (guard++ < 2000) {
            if (!dashed || (step % 6) < 4) g.fill(cx, cy, cx + 1, cy + 1, color);
            if (cx == x1 && cy == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; cx += sx; }
            if (e2 < dx) { err += dx; cy += sy; }
            step++;
        }
    }

    protected void btn(int a, int b, int width, int height, String label, String tip, int color, Runnable run) {
        boolean over = openDrop == null && pending == null
            && g.mouseX() >= a && g.mouseX() < a + width && g.mouseY() >= b && g.mouseY() < b + height;
        int base = color == GREEN ? ACTIVE
            : color == RED ? 0xff46252c
            : color == GOLD ? 0xff403425
            : color == BLUE ? 0xff1c3448
            : color == PURPLE ? 0xff312347
            : 0xff1e2b37;
        area(a, b, width, height, run == null ? 0xff171f27 : over ? 0xff2f4250 : base);
        g.outline(a, b, width, height, over && run != null ? color : 0x5530404b);
        if (over) hover = tip == null ? label : tip;
        String shown = fit(label, width - 8);
        text(shown, a + (width - font.width(shown)) / 2, b + (height - 8) / 2, width - 5, run == null ? 0xff6e7b86 : color);
        if (run != null) hits.add(new Hit(a, b, width, height, run));
    }

    protected void pill(int a, int b, String label, int color) {
        int pw = Math.min(wide, font.width(label) + 12);
        int bg = color == GREEN ? 0xff153a33
            : color == RED ? 0xff3d1f26
            : color == GOLD ? 0xff3a2f1d
            : color == BLUE ? 0xff182f42
            : color == PURPLE ? 0xff2b1f40
            : 0xff1c2732;
        area(a, b, pw, 14, bg);
        g.outline(a, b, pw, 14, 0x66000000 | (color & 0xffffff));
        text(label, a + 6, b + 3, pw - 10, color);
    }

    protected void sectionHeader(String title, String badge, int color) {
        text(title, x + 1, caret + 2, wide - 130, color);
        if (badge != null && !badge.isEmpty()) {
            int bw = font.width(badge);
            text(badge, x + wide - bw - 2, caret + 2, bw + 4, DIM);
        }
        area(x, caret + 12, wide, 1, 0x662b3b47);
        caret += 16;
    }

    protected void nav(int index, int total, Item icon, String label, boolean on, Runnable run) {
        int stride = Math.min(31, (h - 33) / Math.max(1, total));
        int a = left + 5, b = top + 28 + index * stride, sw = x - left - 13;
        boolean over = openDrop == null && pending == null
            && g.mouseX() >= a && g.mouseX() < a + sw && g.mouseY() >= b && g.mouseY() < b + stride - 2;
        if (on || over) area(a, b, sw, stride - 2, on ? ACTIVE : 0xff1e2c37);
        if (on) area(a, b, 2, stride - 2, GREEN);
        if (over) hover = label;
        g.item(new ItemStack(icon), a + 5, b + (stride - 18) / 2);
        if (sw > 52) text(label, a + 25, b + (stride - 10) / 2, sw - 28, on ? GREEN : WHITE);
        hits.add(new Hit(a, b, sw, stride - 2, run));
    }

    /** Unified top navigation bar: Back / Forward (with history tips), Quick-Jump dropdown, and Refresh. */
    protected void navBar(boolean canBack, String backTip, Runnable onBack,
                          boolean canForward, String fwdTip, Runnable onForward,
                          String quickLabel, List<DropOption> quickOptions,
                          Runnable onRefresh) {
        int bw = Math.min(82, Math.max(54, (wide - 20) / 6));
        int qx = x + (bw + 4) * 2;
        int refW = onRefresh != null ? 88 : 0;
        int qw = Math.min(176, Math.max(96, wide - (bw + 4) * 2 - refW - 8));

        btn(x, caret, bw, 17, "‹ Назад",
            canBack ? (backTip == null || backTip.isEmpty() ? "Назад (Alt+← / Mouse4)" : "Назад: " + backTip + " (Alt+←)") : "История пуста",
            canBack ? WHITE : DIM, canBack ? onBack : null);
        btn(x + bw + 4, caret, bw, 17, "Вперёд ›",
            canForward ? (fwdTip == null || fwdTip.isEmpty() ? "Вперёд (Alt+→ / Mouse5)" : "Вперёд: " + fwdTip + " (Alt+→)") : "Нет шагов вперёд",
            canForward ? GREEN : DIM, canForward ? onForward : null);

        if (quickOptions != null && !quickOptions.isEmpty()) {
            dropdownBtn(qx, caret, qw, 17, quickLabel == null ? "Быстрый переход" : quickLabel,
                "Мгновенный переход в любой раздел с сохранением состояния", BLUE, quickOptions);
        }
        if (onRefresh != null) {
            btn(x + wide - refW, caret, refW, 17, "Обновить ↻", "Обновить данные с сервера", BLUE, onRefresh);
        }
        caret += 21;
    }

    protected record Choice(String label, String tip, int color, Runnable action) {}
    protected Choice choice(String s, int color, Runnable fn) { return new Choice(s, s, color, fn); }
    protected Choice choice(String s, String tip, int color, Runnable fn) { return new Choice(s, tip, color, fn); }

    protected void grid(List<Choice> list, int columns) {
        int rows = Math.max(1, (bottom - caret) / 22);
        int total = (list.size() + columns - 1) / columns;
        limit = Math.max(0, total - rows);
        scroll = Math.clamp(scroll, 0, limit);
        int size = (wide + 4 - (limit > 0 ? 7 : 0)) / columns;
        for (int i = scroll * columns; i < Math.min(list.size(), (scroll + rows) * columns); i++) {
            Choice c = list.get(i);
            int b = caret + 22 * (i / columns - scroll);
            btn(x + size * (i % columns), b, size - 4, 19, c.label(), c.tip(), c.color(), c.action());
        }
        if (limit > 0) {
            int span = rows * 22 - 3, len = Math.max(8, span * rows / total);
            area(x + wide - 4, caret, 3, span, LINE);
            area(x + wide - 4, caret + (span - len) * scroll / limit, 3, len, GREEN);
        }
    }

    protected void tabs(String[] names, int selected, java.util.function.IntConsumer click) {
        int size = (wide + 3) / names.length;
        for (int i = 0; i < names.length; i++) {
            int j = i;
            btn(x + i * size, caret, size - 3, 18, names[i], names[i], selected == i ? GREEN : DIM, () -> click.accept(j));
        }
        caret += 22;
    }

    protected void info(String s, int color) {
        text(s, x + 1, caret + 2, wide - 2, color);
        caret += 14;
    }

    protected void command(String cmd) {
        var connection = minecraft.getConnection();
        if (connection != null) connection.sendCommand(cmd);
    }

    private void renderHeaderBreadcrumbs() {
        List<Crumb> crumbs = breadcrumbs();
        if (crumbs == null || crumbs.isEmpty()) {
            text(heading(), x, top + 6, wide - 26, WHITE);
            return;
        }
        int cx = x;
        int maxR = x + wide - 24;
        for (int i = 0; i < crumbs.size(); i++) {
            Crumb c = crumbs.get(i);
            boolean last = i == crumbs.size() - 1;
            int avail = maxR - cx;
            if (avail < 20) break;
            String lbl = fit(c.label(), Math.min(avail, last ? avail : 170));
            int lw = font.width(lbl);
            boolean clickable = !last && c.onClick() != null;
            boolean over = clickable && openDrop == null && pending == null
                && g.mouseX() >= cx - 2 && g.mouseX() < cx + lw + 2
                && g.mouseY() >= top + 4 && g.mouseY() < top + 16;
            if (over) {
                area(cx - 2, top + 4, lw + 4, 12, 0xff223341);
                hover = "Перейти к: " + c.label();
            }
            text(lbl, cx, top + 6, lw + 2, last ? WHITE : (over ? GREEN : BLUE));
            if (clickable) hits.add(new Hit(cx - 2, top + 4, lw + 4, 12, c.onClick()));
            cx += lw + 4;
            if (!last && cx + 10 < maxR) {
                text("›", cx, top + 6, 8, DIM);
                cx += 10;
            }
        }
    }

    private void renderOpenDropdown() {
        if (openDrop == null || pending != null) return;
        List<DropOption> opts = openDrop.options();
        dropVisibleRows = Math.min(DROP_MAX_ROWS, opts.size());
        dropMaxScroll = Math.max(0, opts.size() - dropVisibleRows);
        int sc = Math.clamp(openDrop.scroll(), 0, dropMaxScroll);
        if (sc != openDrop.scroll()) {
            openDrop = new ActiveDropdown(openDrop.ax(), openDrop.ay(), openDrop.aw(), opts, sc);
        }

        int dw = Math.min(Math.max(openDrop.aw(), 170), Math.min(340, width - 16));
        int dh = dropVisibleRows * DROP_ROW_H + 6;
        int dx = Math.clamp(openDrop.ax(), left + 4, left + w - dw - 4);
        int dy = openDrop.ay();
        if (dy + dh > top + h - 6) {
            dy = Math.max(top + 6, openDrop.ay() - dh - 20);
        }
        dropRenderX = dx;
        dropRenderY = dy;
        dropRenderW = dw;
        dropRenderH = dh;

        // Subtle shadow + crisp dropdown frame
        area(dx + 3, dy + 3, dw, dh, 0x99020509);
        area(dx, dy, dw, dh, 0xff0d151d);
        g.outline(dx, dy, dw, dh, BLUE);

        int innerW = dw - (dropMaxScroll > 0 ? 9 : 4);
        for (int i = 0; i < dropVisibleRows; i++) {
            int idx = sc + i;
            DropOption opt = opts.get(idx);
            int ry = dy + 3 + i * DROP_ROW_H;
            if (opt.header()) {
                area(dx + 2, ry, innerW, DROP_ROW_H, 0xff141f29);
                text(opt.label(), dx + 7, ry + 5, innerW - 10, GOLD);
                continue;
            }
            boolean over = g.mouseX() >= dx + 2 && g.mouseX() < dx + 2 + innerW
                && g.mouseY() >= ry && g.mouseY() < ry + DROP_ROW_H;
            if (over) {
                area(dx + 2, ry, innerW, DROP_ROW_H, 0xff273d4e);
                if (opt.detail() != null && !opt.detail().isEmpty()) hover = opt.detail();
            } else if (opt.active()) {
                area(dx + 2, ry, innerW, DROP_ROW_H, ACTIVE);
            }
            String prefix = opt.active() ? "✓ " : "  ";
            text(prefix + opt.label(), dx + 6, ry + 5, innerW - 10, opt.active() ? GREEN : (over ? WHITE : opt.color()));
        }
        if (dropMaxScroll > 0) {
            int trackH = dh - 6;
            int thumbH = Math.max(12, trackH * dropVisibleRows / opts.size());
            area(dx + dw - 5, dy + 3, 3, trackH, LINE);
            area(dx + dw - 5, dy + 3 + (trackH - thumbH) * sc / dropMaxScroll, 3, thumbH, BLUE);
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor context) {
        g = context;
        hits.clear();
        hover = "";
        limit = 0;
        long now = System.currentTimeMillis();
        if (now > deadline) pending = null;
        area(0, 0, width, height, 0xb004080e);
        area(left, top, w, h, PAPER);
        area(left, top, x - left - 4, h, RAIL);
        area(x - 4, top, 1, h, LINE);
        g.outline(left, top, w, h, LINE);
        text(w >= 480 ? "COPIMINE" : "CM", left + 10, top + 10, 106, GREEN);
        menu();
        renderHeaderBreadcrumbs();
        text(caption(), x, top + 19, wide - 24, DIM);
        btn(x + wide - 19, top + 6, 19, 18, "×", "Закрыть (Esc)", DIM, this::onClose);
        caret = y + (input == null ? 0 : 22);
        content();
        if (input != null) input.setVisible(pending == null);
        super.extractRenderState(context);
        renderOpenDropdown();
        area(x, bottom + 1, wide, 1, LINE);
        if (now < until) {
            String a = font.plainSubstrByWidth(toast, wide);
            text(a, x, bottom + 4, wide, tone);
            if (a.length() < toast.length()) text(toast.substring(a.length()), x, bottom + 14, wide, DIM);
        } else {
            text(!hover.isEmpty() ? hover : limit > 0
                ? "Колесо / PgUp·PgDn — прокрутка  ·  Alt+←/→ или Mouse4/5 — история  ·  Ctrl+F — поиск"
                : "←/→ вкладки  ·  Alt+←/→ история  ·  Ctrl+F поиск  ·  Esc закрыть",
                x, bottom + 9, wide, DIM);
        }
        if (pending != null) {
            hits.clear();
            area(left, top, w, h, 0xdc080e14);
            int size = Math.min(w - 22, 380), a = (width - size) / 2, b = height / 2 - 44;
            area(a, b, size, 88, PAPER);
            g.outline(a, b, size, 88, GOLD);
            text("Подтверждение действия", a + 10, b + 9, size - 20, GOLD);
            var first = font.plainSubstrByWidth(question, size - 20);
            text(first, a + 10, b + 25, size - 20, WHITE);
            if (first.length() < question.length()) text(question.substring(first.length()), a + 10, b + 37, size - 20, WHITE);
            btn(a + 10, b + 58, size / 2 - 14, 20, "Отмена", "", DIM, () -> pending = null);
            btn(a + size / 2 + 4, b + 58, size / 2 - 14, 20, "Подтвердить", "", RED, () -> {
                var task = pending;
                pending = null;
                if (task != null && System.currentTimeMillis() <= deadline) task.run();
            });
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        if (pending == null && openDrop == null) {
            if (e.isMouse4()) { onHistoryBack(); return true; }
            if (e.isMouse5()) { onHistoryForward(); return true; }
        }
        if (openDrop != null && pending == null) {
            if (e.isLeftMouse()) {
                int innerW = dropRenderW - (dropMaxScroll > 0 ? 9 : 4);
                boolean inside = e.x() >= dropRenderX && e.x() < dropRenderX + dropRenderW
                    && e.y() >= dropRenderY && e.y() < dropRenderY + dropRenderH;
                if (inside) {
                    int row = (int) ((e.y() - (dropRenderY + 3)) / DROP_ROW_H);
                    int idx = openDrop.scroll() + row;
                    if (e.x() < dropRenderX + 2 + innerW && row >= 0 && row < dropVisibleRows && idx >= 0 && idx < openDrop.options().size()) {
                        DropOption picked = openDrop.options().get(idx);
                        if (!picked.header() && picked.onPick() != null) {
                            openDrop = null;
                            picked.onPick().run();
                        }
                    }
                    return true;
                }
                // Click outside closes the dropdown cleanly without triggering underlying clicks
                openDrop = null;
                return true;
            }
            openDrop = null;
            return true;
        }
        if (pending == null && super.mouseClicked(e, twice)) return true;
        if (e.isLeftMouse()) {
            for (var hit : hits) {
                if (e.x() >= hit.x && e.x() < hit.x + hit.w && e.y() >= hit.y && e.y() < hit.y + hit.h) {
                    var action = hit.fn;
                    hits.clear();
                    action.run();
                    return true;
                }
            }
        }
        return pending != null;
    }

    @Override public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (openDrop != null && pending == null) {
            int next = Math.clamp(openDrop.scroll() - (int) Math.signum(sy), 0, dropMaxScroll);
            openDrop = new ActiveDropdown(openDrop.ax(), openDrop.ay(), openDrop.aw(), openDrop.options(), next);
            return true;
        }
        if (pending == null) scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, limit);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        if (pending != null) { if (e.key() == 256) pending = null; return true; }
        if (openDrop != null) {
            if (e.key() == 256) { openDrop = null; return true; }
            if (e.key() == 264 || e.key() == 267) {
                int next = Math.clamp(openDrop.scroll() + 1, 0, dropMaxScroll);
                openDrop = new ActiveDropdown(openDrop.ax(), openDrop.ay(), openDrop.aw(), openDrop.options(), next);
                return true;
            }
            if (e.key() == 265 || e.key() == 266) {
                int next = Math.clamp(openDrop.scroll() - 1, 0, dropMaxScroll);
                openDrop = new ActiveDropdown(openDrop.ax(), openDrop.ay(), openDrop.aw(), openDrop.options(), next);
                return true;
            }
            return true;
        }
        // Alt+Left / Alt+Right = history Back / Forward (even if search is focused!)
        if (e.hasAltDown() && e.key() == 263) { onHistoryBack(); return true; }
        if (e.hasAltDown() && e.key() == 262) { onHistoryForward(); return true; }
        // Ctrl+F focuses the search/input box
        if (e.hasControlDown() && e.key() == 70 && input != null) {
            setFocused(input);
            input.setFocused(true);
            return true;
        }
        if (input == null || !input.isFocused()) {
            if (e.key() == 267 || e.key() == 266) { scroll = Math.clamp(scroll + (e.key() == 267 ? 1 : -1), 0, limit); return true; }
            if (e.key() == 262 || e.key() == 263) { navigate(e.key() == 262 ? 1 : -1); return true; }
        }
        return super.keyPressed(e);
    }
}
