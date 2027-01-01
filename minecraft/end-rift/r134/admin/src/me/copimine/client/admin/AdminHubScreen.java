package me.copimine.client.admin;

import java.util.*;
import me.copimine.fabric.admin.AdminHubWire;
import me.copimine.fabric.admin.DeskFrame;
import me.copimine.fabric.admin.AdminPrankEngine;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.narcotics.NarcoticsModule;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * R131 Unified In-Game Admin Hub (/admin, /cmhub):
 *  - Z-layered Dropdowns: Quick-Jump, Player Switcher, Player Filter & Sort, Grief Window/Radius/Mode,
 *    Delivery Destination, Narcotics Mode, World Difficulty/Weather/Time, Event Wave/Phase/Music
 *  - Clickable Breadcrumbs + Full Back/Forward History (Mouse4/Mouse5 + Alt+Left/Alt+Right) preserving
 *    tab, sub-tab, selected player, filters, grief settings, search text, and exact scroll position
 *  - Atomic multi-level navigation (no double-history pushes) + Ctrl+F search focus
 */
public final class AdminHubScreen extends WorkshopScreen {
    static final String[] TITLES = {"Обзор", "Игроки", "Мир", "Разлом", "Варка", "Модерация", "Модули", "Сервер"};
    static final Item[] ICONS = {Items.COMPASS, Items.PLAYER_HEAD, Items.GRASS_BLOCK, Items.END_CRYSTAL,
        Items.CAULDRON, Items.SHIELD, Items.COMMAND_BLOCK, Items.BLAZE_ROD};
    private static final String[] PLAYER_TABS = {"Помощь", "Гриф·Откат", "Предметы", "Вещества", "Приколы", "Режимы", "Санкции·AC"};
    private static final int[] ORDER = {0, 1, 5, 7, 2, 3, 4, 6};

    private static final int[] GRIEF_WINDOWS = {15, 60, 360, 1440, 10080, 0};
    private static final String[] GRIEF_WINDOW_LABELS = {"15 мин", "1 час", "6 часов", "24 часа", "7 дней", "Всё время"};
    private static final int[] GRIEF_RADII = {0, 16, 32, 64, 128};
    private static final String[] GRIEF_RADIUS_LABELS = {"Весь мир", "16 бл.", "32 бл.", "64 бл.", "128 бл."};
    private static final String[] GRIEF_MODES = {"all", "damage", "hazards"};
    private static final String[] GRIEF_MODE_LABELS = {"Всё (восст.+убрать)", "Только сломанное", "Лава/огонь/TNT/пост."};

    private static final String[] PLAYER_FILTERS = {"Все игроки", "С тревогой AC (VL > 0)", "Заморожены / Мут", "Владельцы и OP", "Выживание"};
    private static final String[] PLAYER_SORTS = {"По нику (А–Я)", "По риску AC ↓", "По пингу ↓", "По здоровью ↑"};

    private AdminHubWire.SyncFrame data;
    private int tab, group, ticks;
    private long receivedAt = System.nanoTime();
    private static final java.util.concurrent.atomic.AtomicInteger FINANCE_NEXT = new java.util.concurrent.atomic.AtomicInteger();
    private int financeRequest, financeDeadline;
    private String financeTarget = "", financeLabel = "";
    private List<String> financeReport = List.of();
    private int griefWinIdx = 3, griefRadIdx = 0, griefModeIdx = 0;
    private int playerFilterIdx = 0, playerSortIdx = 0;
    private String selected = "", appealCode = "", query = "", value = "", reason = "", nonce = "", dimension = "";
    private boolean handMode = true, drugApplyMode = false;
    private long expires;
    private final List<Choice> cells = new ArrayList<>();

    private record View(
        int tab, int group, String selected, String appeal,
        String query, String value, String reason, int scroll,
        boolean hand, boolean effect,
        int griefWin, int griefRad, int griefMode,
        int pFilter, int pSort, String label
    ) {}

    private final Deque<View> back = new ArrayDeque<>(), forward = new ArrayDeque<>();
    private final Map<Integer, View> lastTab = new HashMap<>();
    private final Map<String, View> lastPanel = new HashMap<>();

    private String viewLabel() {
        if (tab == 1 && player() != null) {
            return player().name() + " · " + PLAYER_TABS[Math.clamp(group, 0, PLAYER_TABS.length - 1)];
        }
        return TITLES[Math.clamp(tab, 0, 7)];
    }

    private View snapshot() {
        return new View(tab, group, selected, appealCode, query, value, reason, scroll,
            handMode, drugApplyMode, griefWinIdx, griefRadIdx, griefModeIdx,
            playerFilterIdx, playerSortIdx, viewLabel());
    }

    private String panelKey(int t, int g, String sel) { return t + ":" + g + ":" + sel; }

    private void saveView() {
        View old = snapshot();
        lastTab.put(tab, old);
        lastPanel.put(panelKey(tab, group, selected), old);
    }

    private void push(Deque<View> d, View v) {
        d.addLast(v);
        while (d.size() > 50) d.removeFirst();
    }

    private void beginNavigation() {
        saveView();
        push(back, snapshot());
        forward.clear();
    }

    private void restore(View v) {
        tab = v.tab(); group = v.group(); selected = v.selected(); appealCode = v.appeal();
        query = v.query(); value = v.value(); reason = v.reason();
        handMode = v.hand(); drugApplyMode = v.effect();
        griefWinIdx = Math.clamp(v.griefWin(), 0, GRIEF_WINDOWS.length - 1);
        griefRadIdx = Math.clamp(v.griefRad(), 0, GRIEF_RADII.length - 1);
        griefModeIdx = Math.clamp(v.griefMode(), 0, GRIEF_MODES.length - 1);
        playerFilterIdx = Math.clamp(v.pFilter(), 0, PLAYER_FILTERS.length - 1);
        playerSortIdx = Math.clamp(v.pSort(), 0, PLAYER_SORTS.length - 1);
        if (tab == 1 && !selected.isEmpty() && player() == null) { selected = ""; group = 0; reason = ""; value = ""; }
        reset();
        scroll = v.scroll();
    }

    private void stepHistory(boolean backwards) {
        Deque<View> src = backwards ? back : forward, dst = backwards ? forward : back;
        if (src.isEmpty()) return;
        saveView();
        push(dst, snapshot());
        restore(src.removeLast());
    }

    @Override protected void onHistoryBack() { stepHistory(true); }
    @Override protected void onHistoryForward() { stepHistory(false); }

    private void toList() {
        if (selected.isEmpty() && tab == 1) return;
        beginNavigation();
        tab = 1; selected = ""; group = 0; value = reason = appealCode = "";
        reset();
    }

    private void selectPlayer(String uuid, boolean keepCurrentSubTab) {
        if (uuid.equals(selected) && tab == 1) return;
        int nextGroup = keepCurrentSubTab && tab == 1 ? group : 0;
        beginNavigation();
        tab = 1; selected = uuid; group = nextGroup; value = reason = appealCode = "";
        View remembered = lastPanel.get(panelKey(tab, group, selected));
        if (remembered != null && !keepCurrentSubTab) restore(remembered);
        else reset();
    }

    /** Atomic jump to any (tab, group) pushing only ONE history step! */
    private void jump(int nextTab, int nextGroup) {
        int t = Math.clamp(nextTab, 0, 7);
        int gIdx = Math.max(0, nextGroup);
        if (t == tab && gIdx == group && selected.isEmpty() && appealCode.isEmpty()) return;
        beginNavigation();
        tab = t; group = gIdx; selected = ""; appealCode = ""; value = reason = "";
        View remembered = lastPanel.get(panelKey(tab, group, ""));
        if (remembered != null) restore(remembered); else reset();
    }

    @Override protected void init() {
        int keep = scroll;
        super.init();
        // The large hub may use more space than the shared dungeon-workshop chrome.
        // Leave the separate workshop screens and their layout unchanged.
        w = Math.min(width - 10, 1120);
        h = Math.min(height - 10, 640);
        left = (width - w) / 2;
        top = (height - h) / 2;
        x = left + (w >= 480 ? 124 : 40);
        wide = left + w - 10 - x;
        y = top + 36;
        bottom = top + h - 25;
        reset();
        scroll = keep;
    }

    public AdminHubScreen(AdminHubWire.SyncFrame frame) {
        super("Управление CopiMine");
        data = frame;
        tab = Math.clamp(frame.openTab(), 0, 7);
    }

    public void applySync(AdminHubWire.SyncFrame next) {
        data = next;
        receivedAt = System.nanoTime();
        if (next.openTab() >= 0 && next.openTab() != tab) { open(next.openTab()); return; }
        if (!selected.isEmpty() && player() == null) {
            selected = ""; reason = ""; group = 0; reset();
            showToast(false, "Игрок вышел с сервера. Выбор сброшен.");
        }
    }

    @Override public void tick() {
        super.tick();
        if (++ticks % 20 == 0) AdminHubClient.requestRefresh(tab);
        if (financeRequest != 0 && ticks > financeDeadline) {
            financeRequest = 0;
            financeReport = List.of("\u041d\u0435\u0442 \u043e\u0442\u0432\u0435\u0442\u0430 \u0431\u0430\u043d\u043a\u0430. \u041f\u043e\u0432\u0442\u043e\u0440\u0438\u0442\u0435 \u0437\u0430\u043f\u0440\u043e\u0441.");
        }
    }

    /** Same gated server command used by the former desk. Only the matching request is displayed. */
    private void loadFinance(AdminHubWire.PlayerRow row) {
        if (row != null && data.players().stream().noneMatch(p -> p.uuid().equals(row.uuid()) && p.name().equals(row.name()))) {
            showToast(false, "\u0418\u0433\u0440\u043e\u043a \u0432\u044b\u0448\u0435\u043b. \u041e\u0431\u043d\u043e\u0432\u0438\u0442\u0435 \u0441\u043f\u0438\u0441\u043e\u043a."); return;
        }
        if (row != null && !row.name().matches("[A-Za-z0-9_]{1,16}")) return;
        financeRequest = FINANCE_NEXT.updateAndGet(i -> i == Integer.MAX_VALUE ? 1 : i + 1);
        financeTarget = row == null ? "" : row.uuid();
        financeLabel = row == null ? "\u0421\u0432\u043e\u0434\u043a\u0430 \u0431\u0430\u043d\u043a\u0430" : row.name();
        financeDeadline = ticks + 240;
        financeReport = List.of("\u0417\u0430\u0433\u0440\u0443\u0436\u0430\u0435\u043c\u2026");
        scroll = 0;
        command("cmadmin finance " + financeRequest + (row == null ? "" : " " + row.name()));
    }

    public void offerDeskReport(DeskFrame frame) {
        if (frame.request() <= 0 || frame.request() != financeRequest) return;
        if (!frame.info().isEmpty() && !frame.info().equals(financeTarget)) return;
        if (!financeTarget.isEmpty() && data.players().stream().noneMatch(p -> p.uuid().equals(financeTarget))) {
            financeRequest = 0;
            financeReport = List.of("\u0418\u0433\u0440\u043e\u043a \u0432\u044b\u0448\u0435\u043b; \u0437\u0430\u043f\u0440\u043e\u0441\u0438\u0442\u0435 \u0434\u0430\u043d\u043d\u044b\u0435 \u0437\u0430\u043d\u043e\u0432\u043e.");
            return;
        }
        financeRequest = 0;
        financeReport = frame.data().lines().toList();
        if (tab == 6 && group == 3) scroll = 0;
    }

    private void open(int id) {
        int next = Math.clamp(id, 0, 7);
        if (next == tab) return;
        beginNavigation();
        View old = lastTab.get(next);
        if (old != null) { restore(old); return; }
        tab = next; group = 0; selected = ""; appealCode = ""; value = reason = "";
        reset();
    }

    private void section(int id) {
        if (group == id) return;
        beginNavigation();
        group = id; appealCode = ""; value = reason = "";
        View old = lastPanel.get(panelKey(tab, group, selected));
        if (old != null) restore(old); else reset();
    }

    @Override protected void navigate(int delta) {
        for (int i = 0; i < 8; i++) if (ORDER[i] == tab) { open(ORDER[Math.floorMod(i + delta, 8)]); return; }
    }

    @Override protected void menu() {
        for (int i = 0; i < 8; i++) {
            int id = ORDER[i];
            String title = id == 5 && !data.appeals().isEmpty() ? TITLES[id] + " (" + data.appeals().size() + ")"
                : id == 1 ? TITLES[id] + " (" + data.onlineCount() + ")"
                : TITLES[id];
            nav(i, 8, ICONS[id], title, tab == id, () -> open(id));
        }
    }

    private AdminHubWire.PlayerRow player() {
        for (var p : data.players()) if (p.uuid().equals(selected)) return p;
        return null;
    }

    @Override protected List<Crumb> breadcrumbs() {
        List<Crumb> list = new ArrayList<>();
        if (tab != 0) list.add(new Crumb("Админка", () -> open(0)));
        if (tab == 1 && player() != null) {
            list.add(new Crumb("Игроки", this::toList));
            list.add(new Crumb(player().name(), () -> section(0)));
            list.add(new Crumb(PLAYER_TABS[Math.clamp(group, 0, PLAYER_TABS.length - 1)], null));
        } else if (tab == 5 && group == 2 && !appealCode.isEmpty()) {
            list.add(new Crumb("Модерация", () -> section(0)));
            list.add(new Crumb("Апелляции", () -> { beginNavigation(); appealCode = ""; reason = ""; reset(); }));
            list.add(new Crumb(appealCode, null));
        } else {
            list.add(new Crumb(TITLES[tab], null));
            String sub = subTabName();
            if (!sub.isEmpty()) list.add(new Crumb(sub, null));
        }
        return list;
    }

    private String subTabName() {
        return switch (tab) {
            case 2 -> new String[]{"Время и погода", "Правила и миры", "Обслуживание"}[Math.clamp(group, 0, 2)];
            case 3 -> new String[]{"Событие", "Волны и фазы", "Босс R131", "Музыка"}[Math.clamp(group, 0, 3)];
            case 5 -> new String[]{"Блокировки", "Чат", "Апелляции", "Античит·Радар"}[Math.clamp(group, 0, 3)];
            case 6 -> new String[]{"Гриф · Модули", "Плагины сервера", "Журнал", "Банк"}[Math.clamp(group, 0, 3)];
            case 7 -> new String[]{"Доступ (Whitelist)", "Граница и миры", "Обслуживание"}[Math.clamp(group, 0, 2)];
            default -> "";
        };
    }

    @Override protected String heading() {
        return player() == null ? TITLES[tab] : "Игроки / " + player().name() + " / " + PLAYER_TABS[Math.clamp(group, 0, PLAYER_TABS.length - 1)];
    }

    @Override protected String caption() {
        String caption = switch (tab) {
            case 1 -> player() == null
                ? "Онлайн " + data.onlineCount() + " · кликни по игроку для карточки (7 вкладок + Гриф·Откат + AC)"
                : (int) player().hp() + "/" + (int) player().maxHp() + " HP · еда " + player().food()
                    + " · " + player().ping() + " мс · " + mode(player().mode()) + " · AC VL " + player().acVl();
            case 2 -> "Сложность: " + diffLabel(data.difficulty()) + " · Энд " + (data.endOpen() ? "открыт" : "закрыт") + " · Незер " + (data.netherOpen() ? "открыт" : "закрыт");
            case 3 -> phase() + " · " + (data.bossMaxHp() > 0 ? "Босс " + (int) data.bossHp() + " / " + (int) data.bossMaxHp() : "Волна " + data.eventWave());
            case 4 -> "Активных цехов варки · " + data.activeStills();
            case 5 -> "Баны: " + data.bannedCount() + " · Новых апелляций: " + data.appeals().size() + " · Чат: " + (data.globalChatMuted() ? "пауза" : "открыт");
            case 6 -> "Инструменты модулей, плагины и журнал действий администраторов";
            case 7 -> "Аптайм " + data.uptimeSec() / 3600 + " ч " + data.uptimeSec() / 60 % 60 + " мин · Белый список: " + (data.whitelist() ? "вкл" : "выкл") + " · Граница: " + data.borderRadius();
            default -> "Игроки " + data.onlineCount() + "/" + data.maxPlayers() + " · Админы " + data.adminCount() + " · Апелляции " + data.appeals().size()
                + (data.president().isEmpty() ? "" : " · Президент: " + data.president());
        };
        long age = Math.max(0, (System.nanoTime() - receivedAt) / 1_000_000_000L);
        return age >= 8 ? "\u0414\u0430\u043d\u043d\u044b\u0435 \u0443\u0441\u0442\u0430\u0440\u0435\u043b\u0438 (" + age + " \u0441) \u00b7 " + caption : caption;
    }

    private static String diffLabel(String raw) {
        if (raw == null) return "—";
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "peaceful" -> "Мирная";
            case "easy" -> "Лёгкая";
            case "normal" -> "Обычная";
            case "hard" -> "Сложная";
            default -> raw;
        };
    }

    private String phase() {
        return switch (data.eventPhase()) {
            case "RECOVERY_REQUIRED" -> "Пауза · нужно восстановление";
            case "COLLECTING" -> "Сбор осколков";
            case "READY_FOR_PLAYERS" -> "Ожидание на печатях";
            case "BOSS_ACTIVE" -> "Бой с боссом";
            case "BOSS_FINISH" -> "Финал победы (10% HP)";
            case "IDLE", "UNCONFIGURED" -> "Ожидание запуска";
            default -> data.eventPhase().replace("INTERMISSION_", "Печати · ").replace("WAVE_", "Волна ").replace('_', ' ');
        };
    }

    private List<DropOption> quickJumpOptions() {
        List<DropOption> opts = new ArrayList<>();
        opts.add(DropOption.section("Основные разделы"));
        opts.add(DropOption.item("Обзор сервера", "Главная телеметрия TPS/RAM и быстрые действия", WHITE, tab == 0, () -> open(0)));
        opts.add(DropOption.item("Игроки (" + data.onlineCount() + ")", "Список игроков онлайн и карточки", GREEN, tab == 1 && selected.isEmpty(), this::toList));
        opts.add(DropOption.item("Редактор данжа (/cmdungeon editor)", "Открыть полноценный визуальный редактор зон и триггеров", PURPLE, false, () -> command("cmdungeon editor")));
        opts.add(DropOption.item("3D-Студия данжа (/dunencounter studio)", "3D-мастерская дверей, маршрутов и мобов", BLUE, false, () -> { onClose(); command("dunencounter studio"); }));
        opts.add(DropOption.section("Безопасность и модерация"));
        opts.add(DropOption.item("Радар античита (AC R131)", "Живой радар, GrimAC Compat, Watchlist", BLUE, tab == 5 && group == 3, () -> jump(5, 3)));
        opts.add(DropOption.item("Апелляции банов (" + data.appeals().size() + ")", "Рассмотрение обращений игроков", data.appeals().isEmpty() ? WHITE : GOLD, tab == 5 && group == 2, () -> jump(5, 2)));
        opts.add(DropOption.item("Оффлайн Гриф·Откат", "Аудит и 2-фазный откат по нику", GOLD, tab == 6 && group == 0, () -> jump(6, 0)));
        opts.add(DropOption.item("Журнал действий админов", "Последние действия администрации", WHITE, tab == 6 && group == 2, () -> jump(6, 2)));
        opts.add(DropOption.section("Сервер и ивент"));
        opts.add(DropOption.item("Волны и босс Разлома", "Запуск волн 1–5/7 и фаз босса 1–4", GOLD, tab == 3 && group == 1, () -> jump(3, 1)));
        opts.add(DropOption.item("Правила мира и Энд/Незер", "PvP, KeepInv, доступ в измерения", WHITE, tab == 2 && group == 1, () -> jump(2, 1)));
        opts.add(DropOption.item("Белый список и граница", "Whitelist и радиус мира", WHITE, tab == 7 && group == 0, () -> jump(7, 0)));
        opts.add(DropOption.item("Плагины (Spark / BlueMap / LP)", "Прямые команды серверных плагинов", BLUE, tab == 6 && group == 1, () -> jump(6, 1)));
        if (!data.players().isEmpty()) {
            opts.add(DropOption.section("Быстро открыть игрока"));
            int shown = 0;
            for (var row : data.players()) {
                if (shown++ >= 8) break;
                String tag = row.acVl() > 0 ? " · AC:" + row.acVl() : "";
                opts.add(DropOption.item(row.name() + tag, "Открыть карточку " + row.name(),
                    row.acVl() >= 12 ? RED : row.supreme() ? GREEN : WHITE,
                    row.uuid().equals(selected), () -> selectPlayer(row.uuid(), false)));
            }
        }
        return opts;
    }

    @Override protected void controls() {
        if (tab == 0) field("Объявление в чат или заголовок для всех игроков", value, 150, s -> value = s);
        if (tab == 1 && selected.isEmpty()) field("Поиск игрока по нику (Ctrl+F)", query, 32, s -> query = s);
        if (tab == 1 && !selected.isEmpty()) {
            if (group == 0) field("Текст личного сообщения игроку", reason, 140, s -> reason = s);
            else if (group == 2) field("Поиск артефакта/набора или имя для именного предмета", value, 64, s -> value = s);
            else if (group == 3) field("Поиск по названию вещества", value, 48, s -> value = s);
            else if (group == 4) field("Поиск прикола (всего 31)", value, 32, s -> value = s);
            else if (group == 6) field("Причина предупреждения, мута, кика или бана", reason, 140, s -> reason = s);
        }
        if (tab == 6 && group == 0) field("Ник игрока для быстрого аудита/отката грифа (оффлайн тоже работает)", value, 32, s -> value = s);
        if (tab == 7 && group == 1) field("Новый радиус границы мира · 1000–100000", value, 8, s -> value = s);
        if (tab == 5 && group == 0) field("Поиск по банам или точный ник/UUID для разбана", value, 40, s -> value = s);
        if (tab == 5 && group == 1) field("Объявление для всех игроков", value, 150, s -> value = s);
        if (tab == 5 && group == 2 && !appealCode.isEmpty()) field("Комментарий к решению по апелляции", reason, 140, s -> reason = s);
        if (tab == 7 && group == 0) field("Поиск по списку или ник для добавления в whitelist", value, 16, s -> value = s);
    }

    private void send(String code, String target, String a, String b) { AdminHubClient.sendAction(code, target, a, b); }

    public void offerDimension(AdminHubWire.ConfirmDimension notice) {
        nonce = notice.nonce();
        dimension = notice.action();
        expires = System.nanoTime() + 10_000_000_000L;
        ask(notice.summary().split("Нажмите")[0], () -> {
            if (System.nanoTime() < expires) send(dimension, "", "", nonce);
            else showToast(false, "Подтверждение устарело.");
            nonce = "";
        });
    }

    private void item(String label, int color, Runnable fn) { cells.add(choice(label, color, fn)); }
    private void item(String label, String tip, int color, Runnable fn) { cells.add(choice(label, tip, color, fn)); }

    private void action(String label, String code, String arg, boolean confirm) {
        action(label, label, code, arg, confirm ? GOLD : WHITE, confirm);
    }

    private void action(String label, String tip, String code, String arg, int color, boolean confirm) {
        item(label, tip, color, () -> {
            Runnable run = () -> send(code, "", arg, "");
            if (confirm) ask(label + (arg.isEmpty() ? "?" : "? " + arg), run);
            else run.run();
        });
    }

    private void ev(String label, String cmd, boolean confirm) { action(label, "Команда ивента: /cmend " + cmd, "ev_cmd", cmd, confirm ? GOLD : WHITE, confirm); }

    private void target(String label, String code, String a, String b, boolean dangerous) {
        target(label, label, code, a, b, dangerous ? RED : WHITE, dangerous);
    }

    private void target(String label, String tip, String code, String a, String b, int color, boolean dangerous) {
        var p = player();
        String ref = p.name() + "#" + p.uuid();
        boolean required = Set.of("pm", "warn", "kick", "ban", "tempban").contains(code);
        item(label, tip, color, () -> {
            if (required && a.isBlank()) {
                showToast(false, code.equals("pm") ? "Введи сообщение в поле сверху." : "Укажи причину в поле сверху.");
                return;
            }
            Runnable run = () -> send(code, ref, a, b);
            if (dangerous) ask(label + " · " + p.name() + "? " + (required ? a : ""), run);
            else run.run();
        });
    }

    private void me(String label, String code) { target(label, code, "", "", false); }

    private void playerSubTabs() {
        if (wide >= 560) {
            String[] all = {"Помощь", "Гриф·Откат", "Предметы", "Вещества", "Приколы", "Режимы", "Санкции·AC", "← Список"};
            tabs(all, group, i -> { if (i == 7) toList(); else section(i); });
        } else {
            tabs(new String[]{"Помощь", "Гриф·Откат", "Предметы", "Вещества"}, group < 4 ? group : -1, this::section);
            tabs(new String[]{"Приколы", "Режимы", "Санкции·AC", "← Список"}, group >= 4 ? group - 4 : -1, i -> {
                if (i == 3) toList(); else section(i + 4);
            });
        }
    }

    private void players() {
        var p = player();
        if (p == null) {
            // Dropdown filter + sort toolbar on players list
            int fw = Math.min(200, (wide - 8) / 2);
            List<DropOption> fOpts = new ArrayList<>();
            for (int i = 0; i < PLAYER_FILTERS.length; i++) {
                int idx = i;
                fOpts.add(DropOption.item(PLAYER_FILTERS[i], playerFilterIdx == i, () -> { playerFilterIdx = idx; scroll = 0; }));
            }
            List<DropOption> sOpts = new ArrayList<>();
            for (int i = 0; i < PLAYER_SORTS.length; i++) {
                int idx = i;
                sOpts.add(DropOption.item(PLAYER_SORTS[i], playerSortIdx == i, () -> { playerSortIdx = idx; scroll = 0; }));
            }
            dropdownBtn(x, caret, fw, 18, "Фильтр: " + PLAYER_FILTERS[playerFilterIdx], "Отфильтровать список игроков", BLUE, fOpts);
            dropdownBtn(x + fw + 4, caret, fw, 18, "Сорт.: " + PLAYER_SORTS[playerSortIdx], "Сортировка списка игроков", WHITE, sOpts);
            caret += 22;

            if (data.players().isEmpty()) {
                info("Сейчас на сервере нет игроков онлайн.", DIM);
                return;
            }
            List<AdminHubWire.PlayerRow> rows = new ArrayList<>();
            String q = query.strip().toLowerCase(Locale.ROOT);
            for (var row : data.players()) {
                if (!q.isEmpty() && !row.name().toLowerCase(Locale.ROOT).contains(q)) continue;
                boolean pass = switch (playerFilterIdx) {
                    case 1 -> row.acVl() > 0;
                    case 2 -> row.frozen() || row.muted();
                    case 3 -> row.supreme() || row.op();
                    case 4 -> "survival".equalsIgnoreCase(row.mode());
                    default -> true;
                };
                if (pass) rows.add(row);
            }
            switch (playerSortIdx) {
                case 1 -> rows.sort(Comparator.comparingInt(AdminHubWire.PlayerRow::acVl).reversed().thenComparing(AdminHubWire.PlayerRow::name, String.CASE_INSENSITIVE_ORDER));
                case 2 -> rows.sort(Comparator.comparingInt(AdminHubWire.PlayerRow::ping).reversed().thenComparing(AdminHubWire.PlayerRow::name, String.CASE_INSENSITIVE_ORDER));
                case 3 -> rows.sort(Comparator.comparingDouble(AdminHubWire.PlayerRow::hp).thenComparing(AdminHubWire.PlayerRow::name, String.CASE_INSENSITIVE_ORDER));
                default -> rows.sort(Comparator.comparing(AdminHubWire.PlayerRow::name, String.CASE_INSENSITIVE_ORDER));
            }
            for (var row : rows) {
                String badge = !row.authOk() ? "вход" : row.frozen() ? "ЗАМОРОЖЕН" : row.muted() ? "МУТ"
                    : row.supreme() ? "владелец" : row.op() ? "админ" : mode(row.mode());
                String acTag = row.acVl() > 0 ? " · AC:" + row.acVl() : "";
                int color = !row.authOk() ? DIM : row.acVl() >= 12 ? RED : row.acVl() > 0 || row.frozen() ? GOLD : row.supreme() ? GREEN : WHITE;
                cells.add(choice(
                    row.name() + " · " + badge + acTag,
                    row.name() + " | " + (int) row.hp() + "/" + (int) row.maxHp() + " HP | " + row.ping() + " мс | " + row.dim() + " " + row.x() + "," + row.y() + "," + row.z() + " | AC VL " + row.acVl(),
                    color,
                    () -> selectPlayer(row.uuid(), false)
                ));
            }
            if (cells.isEmpty()) info("Нет игроков по выбранному фильтру и запросу.", DIM);
            grid(cells, wide > 430 ? 2 : 1);
            return;
        }

        playerSubTabs();
        // Rich player status strip WITH inline player-switcher dropdown!
        int stripY = caret;
        int swW = Math.min(168, Math.max(110, wide / 4));
        area(x, stripY, wide - swW - 4, 20, CARD);
        g.outline(x, stripY, wide - swW - 4, 20, p.acVl() >= 12 ? RED : p.frozen() ? GOLD : LINE);
        String flags = (p.supreme() ? " [ВЛАДЕЛЕЦ]" : p.op() ? " [OP]" : "")
            + (p.frozen() ? " · ЗАМОРОЖЕН" : "") + (p.muted() ? " · МУТ" : "") + (p.vanished() ? " · НЕВИДИМ" : "");
        text(p.dim().replace("minecraft:", "") + "  " + p.x() + " " + p.y() + " " + p.z()
            + "   ·   " + (int) p.hp() + "/" + (int) p.maxHp() + " HP   ·   " + p.ping() + " мс   ·   AC VL " + p.acVl() + flags,
            x + 6, stripY + 6, wide - swW - 16, p.acVl() >= 12 ? RED : p.acVl() > 0 ? GOLD : WHITE);

        List<DropOption> switchOpts = new ArrayList<>();
        switchOpts.add(DropOption.section("Переключить игрока (вкладка сохранится)"));
        for (var row : data.players()) {
            String tag = row.acVl() > 0 ? " · AC:" + row.acVl() : "";
            switchOpts.add(DropOption.item(row.name() + tag,
                row.name() + " · " + (int) row.hp() + " HP · " + row.ping() + " мс",
                row.acVl() >= 12 ? RED : row.supreme() ? GREEN : WHITE,
                row.uuid().equals(selected),
                () -> selectPlayer(row.uuid(), true)));
        }
        dropdownBtn(x + wide - swW, stripY, swW, 20, "Игрок: " + p.name(), "Быстро переключиться на другого игрока", BLUE, switchOpts);
        caret += 24;

        if (!p.authOk()) { info("Игрок ещё не завершил вход (/login). Действия станут доступны после авторизации.", GOLD); return; }

        int cols = wide >= 460 ? 3 : 2;
        if (group == 0) {
            target("Инвентарь", "Открыть и редактировать инвентарь игрока вживую", "open_inv", "", "", GREEN, false);
            target("Эндер-сундук", "Открыть эндер-сундук игрока", "open_ec", "", "", GREEN, false);
            target("Полный сброс", "Вылечить, снять трип, остановить приколы и сбросить физику", "full_restore", "", "", GREEN, false);
            me("Лечить", "heal");
            me("Накормить", "feed");
            me("Потушить", "extinguish");
            me("К игроку", "tp_to");
            target("Позвать к себе", "tp_here", "", "", true);
            target("На спавн", "tp_spawn", "", "", true);
            target("На арену", "tp_arena", "", "", true);
            target("Починить руку", "Восстановить прочность предмета в главной руке", "repair_hand", "", "", GOLD, false);
            target("Забрать из руки", "Изъять предмет из руки игрока к себе", "take_hand", "", "", RED, true);
            target("Очистить инв.", "Полностью очистить инвентарь игрока", "clear_inv", "", "", RED, true);
            target("Убрать эффекты", "clear_effects", "", "", true);
            target("+10 ур. опыта", "xp_add", "10", "", false);
            target("Сбросить опыт", "xp_clear", "", "", true);
            target("Личное сообщ.", "Отправить личное сообщение игроку (текст из поля сверху)", "pm", reason, "", BLUE, false);
            me("Сводка игрока", "player_report");
            me("Этап данжа", "route_player");
            me("Подсказка пути", "route_hint");
        } else if (group == 1) {
            // ===== SMART GRIEF FORENSICS & TWO-PASS ROLLBACK WITH REAL DROPDOWNS =====
            int winMin = GRIEF_WINDOWS[griefWinIdx];
            int rad = GRIEF_RADII[griefRadIdx];
            String modeKey = GRIEF_MODES[griefModeIdx];
            String radModeArg = rad + "|" + modeKey;
            info("Антигриф R131: выбери параметры ниже через списки или выдели зону жезлом для 3D-чертежа как в Litematica.", DIM);

            int dw = (wide - 8) / 3;
            List<DropOption> winOpts = new ArrayList<>();
            for (int i = 0; i < GRIEF_WINDOW_LABELS.length; i++) {
                int idx = i;
                winOpts.add(DropOption.item(GRIEF_WINDOW_LABELS[i], griefWinIdx == i, () -> griefWinIdx = idx));
            }
            List<DropOption> radOpts = new ArrayList<>();
            for (int i = 0; i < GRIEF_RADIUS_LABELS.length; i++) {
                int idx = i;
                radOpts.add(DropOption.item(GRIEF_RADIUS_LABELS[i], griefRadIdx == i, () -> griefRadIdx = idx));
            }
            List<DropOption> modeOpts = new ArrayList<>();
            for (int i = 0; i < GRIEF_MODE_LABELS.length; i++) {
                int idx = i;
                modeOpts.add(DropOption.item(GRIEF_MODE_LABELS[i], griefModeIdx == i, () -> griefModeIdx = idx));
            }
            dropdownBtn(x, caret, dw, 19, "Период: " + GRIEF_WINDOW_LABELS[griefWinIdx], "Временное окно поиска ущерба", BLUE, winOpts);
            dropdownBtn(x + dw + 4, caret, dw, 19, "Радиус: " + GRIEF_RADIUS_LABELS[griefRadIdx], "Весь мир или радиус вокруг тебя", BLUE, radOpts);
            dropdownBtn(x + (dw + 4) * 2, caret, wide - (dw + 4) * 2, 19, "Режим: " + GRIEF_MODE_LABELS[griefModeIdx], "Что именно откатывать", GOLD, modeOpts);
            caret += 24;

            target("Сводка ущерба (чат)", "Показать в чате: что сломано, чем сломано, время, координаты и кнопки [ТП]",
                "grief_inspect", String.valueOf(winMin), radModeArg, GREEN, false);
            target("ТП к очагу грифа", "Телепортироваться в центр зоны, где игрок ломал/взрывал блоки",
                "grief_tp_hotspot", String.valueOf(winMin), "", BLUE, false);
            target("Предпросмотр (20с)", "Подсветить частицами (зелёный = восстановить, огонь = убрать) затронутые блоки",
                "grief_preview", String.valueOf(winMin), radModeArg, GOLD, false);
            target("УМНЫЙ ОТКАТ ПОСТРОЙКИ", "Выполнить 2-фазный откат блоков + содержимого сундуков (" + GRIEF_WINDOW_LABELS[griefWinIdx] + ", " + GRIEF_RADIUS_LABELS[griefRadIdx] + ")",
                "grief_rollback", String.valueOf(winMin), radModeArg, GREEN, true);
            target("Убрать лаву / огонь / TNT", "Хирургически убрать только разлитую лаву, огонь, воду и поставленные блоки",
                "grief_rollback_hazards", String.valueOf(winMin), String.valueOf(rad), GOLD, true);
            action("Отменить последний откат", "Вернуть мир в состояние до твоего последнего отката (Undo с NBT)",
                "grief_undo", "", RED, true);
            action("3D-Чертёж зоны (Litematica)", "Открыть шкалу времени, авто-детектор разрушения и 3D-призрак выделенной зоны",
                "grief_zone_ui", "", BLUE, false);
            action("Жезл зоны / инспектора", "ЛКМ=точка 1, ПКМ=точка 2 (3D-чертёж), Shift+ПКМ по блоку=история, в воздух=шкала",
                "grief_wand", "", WHITE, false);
        } else if (group == 2) {
            String dest = handMode ? "hand" : "inv";
            List<DropOption> destOpts = List.of(
                DropOption.item("В главную руку", "Выдать прямо в руку (текущий предмет сохранится)", GREEN, handMode, () -> handMode = true),
                DropOption.item("В инвентарь", "Положить в свободный слот инвентаря", WHITE, !handMode, () -> handMode = false)
            );
            dropdownBtn(x, caret, 200, 18, "Куда выдавать: " + (handMode ? "В руку" : "В инвентарь"), "Выбор места выдачи предметов", GREEN, destOpts);
            caret += 22;

            String customName = value.strip();
            if (!customName.isEmpty()) {
                target("Меч «" + customName + "»", "Выдать именной незеритовый меч", "give_named_item", "netherite_sword|" + dest, customName, GOLD, false);
                target("Тотем «" + customName + "»", "Выдать именной тотем", "give_named_item", "totem_of_undying|" + dest, customName, GOLD, false);
                target("Печенька «" + customName + "»", "Выдать именную печеньку", "give_named_item", "cookie|" + dest, customName, GOLD, false);
            }
            if (match("незерит комплект броня меч")) target("Набор: Незерит", "Незеритовая броня, меч, кирка и щит", "give_kit", "netherite", "", GOLD, false);
            if (match("элитры фейерверк полет")) target("Набор: Элитры", "Элитры + 64 фейерверка", "give_kit", "elytra", "", GOLD, false);
            if (match("тотемы яблоки")) target("Набор: Тотемы ×3", "3 тотема и 8 золотых яблок", "give_kit", "totems", "", GOLD, false);
            if (match("еда морковь яблоки")) target("Набор: Еда", "64 золотых моркови + 16 яблок", "give_kit", "food", "", GOLD, false);
            if (match("инструменты алмазные кирка")) target("Набор: Инструменты", "Алмазная кирка, топор, лопата, факелы", "give_kit", "tools", "", GOLD, false);
            if (match("варка завод котел")) target("Набор: Варка", "Полный комплект для постройки завода варки", "give_kit", "brew", "", GOLD, false);
            if (match("заряд разлома ивент")) target("Заряд Разлома", "give_event_item", "charge", dest, false);
            if (match("печать разлома ивент")) target("Печать Разлома", "give_event_item", "seal", dest, false);
            if (match("записка разлома ивент")) target("Записка Разлома", "give_event_item", "note", dest, false);
            String[] bpNames = {"Чертёж · Основа", "Чертёж · Медь", "Чертёж · Корпус", "Чертёж · Цех"};
            for (int i = 0; i < 4; i++) if (match(bpNames[i])) target(bpNames[i], "give_event_item", "blueprint_" + i, dest, false);
            List<Artifacts.ArtifactItem> arts = new ArrayList<>(Artifacts.ITEMS.values());
            arts.sort(Comparator.comparing(Artifacts.ArtifactItem::label, String.CASE_INSENSITIVE_ORDER));
            for (var art : arts) {
                if (!match(art.label()) && !match(art.id())) continue;
                target(art.label(), "Артефакт (" + art.id() + ") → " + (handMode ? "в руку" : "в инвентарь"),
                    "give_artifact", art.id(), dest, WHITE, false);
            }
            if (cells.isEmpty()) info("По запросу ничего не найдено — очисти поиск или введи имя для именного предмета.", DIM);
        } else if (group == 3) {
            List<DropOption> dModeOpts = List.of(
                DropOption.item("Выдать предметом в руку", "Игрок сам решит когда применить", WHITE, !drugApplyMode, () -> drugApplyMode = false),
                DropOption.item("Наложить эффект сразу", "Мгновенно применить трип и бонусы", GOLD, drugApplyMode, () -> drugApplyMode = true)
            );
            dropdownBtn(x, caret, 220, 18, "Действие: " + (drugApplyMode ? "Наложить эффект" : "Выдать предмет"), "Режим клика по веществам ниже", GOLD, dModeOpts);
            caret += 22;

            target("Сбросить трип", "Снять активный трип, GLSL-шейдер, голос и эффекты (маяки сохраняются)", "trip_clear", "", "", GREEN, false);
            target("Полный детокс", "Снять трип и обнулить толерантность/ломку", "trip_detox", "", "", GREEN, false);
            action("Детокс всем онлайн", "Снять активные трипы и перегрузку со всех игроков на сервере", "trip_clear_all", "full", GOLD, true);
            target("Статус трипа", "Показать активный трип и стадию нагрузки", "trip_status", "", "", BLUE, false);
            target("Выдать всё", "По одному предмету каждого вида", "trip_all", "", "inv", GREEN, true);
            var catalog = new ArrayList<>(NarcoticsModule.ITEMS.entrySet());
            catalog.sort(Comparator.comparing(e -> NarcoticsModule.nameOf(e.getKey()), String.CASE_INSENSITIVE_ORDER));
            for (var entry : catalog) {
                String id = entry.getKey(), name = NarcoticsModule.nameOf(id);
                if (!match(name) && !match(id)) continue;
                var type = entry.getValue().type();
                String tip = "Польза: " + NarcoticsModule.perkSummary(type) + " | Трип: " + NarcoticsModule.tripSummary(type);
                if (drugApplyMode) target("Эффект · " + name, tip, "trip_give", id, "", GOLD, true);
                else target("Выдать · " + name, tip, "trip_item", id, "hand", WHITE, false);
            }
        } else if (group == 4) {
            target("Остановить все", "Мгновенно остановить все приколы и вернуть атрибуты игрока", "prank_stop", "", "", RED, false);
            for (var entry : AdminPrankEngine.PRANK_LABELS.entrySet()) {
                if (!match(entry.getValue()) && !match(entry.getKey())) continue;
                target(entry.getValue(), "Безопасный многоэтапный прикол", "prank", entry.getKey(), "", GOLD, false);
            }
            for (int i = 0; i < AdminPrankEngine.CLASSIC_SCENE_NAMES.length; i++) {
                String label = AdminPrankEngine.CLASSIC_SCENE_NAMES[i];
                if (!match(label)) continue;
                target(label, "Классический розыгрыш", "prank", "scene_" + (i + 1), "", WHITE, false);
            }
        } else if (group == 5) {
            for (String s : new String[]{"survival", "creative", "adventure", "spectator"}) {
                boolean active = s.equalsIgnoreCase(p.mode());
                target((active ? "✓ " : "") + mode(s), "Переключить режим игры", "gamemode", s, "", active ? GREEN : WHITE, true);
            }
            target("Полёт вкл/выкл", "fly", "", "", false);
            target("Бессмертие (God)", "Переключить неуязвимость игрока", "godmode", "", "", GOLD, false);
            target(p.vanished() ? "Сделать видимым" : "Скрыть игрока", "vanish", "", "", false);
            target("Подсветка", "Свечение сквозь стены", "glowing", "", "", WHITE, false);
            target("Ночное зрение", "Ночное зрение", "night_vision", "", "", WHITE, false);
            target("Наблюдать за ним", "spectate", "", "", true);
            action("Вернуться назад", "Вернуться в исходную точку после наблюдения", "return_visit", "", GREEN, false);
            target("Рост 0.45×", "scale", "0.45", "", false);
            target("Рост 1×", "scale", "1.0", "", false);
            target("Рост 2×", "scale", "2.0", "", false);
            target("Скорость 0.5×", "speed", "0.05", "", false);
            target("Скорость 1×", "speed", "0.10", "", false);
            target("Скорость 2×", "speed", "0.20", "", false);
            target("Гравитация: Луна", "gravity", "0.02", "", false);
            target("Гравитация: 1×", "gravity", "0.08", "", false);
            target("Гравитация: Тяж.", "gravity", "0.18", "", false);
            target("Сбросить физику", "Вернуть рост, скорость, гравитацию и снять God", "reset_attrs", "", "", GREEN, false);
        } else {
            target("Живая проверка AC", "Отправить внеочередной HMAC-запрос аттестации клиенту прямо сейчас", "ac_recheck", "", "", BLUE, false);
            target("Инспект AC · Риск", "Показать Risk Score, Grim 5м, версию лаунчера, моды и VL", "ac_inspect", "", "", BLUE, false);
            target("Полёт-льгота 5м", "Временное освобождение полёта/движения на 300 с (без отключения AC)", "ac_exempt", "300", "", GREEN, false);
            target("Сбросить AC VL", "Обнулить счётчики нарушений античита", "ac_reset", "", "", GOLD, true);
            target(p.frozen() ? "Разморозить" : "Заморозить", "freeze", "", "", true);
            target(p.muted() ? "Снять мут" : "Выдать мут чата", "mute", reason, "", true);
            target("Предупредить", "warn", reason, "", true);
            target("Кикнуть", "kick", reason, "", true);
            for (String days : new String[]{"1", "7", "30"}) target("Бан · " + days + " дн.", "tempban", reason, days, true);
            target("Бан навсегда", "ban", reason, "", true);
        }
        playerActionGrid(cols);
    }

    private void playerActionGrid(int cols) {
        final int originalBottom = bottom;
        int rowCount = Math.max(1, (bottom - caret) / 22);
        int fullRows = (cells.size() + cols - 1) / cols;
        if (fullRows > rowCount && originalBottom - caret >= 44) {
            bottom = originalBottom - 22;
            grid(cells, cols);
            bottom = originalBottom;
            int visible = Math.max(1, (originalBottom - 22 - caret) / 22);
            int first = scroll * cols + 1, last = Math.min(cells.size(), (scroll + visible) * cols);
            int by = originalBottom - 20;
            btn(x, by, 28, 18, "‹", "Предыдущая страница", DIM, scroll > 0 ? () -> scroll = Math.max(0, scroll - visible) : null);
            btn(x + wide - 28, by, 28, 18, "›", "Следующая страница", GREEN, scroll < limit ? () -> scroll = Math.min(limit, scroll + visible) : null);
            text(first + "–" + last + " / " + cells.size() + " действий", x + 34, by + 5, Math.max(1, wide - 68), WHITE);
        } else {
            grid(cells, cols);
        }
    }

    private static String mode(String key) {
        return switch (key.toLowerCase(Locale.ROOT)) {
            case "survival" -> "Выживание";
            case "adventure" -> "Приключение";
            case "creative" -> "Творчество";
            case "spectator" -> "Зритель";
            default -> key;
        };
    }

    private boolean match(String s) { return s.toLowerCase(Locale.ROOT).contains(value.strip().toLowerCase(Locale.ROOT)); }

    private void metric(int col, int totalCols, String title, String val, double fraction, int color) {
        int stride = (wide + 4) / totalCols, a = x + stride * col;
        area(a, caret, stride - 4, 34, CARD);
        g.outline(a, caret, stride - 4, 34, 0x662b3b47);
        text(title, a + 6, caret + 4, stride - 14, DIM);
        text(val, a + 6, caret + 17, stride - 14, color);
        area(a, caret + 32, stride - 4, 2, LINE);
        area(a, caret + 32, Math.max(1, (int) ((stride - 4) * Math.clamp(fraction, 0.0, 1.0))), 2, color);
    }

    private String state(String label, boolean on) { return label + " · " + (on ? "вкл" : "выкл"); }

    @Override protected void content() {
        cells.clear();
        String backTip = back.isEmpty() ? "" : back.peekLast().label();
        String fwdTip = forward.isEmpty() ? "" : forward.peekLast().label();
        if (wide < 350) {
            int b = 24, refresh = 28;
            btn(x, caret, b, 17, "\u2039", backTip, WHITE, back.isEmpty() ? null : () -> stepHistory(true));
            btn(x + b + 4, caret, b, 17, "\u203a", fwdTip, WHITE, forward.isEmpty() ? null : () -> stepHistory(false));
            int qx = x + (b + 4) * 2;
            dropdownBtn(qx, caret, Math.max(20, wide - (b + 4) * 2 - refresh - 4), 17, "\u041f\u0435\u0440\u0435\u0439\u0442\u0438", "\u0411\u044b\u0441\u0442\u0440\u043e\u0435 \u043c\u0435\u043d\u044e", GREEN, quickJumpOptions());
            btn(x + wide - refresh, caret, refresh, 17, "\u21bb", "\u041e\u0431\u043d\u043e\u0432\u0438\u0442\u044c", BLUE, () -> AdminHubClient.requestRefresh(tab));
            caret += 22;
        } else {
        navBar(!back.isEmpty(), backTip, () -> stepHistory(true),
            !forward.isEmpty(), fwdTip, () -> stepHistory(false),
            "Перейти", quickJumpOptions(),
            () -> AdminHubClient.requestRefresh(tab));
        }

        int cols = wide >= 450 ? 3 : 2;
        switch (tab) {
            case 0 -> {
                int metricCols = wide < 450 && bottom - caret >= 126 ? 2 : 4;
                metric(0, metricCols, "Игроки", data.onlineCount() + " / " + data.maxPlayers(), data.onlineCount() / (double) Math.max(1, data.maxPlayers()), GREEN);
                metric(1, metricCols, "TPS / MSPT", String.format(Locale.ROOT, "%.1f · %.1fмс", data.tps(), data.mspt()), data.tps() / 20.0, data.tps() < 18 ? RED : GREEN);
                double ram = data.heapUsedMb() / (double) Math.max(1, data.heapMaxMb());
                if (metricCols == 2) caret += 39;
                metric(2 % metricCols, metricCols, "Память", data.heapUsedMb() + "/" + data.heapMaxMb() + " МБ", ram, ram > 0.85 ? RED : GOLD);
                metric(3 % metricCols, metricCols, "Апелляции / Баны", data.appeals().size() + " новых · " + data.bannedCount(), Math.min(1.0, data.appeals().size() / 5.0), data.appeals().isEmpty() ? BLUE : GOLD);
                caret += 39;

                int px = x;
                pill(px, caret, "Разлом: " + phase(), "IDLE".equals(data.eventPhase()) || "UNCONFIGURED".equals(data.eventPhase()) ? DIM : GOLD);
                px += font.width("Разлом: " + phase()) + 18;
                if (px + 100 < x + wide) {
                    String wl = data.whitelist() ? "Whitelist: ВКЛ" : "Вход: открыт";
                    pill(px, caret, wl, data.whitelist() ? GOLD : GREEN);
                    px += font.width(wl) + 18;
                }
                if (px + 110 < x + wide) {
                    String st = "Цехов варки: " + data.activeStills();
                    pill(px, caret, st, BLUE);
                }
                caret += 20;

                sectionHeader("Быстрые переходы и управление", "R131", GREEN);
                item("Игроки (" + data.onlineCount() + ")", "Полная карточка игрока: Гриф·Откат, инвентарь, предметы, вещества, приколы, AC", GREEN, () -> open(1));
                item("Радар AC и апелляции", "Живой античит, GrimAC Compat, Watchlist и разбор банов", data.appeals().isEmpty() ? BLUE : GOLD, () -> jump(5, data.appeals().isEmpty() ? 3 : 2));
                action("Детокс всем онлайн", "Снять активные трипы и перегрузку со всех игроков онлайн", "trip_clear_all", "full", GOLD, true);
                action("Жезл инспектора грифа", "ПКМ по блоку покажет кто, чем и когда сломал или взорвал постройку", "grief_wand", "", GOLD, false);
                item("Редактор данжа", "Открыть визуальный редактор зон, триггеров, логики и 2D-план данжа", PURPLE, () -> command("cmdungeon editor"));
                item("Управление Разломом", "Волны 1–5 и 7, босс 1–4 фазы, переход R10", GOLD, () -> open(3));
                item("Плагины и модули", "Гриф-откат, Выборы, Экономика, Варка, BlueMap, Spark, LuckPerms", BLUE, () -> open(6));
                item("Правила мира", "PvP, KeepInv, погода, Энд/Незер", WHITE, () -> jump(2, 1));
                item("Доступ и граница", "Белый список, радиус мира, обслуживание", WHITE, () -> open(7));
                action("Объявление в чат", "Отправить сообщение из поля сверху всем игрокам", "broadcast", value, BLUE, true);
                action("Баннер на экран", "Показать заголовок из поля сверху всем игрокам", "title_all", value, BLUE, true);
                action("Вернуться из слежки", "Вернуть позицию и режим после наблюдения за игроком", "return_visit", "", WHITE, false);
                action("Сохранить мир", "Принудительно сохранить чанки и конфиги", "save_all", "", GOLD, true);
                item("Журнал действий", "Последние операции администраторов", WHITE, () -> jump(6, 2));
                action("Статус AC R131", "Показать сводку античита, GrimCompat и Watchlist", "ac_status", "", BLUE, false);
            }
            case 1 -> { players(); return; }
            case 2 -> {
                tabs(new String[]{"Время и погода", "Правила и миры", "Обслуживание"}, group, this::section);
                if (group == 0) {
                    int dw = (wide - 8) / 3;
                    List<DropOption> timeOpts = List.of(
                        DropOption.item("Утро (day)", false, () -> send("time_set", "", "day", "")),
                        DropOption.item("Полдень (noon)", false, () -> send("time_set", "", "noon", "")),
                        DropOption.item("Закат (sunset)", false, () -> send("time_set", "", "sunset", "")),
                        DropOption.item("Ночь (night)", false, () -> send("time_set", "", "night", ""))
                    );
                    String curW = data.thundering() ? "Гроза" : data.raining() ? "Дождь" : "Ясно";
                    List<DropOption> weatherOpts = List.of(
                        DropOption.item("Ясно", !data.raining() && !data.thundering(), () -> send("weather_set", "", "clear", "")),
                        DropOption.item("Дождь", data.raining() && !data.thundering(), () -> send("weather_set", "", "rain", "")),
                        DropOption.item("Гроза", data.thundering(), () -> send("weather_set", "", "thunder", ""))
                    );
                    List<DropOption> diffOpts = new ArrayList<>();
                    String[] dKeys = {"peaceful", "easy", "normal", "hard"};
                    String[] dLbls = {"Мирная", "Лёгкая", "Обычная", "Сложная"};
                    for (int i = 0; i < dKeys.length; i++) {
                        String dk = dKeys[i], dl = dLbls[i];
                        diffOpts.add(DropOption.item(dl, dk.equalsIgnoreCase(data.difficulty()),
                            () -> ask("Изменить сложность на «" + dl + "»?", () -> send("difficulty", "", dk, ""))));
                    }
                    dropdownBtn(x, caret, dw, 19, "Время суток", "Быстрая смена времени", BLUE, timeOpts);
                    dropdownBtn(x + dw + 4, caret, dw, 19, "Погода: " + curW, "Текущая погода и смена", BLUE, weatherOpts);
                    dropdownBtn(x + (dw + 4) * 2, caret, wide - (dw + 4) * 2, 19, "Сложность: " + diffLabel(data.difficulty()), "Сложность мира", GOLD, diffOpts);
                    caret += 24;

                    presets("time_set", "day noon sunset night", "Утро|Полдень|Закат|Ночь", false);
                    presets("weather_set", "clear rain thunder", "Ясно|Дождь|Гроза", false);
                    presets("difficulty", "peaceful easy normal hard", "Мирная|Лёгкая|Обычная|Сложная", true);
                } else if (group == 1) {
                    String[] keys = {"pvp", "keep_inv", "mob_grief", "mob_spawn", "daylight", "weather"};
                    String[] labels = {"PvP", "Вещи при смерти", "Урон блокам", "Спавн мобов", "Смена дня", "Смена погоды"};
                    boolean[] flags = {data.pvp(), data.keepInv(), data.mobGrief(), data.mobSpawn(), data.advanceTime(), data.advanceWeather()};
                    for (int i = 0; i < keys.length; i++) action(state(labels[i], flags[i]), "Переключить правило мира", "gamerule_toggle", keys[i], flags[i] ? GREEN : GOLD, true);
                    action(data.endOpen() ? "Закрыть Энд" : "Открыть Энд", "Двухшаговое подтверждение доступа в Энд", "end_toggle", "", data.endOpen() ? RED : GREEN, false);
                    action(data.netherOpen() ? "Закрыть Незер" : "Открыть Незер", "Двухшаговое подтверждение доступа в Незер", "nether_toggle", "", data.netherOpen() ? RED : GREEN, false);
                } else {
                    info("Доступ, граница мира и очистка находятся в разделе «Сервер».", DIM);
                    item("Белый список", GREEN, () -> open(7));
                    item("Граница мира", WHITE, () -> jump(7, 1));
                    item("Очистка дропа/мобов", WHITE, () -> jump(7, 2));
                }
            }
            case 3 -> {
                tabs(new String[]{"Событие", "Волны и фазы", "Босс R131", "Музыка"}, group, this::section);
                if (group == 0) {
                    if ("RECOVERY_REQUIRED".equals(data.eventPhase())) {
                        info("Требуется восстановление · нажми «Сводка» чтобы проверить преграды арены.", GOLD);
                    } else info("Управление ивентом «Разлом Энда» на малой арене R41.", DIM);
                    item("Данж и ядро", "Открыть редактор данжа, триггеры и ядро допуска", PURPLE, () -> command("cmdungeon editor"));
                    ev("Сводка и преграды", "status", false);
                    ev("Продолжить", "resume", true);
                    item("Остановить и вернуть арену", "Завершить попытку и восстановить блоки арены", RED, () -> ask("Завершить попытку и вернуть блоки арены?", () -> send("ev_cmd", "", "stop", "")));
                    ev("Принудит. старт", "start", true);
                    action("Телепорт на арену", "Переместиться в центр арены Разлома", "ev_tp_arena", "", BLUE, false);
                } else if (group == 1) {
                    info("Репетиционный режим: без наград и открытия Энда. Волна VI — архивная.", GOLD);
                    for (int i : new int[]{1, 2, 3, 4, 5, 7}) ev("Волна " + i, "wave " + i, true);
                    for (int i = 1; i <= 4; i++) ev("Фаза босса " + i, "phase " + i, true);
                } else if (group == 2) {
                    info("Все утверждённые атаки I–IV фаз, точный переход R10 и победа на 10% HP.", DIM);
                    ev("Переход III→IV (R10)", "cinematic 4", true);
                    ev("Синематик III фазы", "cinematic 3", true);
                    ev("Урон боссу 150", "damage 150", true);
                    ev("Урон боссу 1000", "damage 1000", true);
                    ev("Убрать босса", "despawn", true);
                    ev("Убрать мобов волн", "clearmobs", true);
                } else {
                    presets("ev_cmd", "boss_awakening boss_rift boss_overload boss_last_seal victory stop", "Пробуждение|Разлом|Перегрузка|IV Печать|Победа|Выключить", false);
                }
            }
            case 4 -> {
                info("Сборка и разборка цеха: железный слиток + Shift + ПКМ по котлу или люку.", DIM);
                action("Статус цехов", "brew_cmd", "status", false);
                action("К ближайшему цеху", "brew_tp_nearest", "", false);
                action("Получить набор", "brew_kit", "", true);
                action("Охладить все цехи", "brew_cmd", "cool", true);
                action("Смыть налёт големов", "brew_cmd", "wash", true);
                String[] types = {"Основа", "Медь", "Корпус", "Цех"};
                for (int i = 0; i < 4; i++) action("Чертёж · " + types[i], "brew_cmd", "blueprint " + i, false);
            }
            case 5 -> {
                tabs(new String[]{"Блокировки", "Чат", "Апелляции (" + data.appeals().size() + ")", "Античит·Радар"}, group, this::section);
                if (group == 0) {
                    cols = 1;
                    String id = value.strip();
                    if (!id.isEmpty()) item("Снять бан · " + id, "Разбанить по точному нику или UUID", GOLD, () -> ask("Снять бан · " + id + "?", () -> send("pardon", id, "", "")));
                    for (var row : data.bans()) {
                        var r = row.split("[|]", 3);
                        if (r.length < 3 || (!match(r[0]) && !match(r[1]) && !match(r[2]))) continue;
                        cells.add(choice(r[0] + "   ·   " + r[2], "Снять блокировку " + r[0] + " (" + r[1] + ")", WHITE, () -> ask("Снять бан · " + r[0] + "? " + r[2], () -> send("pardon", r[1], "", ""))));
                    }
                    if (data.bans().isEmpty()) info("Активных блокировок на сервере нет.", DIM);
                    else if (data.bannedCount() > data.bans().size()) info("Показаны первые 128 · для остальных введи точный ник или UUID сверху", GOLD);
                    item("Открыть список игроков", GREEN, () -> open(1));
                } else if (group == 1) {
                    info(data.globalChatMuted() ? "Общий чат сейчас ОТКЛЮЧЁН для обычных игроков" : "Общий чат открыт", data.globalChatMuted() ? RED : GREEN);
                    action(data.globalChatMuted() ? "Включить общий чат" : "Приостановить чат", "chat_mute_toggle", "", true);
                    action("Очистить чат у всех", "chat_clear", "", true);
                    action("Объявление в чат", "broadcast", value, true);
                    action("Баннер на экран", "title_all", value, true);
                } else if (group == 2) {
                    AdminHubWire.AppealRow picked = null;
                    for (var a : data.appeals()) if (a.code().equals(appealCode)) { picked = a; break; }
                    if (picked != null) {
                        cols = 2;
                        var ap = picked;
                        area(x, caret, wide, 34, CARD);
                        g.outline(x, caret, wide, 34, GOLD);
                        text("Апелляция " + ap.code() + "  ·  " + ap.player(), x + 6, caret + 5, wide - 12, GREEN);
                        text("Правило: " + ap.rule() + "   ·   Дата: " + ap.created(), x + 6, caret + 19, wide - 12, WHITE);
                        caret += 40;
                        item("Шаблон: Ложное срабатывание", "Подставить комментарий одобрения", BLUE, () -> { reason = "Ложное срабатывание подтверждено, бан снят."; reset(); });
                        item("Шаблон: Чит подтверждён", "Подставить комментарий отклонения", GOLD, () -> { reason = "Нарушение подтверждено журналом античита."; reset(); });
                        item("Одобрить и разбанить", "Снять бан, очистить VL и Watchlist игрока", GREEN, () -> ask("Одобрить " + ap.code() + " и разбанить " + ap.player() + "?", () -> { send("ac_approve", ap.code(), reason, ""); appealCode = ""; reason = ""; reset(); }));
                        item("Отклонить обращение", "Оставить бан в силе с указанным комментарием", RED, () -> ask("Отклонить " + ap.code() + " (" + ap.player() + ")?", () -> { send("ac_reject", ap.code(), reason, ""); appealCode = ""; reason = ""; reset(); }));
                        item("← К списку обращений", WHITE, () -> { beginNavigation(); appealCode = ""; reason = ""; reset(); });
                    } else {
                        cols = 1;
                        if (data.appeals().isEmpty()) info("Нерассмотренных апелляций нет. Полные досье также доступны на copimine.ru/#admin/moderation.", DIM);
                        for (var a : data.appeals()) {
                            item(a.code() + "  ·  " + a.player() + "  ·  " + a.rule() + "  (" + a.created() + ")", "Открыть и рассмотреть апелляцию " + a.code(), GOLD, () -> { beginNavigation(); appealCode = a.code(); reason = ""; reset(); });
                        }
                    }
                } else {
                    info("Живой античит R131: 3-мин heartbeat, 18 детектов, GrimAC Compat 2.3.76 и связь с треем лаунчера.", DIM);
                    action("Статус AC R131", "Показать сводку: аттестации, перепроверки, Grim 5м, Watchlist, баны", "ac_status", "", GREEN, false);
                    action("Живой радар (Риск)", "Вывести Risk Score, Grim 5м и VL всех игроков онлайн в чат", "ac_live", "", BLUE, false);
                    action("Перепроверить всех", "Отправить немедленный HMAC-recheck всем игрокам онлайн", "ac_recheck_all", "", GOLD, true);
                    action("Список Watchlist", "Показать игроков под повышенным наблюдением", "ac_watchlist", "", GOLD, false);
                    action("Последние инциденты", "Последние 15 флагов, киков и автобанов", "ac_incidents", "", WHITE, false);
                    action("Список досье банов", "Коды CM-AC-XXXXXX на диске сервера", "ac_appeals_list", "", WHITE, false);
                    action("Оповещения GrimAC", "Включить/выключить вывод оповещений GrimAC в чат", "server_cmd", "grim alerts", BLUE, false);
                    action("Перечитать конфиг AC", "Перезагрузить config/copimine/anticheat.properties", "ac_reload", "", GOLD, false);
                }
            }
            case 6 -> {
                tabs(new String[]{"Гриф · Модули", "Плагины сервера", "Журнал", "Банк"}, group, this::section);
                if (group == 2) {
                    cols = 1;
                    for (String line : data.recentFeed()) item(line, WHITE, () -> showToast(true, line));
                    if (cells.isEmpty()) info("Журнал действий пока пуст.", DIM);
                } else if (group == 0) {
                    String who = value.strip();
                    info("Оффлайн и онлайн откат грифа: введи ник сверху для аудита/отката любого игрока или открой «Гриф·Откат» в карточке.", DIM);
                    action("Жезл инспектора блоков", "Выдать жезл: ПКМ по блоку — кто, чем и когда сломал", "grief_wand", "", GREEN, false);
                    action("Отменить последний откат", "Undo последнего отката блоков и NBT", "grief_undo", "", RED, true);
                    if (!who.isEmpty()) {
                        item("Аудит грифа · " + who, "Подробный отчёт в чат с кнопками [ТП] (за 24ч)", BLUE, () -> send("grief_inspect", who, "1440", "0|all"));
                        item("ТП к очагу · " + who, "Телепорт к месту разрушений игрока " + who, BLUE, () -> send("grief_tp_hotspot", who, "1440", ""));
                        item("Предпросмотр · " + who, "Подсветить блоки для отката на 20с (24ч)", GOLD, () -> send("grief_preview", who, "1440", "0|all"));
                        item("Откатить 24ч · " + who, "Выполнить умный 2-фазный откат постройки и сундуков", GREEN, () -> ask("Выполнить умный откат «" + who + "» за 24 часа?", () -> send("grief_rollback", who, "1440", "0|all")));
                        item("Убрать лаву/TNT · " + who, "Откатить только лаву, огонь, воду и поставленные блоки", GOLD, () -> ask("Убрать лаву/огонь/поставленное от «" + who + "» за 24ч?", () -> send("grief_rollback_hazards", who, "1440", "0")));
                    }
                    action("Классик-аудит блоков", "Открыть старую панель /cmadmin blocks", "server_cmd", "cmadmin blocks", WHITE, false);
                    item("Редактор данжа", "Открыть 2D/3D редактор зон, триггеров и ворот данжа", PURPLE, () -> command("cmdungeon editor"));
                    action("Статус цехов варки", "Проверить все активные заводы", "brew_cmd", "status", BLUE, false);
                    action("Статус Разлома", "Текущая фаза и преграды арены", "ev_cmd", "status", GOLD, false);
                } else if (group == 3) {
                    cols = 1;
                    int bw = Math.max(48, (wide - 4) / 2);
                    btn(x, caret, bw, 19, "\u0421\u0432\u043e\u0434\u043a\u0430 \u0431\u0430\u043d\u043a\u0430", "\u041f\u043e\u043b\u0443\u0447\u0438\u0442\u044c \u043e\u0431\u0449\u0438\u0439 \u043e\u0442\u0447\u0451\u0442", GREEN, () -> loadFinance(null));
                    List<DropOption> accounts = new ArrayList<>();
                    for (var row : data.players()) {
                        accounts.add(DropOption.item(row.name(), false, () -> loadFinance(row)));
                    }
                    dropdownBtn(x + bw + 4, caret, wide - bw - 4, 19, "\u0421\u0447\u0451\u0442 \u0438\u0433\u0440\u043e\u043a\u0430", "\u041e\u0442\u0447\u0451\u0442 \u043f\u043e \u0432\u044b\u0431\u0440\u0430\u043d\u043d\u043e\u043c\u0443 \u0438\u0433\u0440\u043e\u043a\u0443", BLUE, accounts);
                    caret += 23;
                    if (!financeLabel.isEmpty()) info(financeLabel, GREEN);
                    if (financeReport.isEmpty()) info("\u0412\u044b\u0431\u0435\u0440\u0438\u0442\u0435 \u0441\u0432\u043e\u0434\u043a\u0443 \u0438\u043b\u0438 \u0438\u0433\u0440\u043e\u043a\u0430.", DIM);
                    for (String line : financeReport) {
                        if (!line.isBlank()) item(line, line, WHITE, () -> showToast(true, line));
                    }
                } else {
                    String[] ops = {
                        "list", "whitelist reload", "cmelection status", "cmelection admin applications",
                        "cmelection admin op", "cmeco status", "cmshop", "cmmap list",
                        "bluemap", "spark tps", "spark health", "spark profiler start",
                        "spark profiler stop", "grim alerts", "cmnarcotics reload", "lp editor", "lp sync"
                    };
                    String[] names = {
                        "Онлайн (/list)", "Обновить whitelist", "Выборы · статус", "Выборы · заявки",
                        "Выборы · OP комиссии", "Экономика · статус", "Магазин артефактов", "Фото-карты · список",
                        "BlueMap · статус", "Spark TPS", "Spark здоровье", "Spark профилировщик ON",
                        "Spark профилировщик OFF", "GrimAC оповещения", "Вещества · перечитать", "LuckPerms editor", "LuckPerms sync"
                    };
                    for (int i = 0; i < ops.length; i++) {
                        boolean risky = ops[i].startsWith("lp ") || ops[i].contains("reload") || ops[i].contains("profiler");
                        action(names[i], "Команда плагина: /" + ops[i], "server_cmd", ops[i], risky ? GOLD : WHITE, risky);
                    }
                }
            }
            case 7 -> {
                tabs(new String[]{"Доступ (Whitelist)", "Граница и миры", "Обслуживание"}, group, this::section);
                if (group == 0) {
                    cols = wide >= 390 ? 2 : 1;
                    info((data.whitelist() ? "Режим: только по белому списку" : "Режим: свободный вход") + " · " + data.allowed().size() + (data.allowed().size() == 128 ? "+" : "") + " записей", GREEN);
                    action(data.whitelist() ? "Открыть свободный вход" : "Включить вход по списку", "whitelist_toggle", "", true);
                    String name = value.strip();
                    cells.add(choice("+ Добавить «" + (name.isEmpty() ? "ник сверху" : name) + "»", "Введи точный ник в поле сверху", GREEN, name.matches("[a-zA-Z0-9_]{1,16}") ? () -> ask("Добавить " + name + " в белый список?", () -> send("allow_add", "", name, "")) : null));
                    for (var row : data.allowed()) {
                        var r = row.split("[|]", 2);
                        if (r.length != 2 || !match(r[0])) continue;
                        cells.add(choice(r[0] + "   ·   убрать", "Убрать " + r[0] + " из белого списка", WHITE, () -> ask("Убрать " + r[0] + " из белого списка?", () -> send("allow_remove", "", r[0], r[1]))));
                    }
                } else if (group == 1) {
                    info("Текущий радиус границы мира: " + data.borderRadius() + " блоков", GREEN);
                    info("Укажи радиус от 1 000 до 100 000 в поле сверху.", DIM);
                    action("Задать радиус границы", "border_set", value, true);
                    action(data.endOpen() ? "Закрыть Энд" : "Открыть Энд", "Двухшаговое подтверждение", "end_toggle", "", data.endOpen() ? RED : GREEN, false);
                    action(data.netherOpen() ? "Закрыть Незер" : "Открыть Незер", "Двухшаговое подтверждение", "nether_toggle", "", data.netherOpen() ? RED : GREEN, false);
                } else {
                    info("Обслуживание затрагивает все миры (боссы и защищённые мобы не удаляются).", GOLD);
                    action("Сохранить мир", "save_all", "", true);
                    action("Очистить лежащий дроп", "purge_drops", "", true);
                    action("Убрать обычных монстров", "purge_hostiles", "", true);
                    item("Модули и Spark", BLUE, () -> open(6));
                    item("Журнал действий", WHITE, () -> jump(6, 2));
                    item("Античит и радар", GOLD, () -> jump(5, 3));
                }
            }
        }
        grid(cells, cols);
    }

    private void presets(String code, String keys, String labels, boolean confirm) {
        String[] parts = keys.split(" "), names = labels.split("[|]");
        for (int i = 0; i < parts.length; i++) action(names[i], code, (code.equals("ev_cmd") ? "music " : "") + parts[i], confirm);
    }
}
