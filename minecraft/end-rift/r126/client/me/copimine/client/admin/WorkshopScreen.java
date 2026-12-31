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
 * R126 Clean Scaled-Pixel Workshop UI Base for CopiMine's In-Game Admin Hub and Dungeon Editor.
 * Provides crisp cards, section headers, status badges, progress bars, confirmations, and
 * non-overlapping interactive hit regions at every Minecraft GUI scale.
 */
public abstract class WorkshopScreen extends Screen {
    protected static final int PAPER = 0xff10171e, RAIL = 0xff0b1016, CARD = 0xff151f28,
        LINE = 0xff2b3b47, WHITE = 0xffedf5f5, DIM = 0xff9bb0be,
        GREEN = 0xff62e2b8, GOLD = 0xffffc776, RED = 0xffff8f94, BLUE = 0xff7cc4ff,
        ACTIVE = 0xff18473f;

    protected int left, top, w, h, x, y, wide, bottom, scroll, limit, caret;
    protected GuiGraphicsExtractor g;
    protected EditBox input;
    private String toast = "", hover = "", question = "";
    private long until, deadline;
    private int tone;
    private Runnable pending;
    private record Hit(int x, int y, int w, int h, Runnable fn) {}
    private final List<Hit> hits = new ArrayList<>();

    protected WorkshopScreen(String title) { super(Component.literal(title)); }
    protected abstract void controls();
    protected abstract void content();
    protected abstract String heading();
    protected abstract String caption();
    protected abstract void navigate(int delta);
    protected abstract void menu();

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        super.init();
        w = Math.min(width - 10, 760);
        h = Math.min(height - 10, 440);
        left = (width - w) / 2;
        top = (height - h) / 2;
        x = left + (w >= 480 ? 116 : 40);
        wide = left + w - 10 - x;
        y = top + 36;
        bottom = top + h - 25;
        reset();
    }

    protected final void reset() {
        clearWidgets();
        input = null;
        pending = null;
        hits.clear();
        limit = 0;
        scroll = 0;
        controls();
    }

    protected final void field(String hint, String value, int length, Consumer<String> onChange) {
        input = new EditBox(font, x, y, wide, 17, Component.literal(hint));
        input.setHint(Component.literal(hint));
        input.setMaxLength(length);
        input.setValue(value);
        input.setResponder(s -> { scroll = 0; pending = null; onChange.accept(s); });
        addRenderableWidget(input);
    }

    public void showToast(boolean ok, String message) {
        toast = message == null ? "" : message.replace('\n', ' ');
        tone = ok ? GREEN : RED;
        until = System.currentTimeMillis() + 7000;
    }

    protected void ask(String title, Runnable run) {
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

    protected void btn(int a, int b, int width, int height, String label, String tip, int color, Runnable run) {
        boolean over = g.mouseX() >= a && g.mouseX() < a + width && g.mouseY() >= b && g.mouseY() < b + height;
        int base = color == GREEN ? ACTIVE : color == RED ? 0xff46252c : color == GOLD ? 0xff403425 : color == BLUE ? 0xff1c3448 : 0xff1e2b37;
        area(a, b, width, height, run == null ? 0xff171f27 : over ? 0xff2f4250 : base);
        g.outline(a, b, width, height, over && run != null ? color : 0x5530404b);
        if (over) hover = tip == null ? label : tip;
        String shown = fit(label, width - 8);
        text(shown, a + (width - font.width(shown)) / 2, b + (height - 8) / 2, width - 5, run == null ? 0xff6e7b86 : color);
        if (run != null) hits.add(new Hit(a, b, width, height, run));
    }

    protected void pill(int a, int b, String label, int color) {
        int pw = Math.min(wide, font.width(label) + 12);
        int bg = color == GREEN ? 0xff153a33 : color == RED ? 0xff3d1f26 : color == GOLD ? 0xff3a2f1d : color == BLUE ? 0xff182f42 : 0xff1c2732;
        area(a, b, pw, 14, bg);
        g.outline(a, b, pw, 14, 0x66000000 | (color & 0xffffff));
        text(label, a + 6, b + 3, pw - 10, color);
    }

    protected void sectionHeader(String title, String badge, int color) {
        text(title, x + 1, caret + 2, wide - 110, color);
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
        boolean over = g.mouseX() >= a && g.mouseX() < a + sw && g.mouseY() >= b && g.mouseY() < b + stride - 2;
        if (on || over) area(a, b, sw, stride - 2, on ? ACTIVE : 0xff1e2c37);
        if (on) area(a, b, 2, stride - 2, GREEN);
        if (over) hover = label;
        g.item(new ItemStack(icon), a + 5, b + (stride - 18) / 2);
        if (sw > 52) text(label, a + 25, b + (stride - 10) / 2, sw - 28, on ? GREEN : WHITE);
        hits.add(new Hit(a, b, sw, stride - 2, run));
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
        text(w >= 480 ? "COPIMINE" : "CM", left + 10, top + 10, 96, GREEN);
        menu();
        text(heading(), x, top + 6, wide - 26, WHITE);
        text(caption(), x, top + 19, wide - 24, DIM);
        btn(x + wide - 19, top + 6, 19, 18, "×", "Закрыть (Esc)", DIM, this::onClose);
        caret = y + (input == null ? 0 : 22);
        content();
        if (input != null) input.setVisible(pending == null);
        super.extractRenderState(context);
        area(x, bottom + 1, wide, 1, LINE);
        if (now < until) {
            String a = font.plainSubstrByWidth(toast, wide);
            text(a, x, bottom + 4, wide, tone);
            if (a.length() < toast.length()) text(toast.substring(a.length()), x, bottom + 14, wide, DIM);
        } else {
            text(!hover.isEmpty() ? hover : limit > 0 ? "Колесо мыши / PgUp·PgDn — ещё действия ниже" : "←/→ вкладки  ·  Esc закрыть",
                x, bottom + 9, wide, DIM);
        }
        if (pending != null) {
            hits.clear();
            area(left, top, w, h, 0xdc080e14);
            int size = Math.min(w - 22, 360), a = (width - size) / 2, b = height / 2 - 42;
            area(a, b, size, 84, PAPER);
            g.outline(a, b, size, 84, GOLD);
            text("Подтверждение действия", a + 10, b + 9, size - 20, GOLD);
            var first = font.plainSubstrByWidth(question, size - 20);
            text(first, a + 10, b + 25, size - 20, WHITE);
            if (first.length() < question.length()) text(question.substring(first.length()), a + 10, b + 37, size - 20, WHITE);
            btn(a + 10, b + 55, size / 2 - 14, 20, "Отмена", "", DIM, () -> pending = null);
            btn(a + size / 2 + 4, b + 55, size / 2 - 14, 20, "Подтвердить", "", RED, () -> {
                var task = pending;
                pending = null;
                if (task != null && System.currentTimeMillis() <= deadline) task.run();
            });
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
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

    @Override public boolean mouseScrolled(double a, double b, double sx, double sy) {
        if (pending == null) scroll = Math.clamp(scroll - (int) Math.signum(sy), 0, limit);
        return true;
    }

    @Override public boolean keyPressed(KeyEvent e) {
        if (pending != null) { if (e.key() == 256) pending = null; return true; }
        if (input == null || !input.isFocused()) {
            if (e.key() == 267 || e.key() == 266) { scroll = Math.clamp(scroll + (e.key() == 267 ? 1 : -1), 0, limit); return true; }
            if (e.key() == 262 || e.key() == 263) { navigate(e.key() == 262 ? 1 : -1); return true; }
        }
        return super.keyPressed(e);
    }
}
