package me.copimine.fabric.dungeon;

import java.util.*;
import me.copimine.client.admin.AdminHubClient;
import me.copimine.client.admin.WorkshopScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * R126 Redesigned Ergonomic Dungeon Editor (/cmdungeon editor):
 *  - 6 clean workflow tabs instead of 8 scattered screens:
 *    0: Зоны (category filters + search + inline one-click Show / Toggle / Edit / Delete!)
 *    1: Разметка A/B (unified single-screen zone creation + type chips + inline Shift/Expand ±X/±Y/±Z!)
 *    2: План 2D (interactive clickable zoomable top-down XZ blueprint map with hover tips & legend!)
 *    3: Ворота (automatic GATE ↔ ENTRY pairing dashboard + instant open/close/create-pair + 3D Studio!)
 *    4: Ядро (group core placement, obstruction check, route & event controls)
 *    5: Студия · Админ (jump to 3D Studio /cmdungeon studio or Server /admin)
 *
 * Preserves @Override protected void init(){super.init();} for BuilderStudioMixin compatibility!
 */
final class BuilderScreen extends WorkshopScreen {
    private static final String[] KEYS = {"gate", "entry", "region", "room", "corridor", "entrance", "exit", "spawn", "trigger", "secret", "wave", "music", "checkpoint", "camera"};
    private static final String[] NAMES = {"Ворота", "Вход ворот", "Защита", "Комната", "Коридор", "Вход в данж", "Выход", "Спавн", "Триггер", "Тайник", "Волна", "Музыка", "Чекпоинт", "Камера"};
    private static final String[] HELP = {
        "Пустой проём толщиной в 1 блок.",
        "Область перед воротами (имя = имени ворот).",
        "Защита территории от установки и ломания блоков.",
        "Границы зала / боевой комнаты.",
        "Проход между залами.",
        "Точка входа игрока в данж.",
        "Выход и награда после прохождения.",
        "Зона появления мобов.",
        "Граница запуска события или волны.",
        "Скрытая комната / тайник.",
        "Боевая зона волны.",
        "Зона переключения музыки.",
        "Точка сохранения маршрута.",
        "Область кинематографической камеры."
    };
    private static final String[] PAGES = {"Зоны", "Разметка", "План 2D", "Ворота", "Ядро", "Админка"};
    private static final Item[] ICONS = {Items.BOOK, Items.BLAZE_ROD, Items.MAP, Items.IRON_BARS, Items.END_CRYSTAL, Items.COMMAND_BLOCK};
    private static final String[] CATS = {"Все", "Комнаты", "Ворота", "Триггеры", "Спавн/Волна", "Прочее"};

    private static int kind = 3, page = 0, step = 1, cat = 0;
    private static String id = "", dimension = "";
    private static boolean expand = false, pickingType = false;
    private static double zoom = 1.0;
    private static java.lang.ref.WeakReference<Object> owner = new java.lang.ref.WeakReference<>(null);

    private final EditorFrame frame;
    private String filter = "", participants = "10";

    private record ParsedZone(int kindIdx, String kindKey, String name, boolean active) {
        String fullKey() { return kindKey.toUpperCase(Locale.ROOT) + "." + name; }
        String title() { return NAMES[kindIdx] + " · " + name; }
    }

    BuilderScreen(EditorFrame frame) {
        super("Редактор данжа · R126");
        this.frame = frame;
        var link = net.minecraft.client.Minecraft.getInstance().getConnection();
        String dim = frame.selection() == null ? "" : frame.selection().dimension();
        if (link != owner.get() || !dimension.equals(dim)) {
            owner = new java.lang.ref.WeakReference<>(link);
            dimension = dim;
            id = "";
            page = 0;
            kind = 3;
            cat = 0;
            zoom = 1.0;
        }
    }

    // Required exact override for BuilderStudioMixin (@Inject(method="init", at=@At("TAIL"))).
    @Override protected void init() { super.init(); }

    static boolean validName(String s) { return s != null && s.matches("[a-z0-9_-]{1,40}"); }
    static String toggleVerb(boolean gate, boolean enabled) { return gate ? (enabled ? "open" : "close") : (enabled ? "disable" : "enable"); }
    static String size(BlockPos a, BlockPos b) {
        if (a == null || b == null) return "";
        return (Math.abs((long) a.getX() - b.getX()) + 1) + " × " + (Math.abs((long) a.getY() - b.getY()) + 1) + " × " + (Math.abs((long) a.getZ() - b.getZ()) + 1);
    }

    private BlockPos first() { return frame.selection() == null ? null : frame.selection().a(); }
    private BlockPos second() { return frame.selection() == null ? null : frame.selection().b(); }
    private boolean both() { return first() != null && second() != null; }
    private String point(BlockPos p) { return p == null ? "не задана" : p.getX() + ", " + p.getY() + ", " + p.getZ(); }
    private String key() { return KEYS[kind].toUpperCase(Locale.ROOT) + "." + id; }
    private boolean exists() { return !id.isEmpty() && (frame.names().contains(key() + ":0") || enabled()); }
    private boolean enabled() { return !id.isEmpty() && frame.names().contains(key() + ":1"); }

    private List<ParsedZone> allZones() {
        List<ParsedZone> list = new ArrayList<>();
        for (String raw : frame.names()) {
            int dot = raw.indexOf('.'), split = raw.lastIndexOf(':');
            if (dot < 1 || split <= dot + 1) continue;
            String k = raw.substring(0, dot).toLowerCase(Locale.ROOT);
            int idx = Arrays.asList(KEYS).indexOf(k);
            if (idx < 0) continue;
            list.add(new ParsedZone(idx, k, raw.substring(dot + 1, split), raw.endsWith(":1")));
        }
        list.sort(Comparator.comparingInt(ParsedZone::kindIdx).thenComparing(ParsedZone::name, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    private boolean matchesCategory(int idx) {
        return switch (cat) {
            case 1 -> idx == 3 || idx == 4 || idx == 5 || idx == 6 || idx == 9; // Комнаты, коридоры, входы/выходы, тайники
            case 2 -> idx == 0 || idx == 1; // Ворота и входы ворот
            case 3 -> idx == 8 || idx == 2; // Триггеры и защита
            case 4 -> idx == 7 || idx == 10; // Спавны и волны
            case 5 -> idx == 11 || idx == 12 || idx == 13; // Музыка, чекпоинты, камеры
            default -> true;
        };
    }

    @Override protected String heading() { return "Данж  /  " + PAGES[page]; }

    @Override protected String caption() {
        if (page == 4) return "Галерея → Крипта → Ядро → Печати · " + dimension.replace("minecraft:", "");
        return NAMES[kind] + " · " + (id.isEmpty() ? "новая зона" : id) + " · всего зон: " + frame.names().size()
            + (both() ? " · A–B: " + size(first(), second()) : "");
    }

    @Override protected void controls() {
        if (page == 0 || page == 3) field("Поиск по имени или типу зоны", filter, 40, s -> filter = s);
        if (page == 1) field("Имя зоны (латиница: a-z, 0-9, _ и -)", id, 40, s -> id = s.trim().toLowerCase(Locale.ROOT));
        if (page == 4) field("Размер группы для ядра · 1–64", participants, 2, s -> participants = s);
    }

    private void go(int p) {
        if (p == 5) { command("cmhub"); return; }
        page = p;
        pickingType = false;
        reset();
    }

    @Override protected void menu() {
        for (int i = 0; i < 6; i++) {
            int j = i;
            String label = i == 0 ? "Зоны (" + frame.names().size() + ")" : PAGES[i];
            nav(i, 6, ICONS[i], label, page == i, () -> go(j));
        }
    }

    @Override protected void navigate(int delta) { go(Math.floorMod(page + delta, 5)); }

    private void issue(String cmd, boolean stay) {
        command("cmdungeon " + cmd);
        if (stay) command("cmdungeon editor"); else onClose();
    }

    private void areaAction(String verb) {
        if (!validName(id)) {
            showToast(false, "Имя должно содержать 1–40 символов a-z, 0–9, _ или -.");
            return;
        }
        issue(KEYS[kind] + " " + verb + " " + id, !verb.equals("show"));
    }

    private void renderSelectedActionBar() {
        if (!exists()) return;
        boolean gate = kind == 0;
        boolean on = enabled();
        area(x, caret, wide, 44, CARD);
        g.outline(x, caret, wide, 44, on ? GOLD : GREEN);
        String st = gate ? (on ? "ЗАКРЫТЫ" : "ОТКРЫТЫ") : (on ? "ВКЛ" : "ВЫКЛ");
        text("Выбрано: " + NAMES[kind] + " · " + id + "  [" + st + "]", x + 6, caret + 5, wide - 12, on ? GOLD : GREEN);
        int by = caret + 20, cols = 4, bw = (wide - 14 - (cols - 1) * 4) / cols;
        btn(x + 6, by, bw, 18, "Показать", "Подсветить контур в мире", BLUE, () -> areaAction("show"));
        String toggleLbl = gate ? (on ? "Открыть" : "Закрыть") : (on ? "Выключить" : "Включить");
        btn(x + 6 + (bw + 4), by, bw, 18, toggleLbl, toggleLbl + " " + id, on ? GOLD : GREEN,
            () -> ask(toggleLbl + " · " + NAMES[kind] + " " + id + "?", () -> areaAction(toggleVerb(gate, on))));
        btn(x + 6 + 2 * (bw + 4), by, bw, 18, "Границы A/B", "Перейти к разметке и пересохранению границ", WHITE, () -> go(1));
        boolean blockedDel = gate && on;
        btn(x + 6 + 3 * (bw + 4), by, bw, 18, "Удалить", blockedDel ? "Сначала открой ворота" : "Удалить " + id, RED,
            blockedDel ? null : () -> ask("Удалить " + NAMES[kind] + " · " + id + "?", () -> areaAction("remove")));
        caret += 49;
    }

    private void pageZones() {
        tabs(CATS, cat, i -> { cat = i; scroll = 0; });
        renderSelectedActionBar();

        List<Choice> cells = new ArrayList<>();
        cells.add(choice("+ Новая зона (A/B)", "Создать новую область на одном экране", GREEN, () -> { id = ""; go(1); }));
        cells.add(choice("3D-мастерская (Studio)", "Открыть расширенную 3D-мастерскую маршрутов и дверей", BLUE, () -> { onClose(); command("cmdungeon studio"); }));

        String q = filter.trim().toLowerCase(Locale.ROOT);
        for (ParsedZone z : allZones()) {
            if (!matchesCategory(z.kindIdx())) continue;
            if (!q.isEmpty() && !z.title().toLowerCase(Locale.ROOT).contains(q) && !z.kindKey().contains(q)) continue;
            boolean sel = z.kindIdx() == kind && z.name().equals(id);
            String tag = z.kindIdx() == 0 ? (z.active() ? " [ЗАКР]" : " [ОТКР]") : (z.active() ? " [ВКЛ]" : "");
            cells.add(choice(
                (sel ? "▸ " : "") + z.title() + tag,
                "Выбрать " + z.title() + " · " + HELP[z.kindIdx()],
                sel ? GREEN : z.active() ? GOLD : WHITE,
                () -> { kind = z.kindIdx(); id = z.name(); }
            ));
        }
        if (cells.size() <= 2) info("В этой категории нет сохранённых зон.", DIM);
        grid(cells, wide >= 430 ? 2 : 1);
    }

    private void pageMarkup() {
        if (pickingType) {
            sectionHeader("Выбери тип области", "14 типов", GOLD);
            List<Choice> types = new ArrayList<>();
            for (int i = 0; i < KEYS.length; i++) {
                int k = i;
                types.add(choice((i == kind ? "✓ " : "") + NAMES[i], HELP[i], i == kind ? GREEN : WHITE, () -> { kind = k; pickingType = false; }));
            }
            types.add(choice("← Назад к разметке", DIM, () -> pickingType = false));
            grid(types, wide >= 430 ? 3 : 2);
            return;
        }

        // Top summary card: Type + A/B + Size
        area(x, caret, wide, 42, CARD);
        g.outline(x, caret, wide, 42, both() ? GREEN : LINE);
        text("Тип: " + NAMES[kind] + "  —  " + HELP[kind], x + 6, caret + 5, wide - 110, GOLD);
        btn(x + wide - 102, caret + 4, 96, 16, "Сменить тип ▾", "Выбрать один из 14 типов зон", BLUE, () -> pickingType = true);
        text("A: " + point(first()) + "   ·   B: " + point(second()) + (both() ? "   ·   " + size(first(), second()) : ""),
            x + 6, caret + 25, wide - 12, both() ? GREEN : DIM);
        caret += 47;

        // Row 1: Quick A/B + Wand + Create/Save right on the same screen!
        int bw4 = (wide - 12) / 4;
        btn(x, caret, bw4, 19, "A · мои ноги", "Поставить точку A по текущим ногам", WHITE, () -> issue("pos1", true));
        btn(x + (bw4 + 4), caret, bw4, 19, "B · мои ноги", "Поставить точку B по текущим ногам", WHITE, () -> issue("pos2", true));
        btn(x + 2 * (bw4 + 4), caret, bw4, 19, frame.wand() ? "Жезл: ВКЛ" : "Жезл: ВЫКЛ", "Стержень ифрита: ЛКМ = A, ПКМ = B", frame.wand() ? GOLD : WHITE, () -> issue("wand", false));
        btn(x + 3 * (bw4 + 4), caret, bw4, 19, "К блокам", "Закрыть меню и отметить в мире", DIM, this::onClose);
        caret += 24;

        // Inline Shift / Expand controls right here (no jumping to a separate page!)
        tabs(new String[]{"Сдвиг A–B", "Расширение A–B", "Шаг: " + step + " бл."}, expand ? 1 : 0, i -> {
            if (i == 2) step = step == 1 ? 4 : step == 4 ? 16 : 1;
            else expand = (i == 1);
        });

        List<Choice> cells = new ArrayList<>();
        String[] dirs = {"east", "west", "up", "down", "south", "north"};
        String[] titles = {"+X Восток", "−X Запад", "+Y Вверх", "−Y Вниз", "+Z Юг", "−Z Север"};
        for (int i = 0; i < 6; i++) {
            int axis = i / 2, delta = (i % 2 == 0 ? 1 : -1) * step;
            String cmd = expand
                ? "expand " + dirs[i] + " " + step
                : "shift " + (axis == 0 ? delta : 0) + " " + (axis == 1 ? delta : 0) + " " + (axis == 2 ? delta : 0);
            cells.add(choice(titles[i] + " (" + step + ")", (expand ? "Расширить" : "Сдвинуть") + " на " + step, WHITE, both() ? () -> issue(cmd, true) : null));
        }

        // Direct Save / Update button!
        boolean canSave = both() && validName(id);
        String saveLbl = exists() ? "Обновить «" + id + "»" : "Создать «" + (id.isEmpty() ? "введи имя" : id) + "»";
        cells.add(choice(saveLbl,
            !validName(id) ? "Введи имя латиницей сверху (a-z, 0-9, _ или -)" : !both() ? "Сначала задай точки A и B" : "Сохранить " + NAMES[kind] + " · " + id + " (" + size(first(), second()) + ")",
            GREEN,
            canSave ? () -> ask((exists() ? "Перезаписать " : "Создать ") + NAMES[kind] + " · " + id + " (" + size(first(), second()) + ")?", () -> areaAction("set")) : null));
        cells.add(choice("Проверить на плане 2D", "Посмотреть границы A–B на карте сверху", BLUE, () -> go(2)));
        cells.add(choice("← К списку зон", DIM, () -> go(0)));
        grid(cells, 3);
    }

    private void pagePlan() {
        var player = minecraft.player;
        var center = player == null ? first() : player.blockPosition();
        if (center == null) { info("Нет точки отсчёта (войди в мир или отметь точку A).", DIM); return; }

        // Top toolbar: Zoom + legend + jump
        int tbW = (wide - 16) / 5;
        btn(x, caret, tbW, 17, "− Отдалить", "Уменьшить масштаб карты", WHITE, () -> zoom = Math.max(0.5, zoom / 1.4));
        btn(x + (tbW + 4), caret, tbW, 17, String.format(Locale.ROOT, "Масштаб %.0f%%", zoom * 100), "Сбросить масштаб 100%", GOLD, () -> zoom = 1.0);
        btn(x + 2 * (tbW + 4), caret, tbW, 17, "+ Приблизить", "Приблизить карту к игроку", WHITE, () -> zoom = Math.min(4.0, zoom * 1.4));
        btn(x + 3 * (tbW + 4), caret, tbW, 17, "К разметке A/B", "Перейти к редактированию границ", GREEN, () -> go(1));
        btn(x + 4 * (tbW + 4), caret, tbW, 17, "Все зоны", "Открыть список зон", BLUE, () -> go(0));
        caret += 22;

        int minX = center.getX() - 12, maxX = center.getX() + 12, minZ = center.getZ() - 12, maxZ = center.getZ() + 12;
        var boxes = new ArrayList<>(frame.boxes());
        if (both()) {
            boxes.add(new EditorFrame.Box(dimension,
                Math.min(first().getX(), second().getX()), 0, Math.min(first().getZ(), second().getZ()),
                Math.max(first().getX(), second().getX()), 0, Math.max(first().getZ(), second().getZ()), GREEN));
        }
        for (var box : boxes) {
            minX = Math.min(minX, box.minX()); minZ = Math.min(minZ, box.minZ());
            maxX = Math.max(maxX, box.maxX()); maxZ = Math.max(maxZ, box.maxZ());
        }
        double spanX = Math.max(1.0, (maxX - minX + 1) / zoom);
        double spanZ = Math.max(1.0, (maxZ - minZ + 1) / zoom);
        double cxWorld = zoom > 1.01 ? center.getX() : (minX + maxX) * 0.5;
        double czWorld = zoom > 1.01 ? center.getZ() : (minZ + maxZ) * 0.5;
        double viewMinX = cxWorld - spanX * 0.5, viewMinZ = czWorld - spanZ * 0.5;

        int mapH = Math.max(96, bottom - caret - 22);
        double scale = Math.min((wide - 16.0) / spanX, (mapH - 16.0) / spanZ);
        int ox = x + (wide - (int) (spanX * scale)) / 2;
        int oz = caret + (mapH - (int) (spanZ * scale)) / 2;

        area(x, caret, wide, mapH, RAIL);
        g.outline(x, caret, wide, mapH, LINE);
        for (int gx = x + 10; gx < x + wide - 4; gx += 16)
            for (int gz = caret + 10; gz < caret + mapH - 4; gz += 16) area(gx, gz, 1, 1, 0xff1e2a34);

        // Draw zones and allow hover/click inspection on the 2D blueprint
        int hoverIdx = -1;
        for (int bi = 0; bi < boxes.size(); bi++) {
            var box = boxes.get(bi);
            int a = ox + (int) ((box.minX() - viewMinX) * scale);
            int b = oz + (int) ((box.minZ() - viewMinZ) * scale);
            int dx = Math.max(3, (int) ((box.maxX() - box.minX() + 1) * scale));
            int dz = Math.max(3, (int) ((box.maxZ() - box.minZ() + 1) * scale));
            // Clip to map viewport
            int ca = Math.max(x + 2, a), cb = Math.max(caret + 2, b);
            int cr = Math.min(x + wide - 2, a + dx), cd = Math.min(caret + mapH - 2, b + dz);
            if (cr <= ca || cd <= cb) continue;
            boolean over = g.mouseX() >= ca && g.mouseX() < cr && g.mouseY() >= cb && g.mouseY() < cd;
            if (over) hoverIdx = bi;
            int col = box.color();
            area(ca, cb, cr - ca, cd - cb, (over ? 0x55000000 : 0x2a000000) | (col & 0xffffff));
            g.outline(ca, cb, cr - ca, cd - cb, over ? WHITE : col);
        }

        // Player dot + North label
        int px = ox + (int) ((center.getX() - viewMinX + 0.5) * scale);
        int pz = oz + (int) ((center.getZ() - viewMinZ + 0.5) * scale);
        if (px >= x + 3 && px <= x + wide - 5 && pz >= caret + 3 && pz <= caret + mapH - 5) {
            area(px - 2, pz - 2, 5, 5, WHITE);
            g.outline(px - 3, pz - 3, 7, 7, GREEN);
        }
        text("С ↑", x + 6, caret + 5, 28, GOLD);
        if (hoverIdx >= 0) {
            var hb = boxes.get(hoverIdx);
            boolean isSelBox = both() && hoverIdx == boxes.size() - 1;
            String desc = (isSelBox ? "Текущее выделение A–B" : "Зона #" + (hoverIdx + 1))
                + " · X " + hb.minX() + ".." + hb.maxX() + "  Z " + hb.minZ() + ".." + hb.maxZ()
                + " (" + (hb.maxX() - hb.minX() + 1) + "×" + (hb.maxZ() - hb.minZ() + 1) + ")";
            setHoverTip(desc);
        }

        caret += mapH + 5;
        text("Белая точка — ты (" + center.getX() + ", " + center.getZ() + ")  ·  Зелёный контур — A–B  ·  Наведи на блок для координат",
            x + 1, caret + 2, wide - 2, DIM);
    }

    private void pageGates() {
        List<ParsedZone> gates = new ArrayList<>();
        Set<String> entries = new HashSet<>();
        for (ParsedZone z : allZones()) {
            if (z.kindIdx() == 0) gates.add(z);
            else if (z.kindIdx() == 1) entries.add(z.name());
        }
        sectionHeader("Ворота и связанные входы", "Ворот: " + gates.size() + " · Входов: " + entries.size(), GOLD);
        renderSelectedActionBar();

        List<Choice> cells = new ArrayList<>();
        cells.add(choice("+ Новые ворота", "Перейти к разметке нового проёма ворот", GREEN, () -> { kind = 0; id = ""; go(1); }));
        cells.add(choice("3D-мастер дверей (Studio)", "Анимации, формы решётки, материалы и звуки дверей", BLUE, () -> { onClose(); command("cmdungeon studio"); }));

        String q = filter.trim().toLowerCase(Locale.ROOT);
        for (ParsedZone gate : gates) {
            if (!q.isEmpty() && !gate.name().toLowerCase(Locale.ROOT).contains(q)) continue;
            boolean paired = entries.contains(gate.name());
            String st = (gate.active() ? "ЗАКР" : "ОТКР") + " · " + (paired ? "вход ✓" : "нет входа!");
            cells.add(choice(
                gate.name() + "  [" + st + "]",
                "Ворота " + gate.name() + " · " + (paired ? "связаны с ENTRY." + gate.name() : "нажми чтобы выбрать и создать ENTRY." + gate.name()),
                !paired ? RED : gate.active() ? GOLD : GREEN,
                () -> { kind = 0; id = gate.name(); }
            ));
            if (!paired) {
                cells.add(choice(
                    "+ Вход для «" + gate.name() + "»",
                    "Перейти к разметке ENTRY." + gate.name() + " чтобы ворота закрывались при входе",
                    BLUE,
                    () -> { kind = 1; id = gate.name(); go(1); }
                ));
            }
        }
        if (gates.isEmpty()) info("В этом мире пока нет сохранённых ворот.", DIM);
        grid(cells, wide >= 430 ? 2 : 1);
    }

    private void pageCore() {
        sectionHeader("Ядро допуска и запуск данжа", "Галерея → Крипта → Ядро → Печати", GOLD);
        info("1. Наведи прицел на пол у печатей и укажи размер группы сверху (1–64).", WHITE);
        info("2. Поставь ядро — игроки смогут вносить осколки и запускать ивент.", DIM);
        String count = participants.strip();
        List<Choice> cells = new ArrayList<>();
        cells.add(choice("Проверить ядро", "Проверить текущее ядро и взносы группы", GREEN, () -> AdminHubClient.sendAction("ev_cmd", "", "core status", "")));
        cells.add(choice("Поставить ядро (" + (count.isEmpty() ? "?" : count) + " игр.)", "Поставить ядро под прицелом", GOLD,
            count.matches("[1-9]|[1-5][0-9]|6[0-4]")
                ? () -> ask("Поставить ядро под прицелом для " + count + " игроков?", () -> AdminHubClient.sendAction("ev_cmd", "", "core set " + count, ""))
                : null));
        cells.add(choice("Проверить арену / преграды", "Диагностика восстановления арены (PracticeRestoreSafety)", BLUE, () -> AdminHubClient.sendAction("ev_cmd", "", "status", "")));
        cells.add(choice("Мой маршрут (/cmroute)", "Показать текущий шаг маршрута и следующий зал", WHITE, () -> { onClose(); command("cmroute"); }));
        cells.add(choice("Волны и босс (/cmhub event)", "Перейти к управлению волнами и боссом", GOLD, () -> command("cmhub event")));
        cells.add(choice("3D-мастерская маршрутов", "Открыть /cmdungeon studio (3D-двери, полигоны, мобы, лут)", BLUE, () -> { onClose(); command("cmdungeon studio"); }));
        cells.add(choice("Удалить ядро", "Остановить попытку и удалить ядро (взносы сбросятся)", RED,
            () -> ask("Остановить попытку и удалить ядро? Взносы сбросятся.", () -> AdminHubClient.sendAction("ev_cmd", "", "core delete", ""))));
        cells.add(choice("← Админ-панель (/admin)", "Вернуться в общую админку сервера", WHITE, () -> command("cmhub")));
        grid(cells, 2);
    }

    @Override protected void content() {
        switch (page) {
            case 0 -> pageZones();
            case 1 -> pageMarkup();
            case 2 -> pagePlan();
            case 3 -> pageGates();
            case 4 -> pageCore();
            default -> pageZones();
        }
    }
}
