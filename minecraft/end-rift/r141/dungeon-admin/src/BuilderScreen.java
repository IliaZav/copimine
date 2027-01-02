package me.copimine.fabric.dungeon;

import java.util.*;
import me.copimine.client.admin.AdminHubClient;
import me.copimine.client.admin.WorkshopScreen;
import me.copimine.fabric.dungeon.DungeonLogicModel.*;
import static me.copimine.fabric.dungeon.DungeonLogicModel.*;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * R131 Full-Featured Intuitive Visual Dungeon Editor (/cmdungeon editor):
 *  - Spacious 940x530 layout with Z-layered Dropdowns, Clickable Breadcrumbs, Quick-Jump menu,
 *    and Full Back/Forward History (Mouse4/Mouse5, Alt+Left/Alt+Right) preserving all editor states
 *  - Cleanly suppresses legacy overlapping BuilderStudioMixin ToolButton and fixes /dunencounter studio jump
 *  - Intuitive 3-step workflow: Select Area (A/B) -> Assign Type & Name -> Configure Contextually
 *  - Complete Visual Trigger & Logic Node Editor:
 *      * Bind trigger to Gate / Room / Wave / Spawn / Secret / Trigger / Checkpoint / Exit / Music / Event
 *        OR leave as a standalone unlinked trigger ("Свободный — подключить позже")!
 *      * 6 Logic Combinators (ALL, ANY, AT_LEAST_N, SEQUENCE with wrong-order reset, NOT_ALL, NONE)
 *      * 14 Conditions with per-condition NOT negation + 16 Actions + Deactivation actions (HOLD/TOGGLE)
 *      * 7 One-click Preset Templates, Live condition checkmarks, Test Fire & Runtime Reset
 *  - Interactive 2D Blueprint Map with Focus dropdown (All Zones / Around Me / Selected), clickable boxes,
 *    and live visual wiring lines connecting Triggers to their Targets
 */
final class BuilderScreen extends WorkshopScreen {
    private static final String[] KEYS = {
        "gate", "entry", "region", "room", "corridor", "entrance", "exit",
        "spawn", "trigger", "secret", "wave", "music", "checkpoint", "camera"
    };
    private static final String[] NAMES = {
        "Ворота", "Вход ворот", "Защита", "Комната", "Коридор", "Вход в данж", "Выход",
        "Спавн", "Триггер", "Тайник", "Волна", "Музыка", "Чекпоинт", "Камера"
    };
    private static final String[] HELP = {
        "Проём ворот (1 блок толщиной), открывается и закрывается логикой.",
        "Область перед воротами (имя = имени ворот) для автозакрытия.",
        "Защита территории от установки и ломания блоков.",
        "Боевая комната или зал данжа.",
        "Проход / коридор между залами.",
        "Точка входа игроков в данж.",
        "Выход и выдача награды.",
        "Зона появления мобов.",
        "Логический триггер: условия, задержки, цепочки и действия.",
        "Скрытая комната / тайник.",
        "Боевая территория волны.",
        "Зона переключения музыкального трека.",
        "Точка сохранения прогресса / телепорта.",
        "Область кинематографической камеры."
    };

    private static final String[] PAGES = {"Зоны", "Создать A/B", "Настройка", "Логика", "План 2D", "Ворота·Ядро", "3D-Студия", "Админка"};
    private static final Item[] ICONS = {
        Items.BOOK, Items.BLAZE_ROD, Items.COMPARATOR, Items.REDSTONE_TORCH,
        Items.MAP, Items.IRON_BARS, Items.SPYGLASS, Items.COMMAND_BLOCK
    };
    private static final String[] CATS = {"Все типы", "Комнаты и пути", "Ворота", "Триггеры и защита", "Спавн и волны", "Атмосфера и прочее"};
    private static final String[] ZONE_STATUS_FILTERS = {"Все статусы", "С настроенной логикой", "Свободные триггеры", "Активные / Закрытые", "С ошибками связей"};
    private static final String[] ZONE_SORTS = {"По типу", "По имени (А–Я)", "Сначала триггеры"};
    private static final String[] MAP_FOCUS_LABELS = {"Все зоны данжа", "Вокруг меня", "Выбранная зона"};
    private static final String[] LOGIC_SUB_TABS = {"Триггеры", "Флаги данжа", "Проверка"};
    private static final String[] CFG_SUB_TABS = {"Привязка", "Условия", "Действия", "Связи · Тест"};
    private static final int[] STEP_VALUES = {1, 2, 4, 8, 16};
    private static final int[] DELAY_TICKS = {0, 10, 20, 40, 60, 100, 200, 300, 600};
    private static final String[] DELAY_LABELS = {"0 с (сразу)", "0.5 с", "1 с", "2 с", "3 с", "5 с", "10 с", "15 с", "30 с"};
    private static final int[] COOLDOWN_TICKS = {0, 20, 40, 100, 200, 600, 1200, 6000};
    private static final String[] COOLDOWN_LABELS = {"0 с", "1 с", "2 с", "5 с", "10 с", "30 с", "1 мин", "5 мин"};

    private static final String[] ITEM_PRESETS = {
        "minecraft:tripwire_hook", "minecraft:diamond", "minecraft:ender_eye",
        "minecraft:netherite_ingot", "minecraft:golden_apple", "minecraft:amethyst_shard",
        "minecraft:echo_shard", "minecraft:blaze_rod", "осколок", "печать"
    };
    private static final String[] ITEM_PRESET_LABELS = {
        "Крюк / Ключ (tripwire_hook)", "Алмаз (diamond)", "Око Эндера (ender_eye)",
        "Незеритовый слиток", "Золотое яблоко", "Осколок аметиста",
        "Осколок эха (echo_shard)", "Огненный стержень", "Осколок Разлома (по имени)", "Печать Разлома (по имени)"
    };
    private static final String[] BLOCK_PRESETS = {"", "lever", "button", "chest", "lectern", "pressure_plate", "bell", "lodestone"};
    private static final String[] BLOCK_PRESET_LABELS = {
        "Любой блок в зоне", "Рычаг (lever)", "Кнопка (button)", "Сундук (chest)",
        "Кафедра / Алтарь (lectern)", "Нажимная плита", "Колокол (bell)", "Магнетит (lodestone)"
    };
    private static final String[] COMPARE_OPS = {"==", "!=", ">=", "<=", ">", "<"};
    private static final String[] BOSS_PHASE_PRESETS = {"ANY_ACTIVE", "WAVE_1", "WAVE_2", "WAVE_3", "WAVE_4", "WAVE_5", "WAVE_7", "BOSS_ACTIVE", "BOSS_FINISH"};
    private static final String[] BOSS_PHASE_LABELS = {"Любая активность", "Волна 1", "Волна 2", "Волна 3", "Волна 4", "Волна 5", "Волна 6 (Эхо)", "Бой с боссом", "Финал (10% HP)"};
    private static final String[] TIME_PRESETS = {"day", "dusk", "night", "dawn"};
    private static final String[] TIME_LABELS = {"День", "Закат", "Ночь", "Рассвет"};
    private static final String[] PSTATE_PRESETS = {"sneaking", "sprinting", "hp_below"};
    private static final String[] PSTATE_LABELS = {"Присел (Shift)", "Бег (Sprint)", "HP ниже порога"};
    private static final String[] MSG_STYLES = {"title", "actionbar", "chat"};
    private static final String[] MSG_STYLE_LABELS = {"Заголовок (Title)", "Строка над инвентарём", "Сообщение в чат"};
    private static final String[] MSG_RADII = {"0", "32", "64", "999"};
    private static final String[] MSG_RADIUS_LABELS = {"Внутри зоны", "Рядом (32 бл.)", "В зале (64 бл.)", "Всем на сервере"};
    private static final String[] EVENT_CMD_PRESETS = {"route_hint", "music awakening", "music rift", "music overload", "music last_seal", "music stop", "status"};
    private static final String[] EVENT_CMD_LABELS = {"Подсказка маршрута игрокам", "Музыка: Пробуждение", "Музыка: Разлом", "Музыка: Перегрузка", "Музыка: IV Печать", "Выключить музыку", "Статус арены Разлома"};

    // Persistent session state across EditorFrame refreshes
    private static int kind = 8, page = 0, subTab = 0, step = 1, cat = 0, statusFilter = 0, sortMode = 0, mapFocus = 0, logicFilter = 0, gateCoreSub = 0;
    private static String id = "", dimension = "", filter = "", participants = "10", flagDraft = "";
    private static boolean expand = false, showWiringOnMap = true, openConfigAfterCreate = false;
    private static double zoom = 1.0;
    private static String pendingTargetForNewTrigger = "";
    private static java.lang.ref.WeakReference<Object> owner = new java.lang.ref.WeakReference<>(null);

    // Local editing draft for Trigger / ZoneMeta in "Настройка"
    private static TriggerSpec draftTrigger = null;
    private static String draftTriggerKey = "";
    private static boolean draftDirty = false;
    private static int editCondIdx = -1, editActIdx = -1;
    private static boolean editDeactivateList = false;

    private static ZoneMeta draftMeta = null;
    private static String draftMetaKey = "";

    private record NavState(
        int page, int subTab, int kind, String id, int cat, int statusFilter,
        int sortMode, String filter, int scroll, int mapFocus, double zoom,
        int editCondIdx, int editActIdx, boolean editDeactivateList, int gateCoreSub, String label
    ) {}

    private static final Deque<NavState> backStack = new ArrayDeque<>();
    private static final Deque<NavState> fwdStack = new ArrayDeque<>();

    private final EditorFrame frame;
    private int syncTicks = 0;
    // In short GUI layouts the whole configurator is a clipped, scrollable viewport.
    // The inherited scroll counter remains the wheel/PgUp/PgDn and history state.
    private boolean compactBody;
    private int compactTop, compactBottom, compactEnd;
    private static final int COMPACT_STEP = 16;

    private record ParsedZone(int kindIdx, String kindKey, String name, boolean active) {
        String fullKey() { return kindKey.toUpperCase(Locale.ROOT) + "." + name; }
        String title() { return NAMES[kindIdx] + " · " + name; }
    }

    BuilderScreen(EditorFrame frame) {
        super("Редактор данжа");
        this.frame = frame;
        var link = net.minecraft.client.Minecraft.getInstance().getConnection();
        String dim = frame.selection() == null ? "" : frame.selection().dimension();
        if (link != owner.get() || !dimension.equals(dim)) {
            owner = new java.lang.ref.WeakReference<>(link);
            dimension = dim;
            id = ""; page = 0; subTab = 0; kind = 8; cat = 0; statusFilter = 0; sortMode = 0; mapFocus = 0; zoom = 1.0;
            draftTrigger = null; draftTriggerKey = ""; draftDirty = false;
            draftMeta = null; draftMetaKey = "";
            backStack.clear(); fwdStack.clear();
        }
        // If user just clicked "Создать и настроить", auto-jump into Настройка right after EditorFrame arrives!
        if (openConfigAfterCreate && exists()) {
            openConfigAfterCreate = false;
            String createdKey = normKey(key());
            if (kind == 8 && getTrigger(createdKey) == null) {
                TriggerSpec starter = new TriggerSpec(createdKey);
                if (!pendingTargetForNewTrigger.isEmpty()) {
                    String pk = pendingTargetForNewTrigger;
                    int dot = pk.indexOf('.');
                    if (dot > 0) {
                        starter.targetKind = pk.substring(0, dot).toUpperCase(Locale.ROOT);
                        starter.targetAreaKey = pk.toUpperCase(Locale.ROOT);
                        if ("GATE".equals(starter.targetKind)) {
                            starter.actions.add(new ActionSpec("GATE_OPEN", starter.targetAreaKey, "", 0, 0));
                        }
                    }
                    pendingTargetForNewTrigger = "";
                }
                starter.conditions.add(new ConditionSpec("PLAYER_ENTER", false, "", "", 1, 0, false));
                draftTrigger = starter;
                draftTriggerKey = createdKey;
                draftDirty = true;
            }
            page = 2;
            subTab = 0;
        }
    }

    // Required exact override for BuilderStudioMixin (@Inject(method="init", at=@At("TAIL"))).
    @Override protected void init() {
        super.init();
        DungeonLogicClient.requestSync();
    }

    /** Suppresses the legacy overlapping StoneToolPanel$ToolButton injected by BuilderStudioMixin; 3D Studio is in the sidebar! */
    @Override
    protected <T extends GuiEventListener & Renderable & NarratableEntry> T addRenderableWidget(T widget) {
        if (widget != null && widget.getClass().getName().contains("StoneToolPanel$ToolButton")) {
            return widget;
        }
        return super.addRenderableWidget(widget);
    }

    void onLogicSync() {
        if (page == 2 && !draftTriggerKey.isEmpty()) {
            TriggerSpec fresh = getTrigger(draftTriggerKey);
            if (fresh == null) return;
            if (draftDirty && draftTrigger != null) {
                TriggerSpec requested = draftTrigger.copy();
                requested.sanitize();
                TriggerSpec actual = fresh.copy();
                actual.sanitize();
                // Only mark saved when server state confirms the exact current definition.
                if (!COMPACT_GSON.toJson(requested).equals(COMPACT_GSON.toJson(actual))) return;
            }
            draftTrigger = fresh.copy();
            draftDirty = false;
        }
    }

    private static String normKey(String fk) { return fk == null ? "" : fk.trim().toUpperCase(Locale.ROOT); }
    private TriggerSpec getTrigger(String fk) { return logic().triggers.get(normKey(fk)); }
    private RuntimeTriggerState getRuntime(String fk) { return logic().runtime.getOrDefault(normKey(fk), new RuntimeTriggerState(normKey(fk))); }
    private ZoneMeta getMeta(String fk) { return logic().meta.get(normKey(fk)); }
    private String getCenter(String fk) { return logic().areaCenters.get(normKey(fk)); }

    @Override public void tick() {
        super.tick();
        if (++syncTicks % 40 == 0) DungeonLogicClient.requestSync();
    }

    private SyncPayload logic() { return DungeonLogicClient.state(); }

    // ===== History with Full State Preservation =====

    private String stateLabel() {
        if (page == 2 && !id.isEmpty()) return NAMES[kind] + " · " + id + (kind == 8 ? " (" + CFG_SUB_TABS[Math.clamp(subTab, 0, 3)] + ")" : "");
        return PAGES[Math.clamp(page, 0, 5)];
    }

    private NavState captureNav() {
        return new NavState(page, subTab, kind, id, cat, statusFilter, sortMode, filter,
            scroll, mapFocus, zoom, editCondIdx, editActIdx, editDeactivateList, gateCoreSub, stateLabel());
    }

    private void pushHistory() {
        backStack.addLast(captureNav());
        while (backStack.size() > 50) backStack.removeFirst();
        fwdStack.clear();
    }

    private void applyNav(NavState st) {
        page = st.page(); subTab = st.subTab(); kind = st.kind(); id = st.id();
        cat = st.cat(); statusFilter = st.statusFilter(); sortMode = st.sortMode();
        filter = st.filter(); mapFocus = st.mapFocus(); zoom = st.zoom();
        editCondIdx = st.editCondIdx(); editActIdx = st.editActIdx();
        editDeactivateList = st.editDeactivateList(); gateCoreSub = st.gateCoreSub();
        reset();
        scroll = st.scroll();
    }

    private void stepHistory(boolean back) {
        Deque<NavState> src = back ? backStack : fwdStack, dst = back ? fwdStack : backStack;
        if (src.isEmpty()) return;
        dst.addLast(captureNav());
        while (dst.size() > 50) dst.removeFirst();
        applyNav(src.removeLast());
    }

    @Override protected void onHistoryBack() { stepHistory(true); }
    @Override protected void onHistoryForward() { stepHistory(false); }

    private void go(int nextPage) {
        if (nextPage == 6) { onClose(); command("dunencounter studio"); return; }
        if (nextPage == 7) { command("cmhub event"); return; }
        if (nextPage == page) return;
        pushHistory();
        page = nextPage;
        subTab = 0;
        editCondIdx = -1; editActIdx = -1;
        reset();
    }

    private void goConfigure(int zKind, String zName, int cfgTab) {
        pushHistory();
        kind = zKind; id = zName;
        page = 2; subTab = cfgTab;
        editCondIdx = -1; editActIdx = -1; editDeactivateList = false;
        loadDraftForCurrentZone(false);
        reset();
    }

    private void switchSubTab(int next) {
        if (subTab == next) return;
        pushHistory();
        subTab = next;
        editCondIdx = -1; editActIdx = -1;
        reset();
    }

    // ===== Static & Zone Helpers =====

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
        return list;
    }

    private ParsedZone findZone(String fullKey) {
        if (fullKey == null || fullKey.isBlank()) return null;
        for (ParsedZone z : allZones()) if (z.fullKey().equalsIgnoreCase(fullKey)) return z;
        return null;
    }

    private List<ParsedZone> zonesByKind(String kindUpper) {
        List<ParsedZone> out = new ArrayList<>();
        for (ParsedZone z : allZones()) {
            if (kindUpper == null || kindUpper.isEmpty() || z.kindKey().equalsIgnoreCase(kindUpper)) out.add(z);
        }
        out.sort(Comparator.comparing(ParsedZone::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private boolean matchesCategory(int idx) {
        return switch (cat) {
            case 1 -> idx == 3 || idx == 4 || idx == 5 || idx == 6 || idx == 9;
            case 2 -> idx == 0 || idx == 1;
            case 3 -> idx == 8 || idx == 2;
            case 4 -> idx == 7 || idx == 10;
            case 5 -> idx == 11 || idx == 12 || idx == 13;
            default -> true;
        };
    }

    private boolean hasIssue(String fullKey, String minSeverity) {
        for (ValidationIssue iss : logic().issues) {
            if (!iss.areaKey.equalsIgnoreCase(fullKey)) continue;
            if ("ERROR".equals(minSeverity) && "ERROR".equals(iss.severity)) return true;
            if ("WARN".equals(minSeverity) && ("ERROR".equals(iss.severity) || "WARN".equals(iss.severity))) return true;
        }
        return false;
    }

    private List<TriggerSpec> incomingTriggers(String fullKey) {
        List<TriggerSpec> out = new ArrayList<>();
        for (TriggerSpec t : logic().triggers.values()) {
            if (t.areaKey.equalsIgnoreCase(fullKey)) continue;
            boolean refs = t.targetAreaKey.equalsIgnoreCase(fullKey);
            if (!refs) {
                for (ConditionSpec c : t.conditions) if (c.targetKey.equalsIgnoreCase(fullKey)) { refs = true; break; }
            }
            if (!refs) {
                for (ActionSpec a : t.actions) if (a.targetKey.equalsIgnoreCase(fullKey)) { refs = true; break; }
            }
            if (refs) out.add(t);
        }
        return out;
    }

    private void loadDraftForCurrentZone(boolean forceReload) {
        String fk = normKey(key());
        if (!exists()) {
            draftTrigger = null; draftTriggerKey = ""; draftDirty = false;
            draftMeta = null; draftMetaKey = "";
            return;
        }
        if (forceReload || !fk.equalsIgnoreCase(draftTriggerKey) || draftTrigger == null) {
            TriggerSpec saved = getTrigger(fk);
            if (saved != null) {
                draftTrigger = saved.copy();
                draftDirty = false;
            } else if (kind == 8) {
                draftTrigger = new TriggerSpec(fk);
                draftTrigger.conditions.add(new ConditionSpec("PLAYER_ENTER", false, "", "", 1, 0, false));
                draftDirty = true;
            } else {
                draftTrigger = null;
                draftDirty = false;
            }
            draftTriggerKey = fk;
        }
        if (forceReload || !fk.equalsIgnoreCase(draftMetaKey) || draftMeta == null) {
            ZoneMeta savedM = getMeta(fk);
            draftMeta = savedM != null ? savedM.copy() : new ZoneMeta(fk);
            draftMetaKey = fk;
        }
    }

    private String autoGenerateName(int kIdx) {
        String prefix = KEYS[kIdx];
        Set<String> used = new HashSet<>();
        for (ParsedZone z : allZones()) if (z.kindIdx() == kIdx) used.add(z.name().toLowerCase(Locale.ROOT));
        for (int n = 1; n < 500; n++) {
            String candidate = prefix + "_" + n;
            if (!used.contains(candidate)) return candidate;
        }
        return prefix + "_new";
    }

    // ===== Breadcrumbs, Header & Quick-Jump =====

    @Override protected List<Crumb> breadcrumbs() {
        List<Crumb> list = new ArrayList<>();
        list.add(new Crumb("Данж", () -> go(0)));
        if (page == 0) {
            list.add(new Crumb("Зоны (" + frame.names().size() + ")", null));
        } else if (page == 1) {
            list.add(new Crumb("Создать A/B", null));
            if (!id.isEmpty()) list.add(new Crumb(NAMES[kind] + " · " + id, null));
        } else if (page == 2) {
            list.add(new Crumb("Настройка", () -> { if (subTab != 0) switchSubTab(0); }));
            if (exists()) {
                list.add(new Crumb(NAMES[kind] + " · " + id, () -> { if (subTab != 0) switchSubTab(0); }));
                if (draftTrigger != null) list.add(new Crumb(CFG_SUB_TABS[Math.clamp(subTab, 0, 3)], null));
            }
        } else if (page == 3) {
            list.add(new Crumb("Логика", () -> switchSubTab(0)));
            list.add(new Crumb(LOGIC_SUB_TABS[Math.clamp(subTab, 0, 2)], null));
        } else if (page == 4) {
            list.add(new Crumb("План 2D", null));
        } else {
            list.add(new Crumb("Ворота и Ядро", null));
        }
        return list;
    }

    @Override protected String heading() { return "Данж  /  " + PAGES[Math.clamp(page, 0, 5)]; }

    @Override protected String caption() {
        int trigCount = (int) allZones().stream().filter(z -> z.kindIdx() == 8).count();
        long errCount = logic().issues.stream().filter(i -> "ERROR".equals(i.severity)).count();
        if (page == 5 && gateCoreSub == 1) return "Галерея → Крипта → Ядро → Печати · " + dimension.replace("minecraft:", "");
        return "Зон: " + frame.names().size() + " · Триггеров: " + trigCount + " · Флагов: " + logic().flags.size()
            + (errCount > 0 ? " · Ошибок: " + errCount : "")
            + (both() ? " · A–B: " + size(first(), second()) : "");
    }

    private List<DropOption> quickJumpOptions() {
        List<DropOption> opts = new ArrayList<>();
        opts.add(DropOption.section("Разделы редактора"));
        opts.add(DropOption.item("Список всех зон (" + frame.names().size() + ")", "Фильтры, поиск и статусы связей", WHITE, page == 0, () -> go(0)));
        opts.add(DropOption.item("+ Создать новую зону (A/B)", "Мастер: область → тип → сразу настройка", GREEN, page == 1, () -> { id = ""; go(1); }));
        opts.add(DropOption.item("Настройка выбранной зоны ⚙", "Условия, действия, привязки и тест", PURPLE, page == 2, () -> go(2)));
        opts.add(DropOption.item("Логика, флаги и проверка", "Все триггеры, счётчики и диагностика", GOLD, page == 3, () -> go(3)));
        opts.add(DropOption.item("Интерактивный План 2D", "Вид сверху с линиями логических связей", BLUE, page == 4, () -> go(4)));
        opts.add(DropOption.item("Ворота и Ядро допуска", "Связки ворот и запуск данжа", WHITE, page == 5, () -> go(5)));
        opts.add(DropOption.section("Внешние инструменты"));
        opts.add(DropOption.item("3D-Студия (/dunencounter studio)", "3D-двери, полигоны, мобы и лут", BLUE, false, () -> { onClose(); command("dunencounter studio"); }));
        opts.add(DropOption.item("Админ-панель (/admin)", "Вернуться к управлению сервером", GREEN, false, () -> command("cmhub")));
        List<ParsedZone> trigs = zonesByKind("trigger");
        if (!trigs.isEmpty()) {
            opts.add(DropOption.section("Быстро открыть триггер"));
            int n = 0;
            for (ParsedZone t : trigs) {
                if (n++ >= 7) break;
                TriggerSpec ts = getTrigger(t.fullKey());
                String tag = ts == null || ts.isStandalone() ? " [свободный]" : " → " + ts.targetAreaKey;
                opts.add(DropOption.item(t.name() + tag, "Настроить триггер " + t.fullKey(),
                    ts == null || ts.isStandalone() ? GOLD : GREEN,
                    page == 2 && kind == 8 && t.name().equals(id),
                    () -> goConfigure(8, t.name(), 0)));
            }
        }
        return opts;
    }

    @Override protected void controls() {
        if (page == 0) {
            field("Поиск зоны по имени или типу (Ctrl+F)", filter, 40, s -> filter = s);
        } else if (page == 1) {
            field("Имя зоны (a-z, 0-9, _ и -) — или нажми «Авто-имя» ниже", id, 40, s -> id = s.trim().toLowerCase(Locale.ROOT));
        } else if (page == 2 && exists()) {
            loadDraftForCurrentZone(false);
            if (draftTrigger != null) {
                if (subTab == 0) {
                    field("Понятная подпись триггера (например: «Открывает крипту после 3 рычагов»)", draftTrigger.label, 64,
                        s -> { draftTrigger.label = s; draftDirty = true; });
                } else if (subTab == 1 && editCondIdx >= 0 && editCondIdx < draftTrigger.conditions.size()) {
                    ConditionSpec c = draftTrigger.conditions.get(editCondIdx);
                    String hint = switch (c.type) {
                        case "HAS_ITEM" -> "ID или название предмета (например: minecraft:tripwire_hook или осколок)";
                        case "BLOCK_INTERACT" -> "Фильтр блока (lever, button, chest или пусто = любой блок)";
                        case "FLAG_EQUALS" -> "Имя логического флага (латиница, например: levers_pulled)";
                        default -> "Доп. параметр условия (опционально)";
                    };
                    field(hint, c.paramText, 64, s -> { c.paramText = s; draftDirty = true; });
                } else if (subTab == 2) {
                    List<ActionSpec> list = editDeactivateList ? draftTrigger.deactivateActions : draftTrigger.actions;
                    if (editActIdx >= 0 && editActIdx < list.size()) {
                        ActionSpec a = list.get(editActIdx);
                        String hint = switch (a.type) {
                            case "FLAG_SET", "FLAG_ADD" -> "Имя флага (латиница, например: puzzle_seals)";
                            case "MESSAGE_TITLE" -> "Текст сообщения или заголовка для игроков";
                            case "EVENT_COMMAND" -> "route_hint / status; music rift — только админ в репетиции";
                            default -> "Доп. текстовый параметр действия";
                        };
                        field(hint, a.paramText, 96, s -> { a.paramText = s; draftDirty = true; });
                    }
                }
            } else if (draftMeta != null) {
                field("Заметка / подпись для области " + key(), draftMeta.notes, 96, s -> draftMeta.notes = s);
            }
        } else if (page == 3 && subTab == 1) {
            field("Новый флаг: имя=значение (например: levers=0 или boss_key=1)", flagDraft, 48, s -> flagDraft = s);
        } else if (page == 5) {
            if (gateCoreSub == 0) field("Поиск ворот по имени", filter, 40, s -> filter = s);
            else field("Размер группы для ядра · 1–64", participants, 2, s -> participants = s);
        }
    }

    @Override protected void menu() {
        long errCnt = logic().issues.stream().filter(i -> "ERROR".equals(i.severity)).count();
        for (int i = 0; i < 8; i++) {
            int j = i;
            String label = switch (i) {
                case 0 -> "Зоны (" + frame.names().size() + ")";
                case 2 -> draftDirty ? "Настройка *" : "Настройка";
                case 3 -> errCnt > 0 ? "Логика (!" + errCnt + ")" : "Логика";
                default -> PAGES[i];
            };
            nav(i, 8, ICONS[i], label, page == i, () -> go(j));
        }
    }

    @Override protected void navigate(int delta) { go(Math.floorMod(page + delta, 6)); }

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

    // ===== PAGE 0: SMART ZONES BROWSER =====

    private void renderSelectedActionBar() {
        if (!exists()) return;
        boolean gate = kind == 0;
        boolean on = enabled();
        String fk = key();
        TriggerSpec ts = getTrigger(fk);
        int incoming = incomingTriggers(fk).size();

        boolean narrow = wide < 480;
        int actionH = narrow ? 68 : 46;
        area(x, caret, wide, actionH, CARD);
        g.outline(x, caret, wide, actionH, hasIssue(fk, "ERROR") ? RED : (kind == 8 ? PURPLE : on ? GOLD : GREEN));

        String st = gate ? (on ? "ЗАКРЫТЫ" : "ОТКРЫТЫ") : (on ? "ВКЛ" : "ВЫКЛ");
        String wireInfo = kind == 8
            ? (ts == null || ts.isStandalone() ? " · свободный триггер" : " · → " + ts.targetAreaKey + " (" + ts.conditions.size() + " усл., " + ts.actions.size() + " действ.)")
            : (incoming > 0 ? " · ← " + incoming + " триггер(а)" : "");
        text("Выбрано: " + NAMES[kind] + " · " + id + "  [" + st + "]" + wireInfo, x + 6, caret + 5, wide - 12, kind == 8 ? PURPLE : on ? GOLD : GREEN);

        int by = caret + 21, cols = narrow ? 3 : 6, bw = (wide - 12 - (cols - 1) * 4) / cols;
        btn(x + 6, by, bw, 18, "Настроить", "Открыть параметры, привязку и логику этой зоны", PURPLE, () -> goConfigure(kind, id, 0));
        btn(x + 6 + (bw + 4), by, bw, 18, "Показать", "Подсветить контур в мире", BLUE, () -> areaAction("show"));
        btn(x + 6 + 2 * (bw + 4), by, bw, 18, "Телепорт", "Переместиться в центр области", BLUE, () -> DungeonLogicClient.tpZone(fk));
        int b2 = narrow ? by + 22 : by, offset = narrow ? 0 : 3;
        String toggleLbl = gate ? (on ? "Открыть" : "Закрыть") : (on ? "Выключить" : "Включить");
        btn(x + 6 + offset * (bw + 4), b2, bw, 18, toggleLbl, toggleLbl + " " + id, on ? GOLD : GREEN,
            () -> ask(toggleLbl + " · " + NAMES[kind] + " " + id + "?", () -> areaAction(toggleVerb(gate, on))));
        btn(x + 6 + (offset + 1) * (bw + 4), b2, bw, 18, "Границы A/B", "Изменить координаты A–B", WHITE, () -> go(1));
        boolean blockedDel = gate && on;
        btn(x + 6 + (offset + 2) * (bw + 4), b2, wide - 12 - (offset + 2) * (bw + 4), 18, "Удалить", blockedDel ? "Сначала открой ворота" : "Удалить " + id, RED,
            blockedDel ? null : () -> ask("Удалить " + NAMES[kind] + " · " + id + "?", () -> areaAction("remove")));
        caret += actionH + 5;
    }

    private void pageZones() {
        // 3 Clean Dropdowns: Category, Status, Sort + "+ Новая зона" button
        int dw = (wide - 12) / 4;
        List<DropOption> catOpts = new ArrayList<>();
        for (int i = 0; i < CATS.length; i++) {
            int idx = i;
            catOpts.add(DropOption.item(CATS[i], cat == i, () -> { cat = idx; scroll = 0; }));
        }
        List<DropOption> stOpts = new ArrayList<>();
        for (int i = 0; i < ZONE_STATUS_FILTERS.length; i++) {
            int idx = i;
            stOpts.add(DropOption.item(ZONE_STATUS_FILTERS[i], statusFilter == i, () -> { statusFilter = idx; scroll = 0; }));
        }
        List<DropOption> soOpts = new ArrayList<>();
        for (int i = 0; i < ZONE_SORTS.length; i++) {
            int idx = i;
            soOpts.add(DropOption.item(ZONE_SORTS[i], sortMode == i, () -> { sortMode = idx; scroll = 0; }));
        }
        dropdownBtn(x, caret, dw, 18, CATS[cat], "Фильтр по категории зон", BLUE, catOpts);
        dropdownBtn(x + dw + 4, caret, dw, 18, ZONE_STATUS_FILTERS[statusFilter], "Фильтр по статусу и связям", GOLD, stOpts);
        dropdownBtn(x + (dw + 4) * 2, caret, dw, 18, "Сорт.: " + ZONE_SORTS[sortMode], "Порядок сортировки списка", WHITE, soOpts);
        btn(x + (dw + 4) * 3, caret, wide - (dw + 4) * 3, 18, "+ Новая зона", "Мастер создания: область A/B → тип → настройка", GREEN, () -> { id = ""; go(1); });
        caret += 22;

        renderSelectedActionBar();

        List<ParsedZone> list = allZones();
        switch (sortMode) {
            case 1 -> list.sort(Comparator.comparing(ParsedZone::name, String.CASE_INSENSITIVE_ORDER));
            case 2 -> list.sort(Comparator.comparingInt((ParsedZone z) -> z.kindIdx() == 8 ? 0 : 1)
                .thenComparingInt(ParsedZone::kindIdx).thenComparing(ParsedZone::name, String.CASE_INSENSITIVE_ORDER));
            default -> list.sort(Comparator.comparingInt(ParsedZone::kindIdx).thenComparing(ParsedZone::name, String.CASE_INSENSITIVE_ORDER));
        }

        List<Choice> cells = new ArrayList<>();
        String q = filter.trim().toLowerCase(Locale.ROOT);
        for (ParsedZone z : list) {
            if (!matchesCategory(z.kindIdx())) continue;
            if (!q.isEmpty() && !z.title().toLowerCase(Locale.ROOT).contains(q) && !z.kindKey().contains(q)) continue;
            String fk = z.fullKey();
            TriggerSpec ts = getTrigger(fk);
            boolean standalone = z.kindIdx() == 8 && (ts == null || ts.isStandalone());
            boolean err = hasIssue(fk, "ERROR");
            boolean passSt = switch (statusFilter) {
                case 1 -> ts != null && !ts.isStandalone();
                case 2 -> standalone;
                case 3 -> z.active();
                case 4 -> err;
                default -> true;
            };
            if (!passSt) continue;

            boolean sel = z.kindIdx() == kind && z.name().equals(id);
            String badge;
            if (err) badge = " [ОШИБКА!]";
            else if (z.kindIdx() == 8) {
                badge = standalone ? " [СВОБОДНЫЙ]" : " [→ " + (ts.targetAreaKey.isEmpty() ? ts.actions.size() + " действ." : ts.targetAreaKey) + "]";
            } else if (z.kindIdx() == 0) {
                int inc = incomingTriggers(fk).size();
                badge = (z.active() ? " [ЗАКР" : " [ОТКР") + (inc > 0 ? " · ←" + inc : "") + "]";
            } else {
                int inc = incomingTriggers(fk).size();
                badge = (z.active() ? " [ВКЛ]" : "") + (inc > 0 ? " [←" + inc + " триг.]" : "");
            }

            int col = sel ? GREEN : err ? RED : standalone ? GOLD : z.kindIdx() == 8 ? PURPLE : z.active() ? GOLD : WHITE;
            cells.add(choice(
                (sel ? "▸ " : "") + z.title() + badge,
                "Клик: выбрать · повторный клик или «Настроить ⚙» откроет параметры · " + HELP[z.kindIdx()],
                col,
                () -> {
                    if (sel) goConfigure(z.kindIdx(), z.name(), 0);
                    else { kind = z.kindIdx(); id = z.name(); loadDraftForCurrentZone(false); }
                }
            ));
        }
        if (cells.isEmpty()) info("Нет зон по выбранным фильтрам — нажми «+ Новая зона» или сбрось фильтр.", DIM);
        grid(cells, wide >= 460 ? 2 : 1);
    }

    // ===== PAGE 1: INTUITIVE 3-STEP CREATION WIZARD (A/B -> TYPE -> CONFIGURE) =====

    private List<DropOption> zoneTypeOptions() {
        List<DropOption> opts = new ArrayList<>();
        opts.add(DropOption.section("Логика и проходы"));
        for (int i : new int[]{8, 0, 1, 2}) addTypeOpt(opts, i);
        opts.add(DropOption.section("Пространство данжа"));
        for (int i : new int[]{3, 4, 5, 6, 9}) addTypeOpt(opts, i);
        opts.add(DropOption.section("Бой и атмосфера"));
        for (int i : new int[]{7, 10, 11, 12, 13}) addTypeOpt(opts, i);
        return opts;
    }

    private void addTypeOpt(List<DropOption> opts, int idx) {
        opts.add(DropOption.item(NAMES[idx] + " (" + KEYS[idx].toUpperCase(Locale.ROOT) + ")", HELP[idx],
            idx == 8 ? PURPLE : idx == 0 ? GOLD : WHITE, idx == kind, () -> kind = idx));
    }

    private void pageMarkup() {
        // Step 1 Card: Area Selection A-B
        sectionHeader("Шаг 1 · Выдели область (A–B)", both() ? "Размер: " + size(first(), second()) : "Не задана", both() ? GREEN : GOLD);
        area(x, caret, wide, 22, CARD);
        g.outline(x, caret, wide, 22, both() ? GREEN : LINE);
        text("A: " + point(first()) + "     ·     B: " + point(second())
            + (both() ? "     ·     Объём: " + size(first(), second()) : "   (отметь 2 угла кнопками или жезлом)"),
            x + 6, caret + 7, wide - 12, both() ? GREEN : DIM);
        caret += 26;

        int bw6 = (wide - 20) / 6;
        btn(x, caret, bw6, 19, "A · ноги", "Поставить точку A по твоим ногам", WHITE, () -> issue("pos1", true));
        btn(x + (bw6 + 4), caret, bw6, 19, "B · ноги", "Поставить точку B по твоим ногам", WHITE, () -> issue("pos2", true));
        btn(x + 2 * (bw6 + 4), caret, bw6, 19, "A · взгляд", "Точка A на блоке под прицелом (до 64 бл.)", BLUE, () -> DungeonLogicClient.posLook(true));
        btn(x + 3 * (bw6 + 4), caret, bw6, 19, "B · взгляд", "Точка B на блоке под прицелом (до 64 бл.)", BLUE, () -> DungeonLogicClient.posLook(false));
        btn(x + 4 * (bw6 + 4), caret, bw6, 19, frame.wand() ? "Жезл: ВКЛ" : "Жезл: ВЫКЛ", "ЛКМ = A, ПКМ = B стержнем ифрита", frame.wand() ? GOLD : WHITE, () -> issue("wand", false));
        btn(x + 5 * (bw6 + 4), caret, wide - 5 * (bw6 + 4), 19, "К блокам", "Закрыть меню и отметить жезлом в мире", DIM, this::onClose);
        caret += 24;

        // Inline fine adjustment (Shift / Expand + Step Dropdown)
        int sw = (wide - 8) / 3;
        btn(x, caret, sw, 18, !expand ? "✓ Сдвиг области A–B" : "Сдвиг области A–B", "Двигать всю коробку целиком", !expand ? GREEN : DIM, () -> expand = false);
        btn(x + sw + 4, caret, sw, 18, expand ? "✓ Расширение сторон" : "Расширение сторон", "Растягивать выбранную грань", expand ? GREEN : DIM, () -> expand = true);
        List<DropOption> stepOpts = new ArrayList<>();
        for (int sv : STEP_VALUES) {
            stepOpts.add(DropOption.item("Шаг " + sv + " бл.", sv == step, () -> step = sv));
        }
        dropdownBtn(x + (sw + 4) * 2, caret, wide - (sw + 4) * 2, 18, "Шаг: " + step + " бл.", "Размер сдвига/расширения", BLUE, stepOpts);
        caret += 22;

        String[] dirs = {"east", "west", "up", "down", "south", "north"};
        String[] titles = {"+X Восток", "−X Запад", "+Y Вверх", "−Y Вниз", "+Z Юг", "−Z Север"};
        int dw6 = (wide - 20) / 6;
        for (int i = 0; i < 6; i++) {
            int axis = i / 2, delta = (i % 2 == 0 ? 1 : -1) * step;
            String cmd = expand
                ? "expand " + dirs[i] + " " + step
                : "shift " + (axis == 0 ? delta : 0) + " " + (axis == 1 ? delta : 0) + " " + (axis == 2 ? delta : 0);
            int bx = x + i * (dw6 + 4);
            int bw = i == 5 ? wide - 5 * (dw6 + 4) : dw6;
            btn(bx, caret, bw, 18, titles[i], (expand ? "Расширить" : "Сдвинуть") + " на " + step + " бл.", WHITE, both() ? () -> issue(cmd, true) : null);
        }
        caret += 25;

        // Step 2 Card: Assign What This Area Is (Real Dropdown + Auto-Name!)
        sectionHeader("Шаг 2 · Назначь тип области и имя", "14 типов", GOLD);
        area(x, caret, wide, 40, CARD);
        g.outline(x, caret, wide, 40, kind == 8 ? PURPLE : LINE);
        int typeDropW = Math.min(240, wide / 2);
        dropdownBtn(x + 6, caret + 4, typeDropW, 18, "Тип: " + NAMES[kind], "Выбери назначение области из списка", kind == 8 ? PURPLE : GOLD, zoneTypeOptions());
        btn(x + 12 + typeDropW, caret + 4, 118, 18, "Авто-имя", "Подобрать свободное имя (" + autoGenerateName(kind) + ")", BLUE, () -> {
            id = autoGenerateName(kind);
            if (input != null) input.setValue(id);
        });
        if (!pendingTargetForNewTrigger.isEmpty() && kind == 8) {
            pill(x + 136 + typeDropW, caret + 6, "Цель: " + pendingTargetForNewTrigger, GREEN);
        }
        text(HELP[kind], x + 6, caret + 26, wide - 12, DIM);
        caret += 46;

        // Step 3: Save & Configure right away!
        sectionHeader("Шаг 3 · Сохрани и сразу настрой логику", exists() ? "Обновление существующей" : "Создание новой", GREEN);
        boolean canSave = both() && validName(id);
        String nameLabel = id.isEmpty() ? "введи имя сверху" : id;
        List<Choice> actions = new ArrayList<>();
        actions.add(choice(
            (exists() ? "Обновить и настроить ⚙" : "Создать «" + nameLabel + "» и настроить ⚙"),
            !validName(id) ? "Введи имя сверху или нажми «Авто-имя»" : !both() ? "Сначала задай точки A и B"
                : "Сохранить область и сразу перейти к настройке условий/привязки",
            GREEN,
            canSave ? () -> {
                openConfigAfterCreate = true;
                areaAction("set");
            } : null
        ));
        actions.add(choice(
            exists() ? "Просто обновить границы" : "Создать без перехода",
            "Сохранить область и остаться на экране разметки A–B",
            WHITE,
            canSave ? () -> {
                openConfigAfterCreate = false;
                areaAction("set");
            } : null
        ));
        actions.add(choice("Проверить на плане 2D", "Посмотреть A–B среди всех зон данжа", BLUE, () -> go(4)));
        grid(actions, 3);
    }

    // ===== PAGE 2: CONTEXTUAL ZONE & FULL TRIGGER LOGIC CONFIGURATOR =====

    private List<DropOption> allZonesDropOptions(String currentFullKey, java.util.function.Consumer<ParsedZone> onSelect) {
        List<DropOption> opts = new ArrayList<>();
        List<ParsedZone> sorted = allZones();
        sorted.sort(Comparator.comparingInt((ParsedZone z) -> z.kindIdx() == 8 ? 0 : 1)
            .thenComparingInt(ParsedZone::kindIdx).thenComparing(ParsedZone::name, String.CASE_INSENSITIVE_ORDER));
        int lastGroup = -1;
        for (ParsedZone z : sorted) {
            int grp = z.kindIdx() == 8 ? 0 : z.kindIdx() == 0 ? 1 : 2;
            if (grp != lastGroup) {
                opts.add(DropOption.section(grp == 0 ? "Триггеры" : grp == 1 ? "Ворота" : "Остальные области"));
                lastGroup = grp;
            }
            boolean cur = z.fullKey().equalsIgnoreCase(currentFullKey);
            opts.add(DropOption.item(z.title(), HELP[z.kindIdx()], z.kindIdx() == 8 ? PURPLE : WHITE, cur, () -> onSelect.accept(z)));
        }
        return opts;
    }

    private void pageConfigure() {
        List<ParsedZone> zones = allZones();
        if (zones.isEmpty()) {
            info("В этом мире пока нет ни одной области. Сначала выдели область во вкладке «Создать A/B».", GOLD);
            btn(x, caret + 4, 210, 20, "+ Создать первую область", "Перейти к разметке A/B", GREEN, () -> go(1));
            return;
        }
        if (!exists()) {
            // Auto-select first trigger or first zone so config screen is immediately useful!
            ParsedZone pick = zones.stream().filter(z -> z.kindIdx() == 8).findFirst().orElse(zones.getFirst());
            kind = pick.kindIdx(); id = pick.name();
            loadDraftForCurrentZone(false);
        } else {
            loadDraftForCurrentZone(false);
        }

        // Top Zone Switcher Bar
        String fk = key();
        boolean narrow = wide < 480;
        int swW = narrow ? wide - 105 : Math.min(260, wide - 260);
        dropdownBtn(x, caret, swW, 19, "Зона: " + NAMES[kind] + " · " + id,
            "Выбери любую другую область для настройки", kind == 8 ? PURPLE : GREEN,
            allZonesDropOptions(fk, z -> goConfigure(z.kindIdx(), z.name(), 0)));
        if (narrow) {
            dropdownBtn(x + swW + 5, caret, 100, 19, "Действия", "Показать, телепорт или границы",
                BLUE, List.of(
                    DropOption.item("Показать контур", false, () -> areaAction("show")),
                    DropOption.item("Телепорт", false, () -> DungeonLogicClient.tpZone(fk)),
                    DropOption.item("Границы A/B", false, () -> go(1))));
        } else {
            int bx = x + swW + 4;
            btn(bx, caret, 74, 19, "Показать", "Подсветить контур в мире", BLUE, () -> areaAction("show"));
            btn(bx + 78, caret, 74, 19, "Телепорт", "ТП в центр области", BLUE, () -> DungeonLogicClient.tpZone(fk));
            btn(bx + 156, caret, 92, 19, "Границы A/B", "Переразметить углы", WHITE, () -> go(1));
        }
        caret += 23;

        if (draftTrigger != null) {
            renderTriggerConfigurator(fk);
        } else {
            renderNonTriggerConfigurator(fk);
        }
    }

    private void renderTriggerConfigurator(String fk) {
        TriggerSpec spec = draftTrigger;
        RuntimeTriggerState rt = getRuntime(fk);

        // Sub-tabs with live counts
        String[] labels = {
            "Привязка и режим",
            "Условия (" + spec.conditions.size() + ")",
            "Действия (" + spec.actions.size() + (spec.deactivateActions.isEmpty() ? "" : "+" + spec.deactivateActions.size()) + ")",
            "Связи · Тест"
        };
        tabs(labels, subTab, this::switchSubTab);

        // Save / Status Action Strip (always visible on Trigger Configurator!)
        int sy = caret;
        boolean narrow = wide < 480;
        int stripH = narrow ? 43 : 22;
        area(x, sy, wide, stripH, CARD);
        g.outline(x, sy, wide, stripH, "ERROR".equals(rt.status) ? RED : draftDirty ? GOLD : ("ACTIVE".equals(rt.status) ? GREEN : LINE));
        String statusText = spec.isStandalone()
            ? "Свободный триггер (можно подключить позже)"
            : ("→ " + (spec.targetAreaKey.isEmpty() ? DungeonLogicModel.labelOf(TARGET_KINDS, TARGET_KIND_LABELS, spec.targetKind) : spec.targetAreaKey));
        String liveText = runtimeLabel(rt.status) + (rt.detail.isEmpty() ? "" : " · " + rt.detail);
        boolean error = "ERROR".equals(rt.status);
        text(error || narrow ? liveText : statusText + " · " + liveText, x + 6, sy + 7,
            narrow ? wide - 12 : wide - 240, error ? RED : draftDirty ? GOLD : (spec.isStandalone() ? GOLD : GREEN));

        int bx = narrow ? x + 4 : x + wide - 232;
        int by = narrow ? sy + 23 : sy + 2;
        int saveW = narrow ? (wide - 16) / 3 : 106;
        int testW = narrow ? (wide - 16) / 3 : 58;
        btn(bx, by, saveW, 18, draftDirty ? "Сохранить ★" : "Сохранено ✓",
            "Подтверждение сохранения придёт от сервера", draftDirty ? GREEN : DIM, () -> {
                spec.sanitize();
                DungeonLogicClient.saveTrigger(spec);
                showToast(true, "Запрос сохранения отправлен. Ждём подтверждение сервера.");
            });
        btn(bx + saveW + 4, by, testW, 18, "▶ Тест", draftDirty ? "Сначала сохраните правки" : "Выполнить сохранённые действия триггера", draftDirty ? DIM : BLUE, () -> {
            if (draftDirty) { showToast(false, "Сначала сохраните изменения и дождитесь подтверждения."); return; }
            DungeonLogicClient.testTrigger(fk);
        });
        btn(bx + saveW + testW + 8, by, narrow ? wide - saveW - testW - 16 : 56, 18, "↺ Сброс", "Сбросить счётчик, задержку, откат и порядок", GOLD, () -> DungeonLogicClient.resetTrigger(fk));
        caret += stripH + 4;

        switch (subTab) {
            case 0 -> renderTriggerBindingTab(spec);
            case 1 -> renderTriggerConditionsTab(spec, rt);
            case 2 -> renderTriggerActionsTab(spec);
            case 3 -> renderTriggerGraphAndDebugTab(spec, rt);
        }
    }

    private static String runtimeLabel(String status) {
        return switch (status == null ? "" : status) {
            case "ACTIVE" -> "Активен"; case "ERROR" -> "Ошибка";
            case "ARMED" -> "Готов"; case "IDLE" -> "Ожидание";
            case "FIRED" -> "Сработал"; case "DELAY" -> "Задержка";
            case "COOLDOWN" -> "Откат"; case "DISABLED" -> "Выключен";
            default -> "Неизвестно";
        };
    }

    private void renderTriggerBindingTab(TriggerSpec spec) {
        // Row 1: Target Kind dropdown + Target Area dropdown + Preset Templates dropdown
        int w3 = (wide - 8) / 3;
        List<DropOption> tkOpts = new ArrayList<>();
        for (int i = 0; i < TARGET_KINDS.length; i++) {
            String tk = TARGET_KINDS[i];
            tkOpts.add(DropOption.item(TARGET_KIND_LABELS[i], "Привязать триггер к: " + TARGET_KIND_LABELS[i],
                "NONE".equals(tk) ? GOLD : WHITE, tk.equalsIgnoreCase(spec.targetKind), () -> {
                    spec.targetKind = tk;
                    if ("NONE".equals(tk) || "EVENT".equals(tk)) spec.targetAreaKey = "";
                    else {
                        List<ParsedZone> candidates = zonesByKind(tk);
                        spec.targetAreaKey = candidates.isEmpty() ? "" : candidates.getFirst().fullKey();
                    }
                    draftDirty = true;
                }));
        }
        dropdownBtn(x, caret, w3, 19, "К чему: " + DungeonLogicModel.labelOf(TARGET_KINDS, TARGET_KIND_LABELS, spec.targetKind),
            "Привяжи к воротам/комнате/триггеру или оставь свободным на потом", PURPLE, tkOpts);

        // Target Area selector (or info when standalone)
        if ("NONE".equalsIgnoreCase(spec.targetKind)) {
            btn(x + w3 + 4, caret, w3, 19, "Свободный (подключу позже)", "Этот триггер можно привязать в любой момент или читать другими триггерами", GOLD, null);
        } else if ("EVENT".equalsIgnoreCase(spec.targetKind)) {
            btn(x + w3 + 4, caret, w3, 19, "Цель: Ивент Разлома", "Добавь действие «Команда Разлома» на вкладке Действия", GOLD, () -> switchSubTab(2));
        } else {
            List<ParsedZone> candidates = zonesByKind(spec.targetKind);
            List<DropOption> tgtOpts = new ArrayList<>();
            tgtOpts.add(DropOption.item("— Не выбрана (позже) —", "Отвязать конкретную зону", GOLD, spec.targetAreaKey.isEmpty(), () -> {
                spec.targetAreaKey = ""; draftDirty = true;
            }));
            for (ParsedZone pz : candidates) {
                tgtOpts.add(DropOption.item(pz.title(), "Связать с " + pz.fullKey(), WHITE, pz.fullKey().equalsIgnoreCase(spec.targetAreaKey), () -> {
                    spec.targetAreaKey = pz.fullKey();
                    // Convenience: if target is GATE and no gate action yet, offer one automatically? Better: user sees button!
                    draftDirty = true;
                }));
            }
            String curTgt = spec.targetAreaKey.isEmpty() ? "выбери цель" : spec.targetAreaKey;
            dropdownBtn(x + w3 + 4, caret, w3, 19, "Цель: " + curTgt, "Конкретная область выбранного типа",
                spec.targetAreaKey.isEmpty() ? GOLD : GREEN, tgtOpts);
        }

        // Quick Preset Templates Dropdown!
        List<DropOption> preOpts = new ArrayList<>();
        preOpts.add(DropOption.section("Готовые сценарии (1 клик)"));
        for (int i = 0; i < PRESET_IDS.length; i++) {
            String pid = PRESET_IDS[i], plbl = PRESET_LABELS[i];
            preOpts.add(DropOption.item(plbl, "Заполнит условия и действия по шаблону (с учётом выбранной цели)", BLUE, false, () -> {
                TriggerSpec built = DungeonLogicModel.buildPreset(spec.areaKey, pid, spec.targetAreaKey);
                draftTrigger = built;
                draftDirty = true;
                reset();
                showToast(true, "Применён шаблон: " + plbl);
            }));
        }
        dropdownBtn(x + (w3 + 4) * 2, caret, wide - (w3 + 4) * 2, 19, "Готовый шаблон", "Быстро заполнить условия и действия из шаблона", BLUE, preOpts);
        caret += 24;

        // Row 2: Mode + Logic Combinator + Delay/Cooldown
        List<DropOption> modeOpts = new ArrayList<>();
        for (int i = 0; i < MODES.length; i++) {
            String m = MODES[i];
            modeOpts.add(DropOption.item(MODE_LABELS[i], m.equalsIgnoreCase(spec.mode), () -> { spec.mode = m; draftDirty = true; }));
        }
        List<DropOption> opOpts = new ArrayList<>();
        for (int i = 0; i < LOGIC_OPS.length; i++) {
            String op = LOGIC_OPS[i];
            opOpts.add(DropOption.item(LOGIC_OP_LABELS[i], op.equalsIgnoreCase(spec.logicOp), () -> { spec.logicOp = op; draftDirty = true; }));
        }
        dropdownBtn(x, caret, w3, 19, "Режим: " + DungeonLogicModel.labelOf(MODES, MODE_LABELS, spec.mode), "Как часто и как срабатывает триггер", WHITE, modeOpts);
        dropdownBtn(x + w3 + 4, caret, w3, 19, "Логика: " + DungeonLogicModel.labelOf(LOGIC_OPS, LOGIC_OP_LABELS, spec.logicOp), "Как объединяются все условия триггера", GREEN, opOpts);

        // Conditional 3rd slot: minCount for AT_LEAST_N, resetOnWrongOrder for SEQUENCE, or Enabled toggle
        if ("AT_LEAST_N".equals(spec.logicOp)) {
            List<DropOption> nOpts = new ArrayList<>();
            for (int n = 1; n <= 8; n++) {
                int nv = n;
                nOpts.add(DropOption.item("Минимум " + nv + " усл.", spec.minCount == nv, () -> { spec.minCount = nv; draftDirty = true; }));
            }
            dropdownBtn(x + (w3 + 4) * 2, caret, wide - (w3 + 4) * 2, 19, "Порог N: " + spec.minCount, "Сколько условий из списка должно выполниться", GOLD, nOpts);
        } else if ("SEQUENCE".equals(spec.logicOp)) {
            toggleChip(x + (w3 + 4) * 2, caret, wide - (w3 + 4) * 2, 19, "Сброс при ошибке порядка",
                "Если сработало условие не по очереди — начать цепочку сначала", spec.resetOnWrongOrder,
                () -> { spec.resetOnWrongOrder = !spec.resetOnWrongOrder; draftDirty = true; });
        } else {
            toggleChip(x + (w3 + 4) * 2, caret, wide - (w3 + 4) * 2, 19, spec.enabled ? "Триггер активен" : "Триггер выключен",
                "Включить или поставить на паузу обработку этого триггера", spec.enabled,
                () -> { spec.enabled = !spec.enabled; draftDirty = true; });
        }
        caret += 24;

        // Row 3: Delay dropdown + Cooldown dropdown + Enabled (if occupied above)
        List<DropOption> delOpts = new ArrayList<>();
        for (int i = 0; i < DELAY_TICKS.length; i++) {
            int dt = DELAY_TICKS[i];
            delOpts.add(DropOption.item(DELAY_LABELS[i], spec.delayTicks == dt, () -> { spec.delayTicks = dt; draftDirty = true; }));
        }
        List<DropOption> cdOpts = new ArrayList<>();
        for (int i = 0; i < COOLDOWN_TICKS.length; i++) {
            int ct = COOLDOWN_TICKS[i];
            cdOpts.add(DropOption.item(COOLDOWN_LABELS[i], spec.cooldownTicks == ct, () -> { spec.cooldownTicks = ct; draftDirty = true; }));
        }
        dropdownBtn(x, caret, w3, 19, "Задержка: " + formatTicks(spec.delayTicks), "Пауза после выполнения условий перед действием", BLUE, delOpts);
        dropdownBtn(x + w3 + 4, caret, w3, 19, "Откат: " + formatTicks(spec.cooldownTicks), "Минимальная пауза между срабатываниями", BLUE, cdOpts);
        if ("AT_LEAST_N".equals(spec.logicOp) || "SEQUENCE".equals(spec.logicOp)) {
            toggleChip(x + (w3 + 4) * 2, caret, wide - (w3 + 4) * 2, 19, spec.enabled ? "Включён" : "Выключен",
                "Включить или выключить этот триггер", spec.enabled, () -> { spec.enabled = !spec.enabled; draftDirty = true; });
        } else if (!spec.targetAreaKey.isEmpty() && "GATE".equals(spec.targetKind)) {
            btn(x + (w3 + 4) * 2, caret, wide - (w3 + 4) * 2, 19, "+ Действие: Открыть ворота",
                "Быстро добавить действие открытия для " + spec.targetAreaKey, GREEN, () -> {
                    spec.actions.add(new ActionSpec("GATE_OPEN", spec.targetAreaKey, "", 0, 0));
                    draftDirty = true;
                    showToast(true, "Добавлено действие: Открыть " + spec.targetAreaKey);
                });
        }
        caret += 26;

        // Compact Overview Summary of Conditions & Actions with direct 1-click jump buttons!
        sectionHeader("Сводка логики триггера", spec.conditions.size() + " усл. → " + spec.actions.size() + " действ.", GREEN);
        List<Choice> summary = new ArrayList<>();
        summary.add(choice("Настроить условия (" + spec.conditions.size() + ") ›",
            "Добавить логические условия: игроки, редстоун, мобы, предметы, флаги, другие триггеры",
            BLUE, () -> switchSubTab(1)));
        summary.add(choice("Настроить действия (" + spec.actions.size() + ") ›",
            "Что происходит при срабатывании: ворота, звуки, частицы, флаги, спавн, телепорт, цепочка",
            GREEN, () -> switchSubTab(2)));
        summary.add(choice("Связи и живая диагностика ›",
            "Посмотреть кто ссылается на этот триггер и какие условия сейчас выполняются",
            PURPLE, () -> switchSubTab(3)));
        if (!spec.targetAreaKey.isEmpty()) {
            ParsedZone tz = findZone(spec.targetAreaKey);
            if (tz != null) {
                summary.add(choice("Перейти к цели: " + tz.title() + " ›", "Открыть настройки связанной области (Назад вернёт сюда)", GOLD,
                    () -> goConfigure(tz.kindIdx(), tz.name(), 0)));
            }
        }
        grid(summary, 2);
    }

    private List<DropOption> conditionTypeDropOptions(java.util.function.Consumer<String> onPick) {
        List<DropOption> opts = new ArrayList<>();
        opts.add(DropOption.section("Игроки в области"));
        for (int i : new int[]{0, 1, 2, 3, 13}) addCondOpt(opts, i, onPick);
        opts.add(DropOption.section("Мир, предметы и бой"));
        for (int i : new int[]{4, 5, 6, 7, 12}) addCondOpt(opts, i, onPick);
        opts.add(DropOption.section("Логика данжа и ивент"));
        for (int i : new int[]{8, 9, 10, 11}) addCondOpt(opts, i, onPick);
        return opts;
    }

    private void addCondOpt(List<DropOption> opts, int i, java.util.function.Consumer<String> onPick) {
        opts.add(DropOption.item(COND_LABELS[i], COND_HINTS[i], i >= 8 && i <= 10 ? PURPLE : WHITE, false, () -> onPick.accept(COND_TYPES[i])));
    }

    private void renderTriggerConditionsTab(TriggerSpec spec, RuntimeTriggerState rt) {
        // Top bar: Combinator dropdown + "+ Добавить условие ▾" dropdown
        int half = (wide - 4) / 2;
        List<DropOption> opOpts = new ArrayList<>();
        for (int i = 0; i < LOGIC_OPS.length; i++) {
            String op = LOGIC_OPS[i];
            opOpts.add(DropOption.item(LOGIC_OP_LABELS[i], op.equalsIgnoreCase(spec.logicOp), () -> { spec.logicOp = op; draftDirty = true; }));
        }
        dropdownBtn(x, caret, half, 19, "Объединение: " + DungeonLogicModel.labelOf(LOGIC_OPS, LOGIC_OP_LABELS, spec.logicOp),
            "Правило проверки списка условий", GOLD, opOpts);
        dropdownBtn(x + half + 4, caret, wide - half - 4, 19, "+ Добавить условие",
            "Выбрать тип нового логического условия (14 видов)", GREEN,
            conditionTypeDropOptions(type -> {
                ConditionSpec nc = new ConditionSpec(type, false, "", "", 1, 0, false);
                if ("MOBS_CLEARED".equals(type)) nc.paramInt = 0;
                if ("FLAG_EQUALS".equals(type)) { nc.targetKey = ">="; nc.paramText = "puzzle_step"; nc.paramInt = 1; }
                if ("TIME_OF_DAY".equals(type)) nc.paramText = "night";
                if ("PLAYER_STATE".equals(type)) { nc.paramText = "sneaking"; nc.paramInt = 10; }
                if ("BOSS_PHASE".equals(type)) nc.paramText = "ANY_ACTIVE";
                if ("HAS_ITEM".equals(type)) nc.paramText = "minecraft:tripwire_hook";
                spec.conditions.add(nc);
                editCondIdx = spec.conditions.size() - 1;
                draftDirty = true;
                reset();
            }));
        caret += 23;

        // Inline Condition Inspector if one is selected!
        if (editCondIdx >= 0 && editCondIdx < spec.conditions.size()) {
            ConditionSpec c = spec.conditions.get(editCondIdx);
            int cardH = 66;
            area(x, caret, wide, cardH, CARD);
            g.outline(x, caret, wide, cardH, BLUE);
            int cTop = caret + 4;
            int w3 = (wide - 20) / 3;
            dropdownBtn(x + 6, cTop, w3, 18, "Тип: " + DungeonLogicModel.labelOf(COND_TYPES, COND_LABELS, c.type),
                "Сменить тип условия", BLUE, conditionTypeDropOptions(t -> { c.type = t; draftDirty = true; reset(); }));
            toggleChip(x + 10 + w3, cTop, Math.max(32, Math.min(118, wide - w3 - 103)), 18, "НЕ (инверсия)", "Условие сработает, когда оно ЛОЖНО", c.negated,
                () -> { c.negated = !c.negated; draftDirty = true; });
            btn(x + wide - 88, cTop, 82, 18, "Готово ✓", "Свернуть редактор условия", GREEN, () -> { editCondIdx = -1; reset(); });

            // Contextual row 2 inside inspector card!
            renderConditionParamRow(c, x + 6, cTop + 22, wide - 12);
            text("Итого: " + c.summary(), x + 6, cTop + 46, wide - 12, GOLD);
            caret += cardH + 5;
        }

        // Scrollable Condition List
        if (spec.conditions.isEmpty()) {
            info("Условий пока нет — нажми «+ Добавить условие ▾» выше (например, вход игрока, редстоун, предмет, зачистка, флаг или другой триггер).", DIM);
            return;
        }
        int rowH = 22;
        int visible = compactBody ? spec.conditions.size() : Math.max(1, (bottom - caret) / rowH);
        if (!compactBody) {
            limit = Math.max(0, spec.conditions.size() - visible);
            scroll = Math.clamp(scroll, 0, limit);
        } else compactEnd = Math.max(compactEnd, caret + spec.conditions.size() * rowH);
        int start = compactBody ? 0 : scroll;
        for (int i = start; i < Math.min(spec.conditions.size(), start + visible); i++) {
            int idx = i;
            ConditionSpec c = spec.conditions.get(i);
            boolean met = (rt.conditionMask & (1 << i)) != 0;
            int ry = caret + (i - start) * rowH;
            boolean editing = idx == editCondIdx;

            int mainW = wide - 134 - (limit > 0 ? 7 : 0);
            String num = "SEQUENCE".equals(spec.logicOp) ? ("Шаг " + (idx + 1) + ". ") : ("#" + (idx + 1) + " ");
            String mark = met ? "✓ " : "○ ";
            btn(x, ry, mainW, 19, mark + num + c.summary(), "Нажми чтобы настроить параметры условия",
                editing ? BLUE : met ? GREEN : WHITE, () -> { editCondIdx = editing ? -1 : idx; reset(); });
            int bx = x + mainW + 4;
            btn(bx, ry, 34, 19, c.negated ? "НЕ✓" : "НЕ", "Инвертировать условие", c.negated ? GOLD : DIM,
                () -> { c.negated = !c.negated; draftDirty = true; });
            btn(bx + 38, ry, 22, 19, "↑", "Выше в порядке", WHITE, idx > 0 ? () -> {
                Collections.swap(spec.conditions, idx, idx - 1);
                if (editCondIdx == idx) editCondIdx--;
                draftDirty = true;
            } : null);
            btn(bx + 64, ry, 22, 19, "↓", "Ниже в порядке", WHITE, idx < spec.conditions.size() - 1 ? () -> {
                Collections.swap(spec.conditions, idx, idx + 1);
                if (editCondIdx == idx) editCondIdx++;
                draftDirty = true;
            } : null);
            btn(bx + 90, ry, 36, 19, "×", "Удалить условие", RED, () -> {
                spec.conditions.remove(idx);
                if (editCondIdx >= spec.conditions.size()) editCondIdx = -1;
                draftDirty = true;
                reset();
            });
        }
    }

    private void renderConditionParamRow(ConditionSpec c, int rx, int ry, int rw) {
        int bw3 = (rw - 8) / 3;
        switch (c.type) {
            case "PLAYER_ENTER" -> {
                List<DropOption> opts = new ArrayList<>();
                for (int n : new int[]{1, 2, 3, 4, 5, 6, 8, 10}) opts.add(DropOption.item("Минимум " + n + " игр.", c.paramInt == n, () -> { c.paramInt = n; draftDirty = true; }));
                dropdownBtn(rx, ry, bw3, 18, "Игроков ≥ " + Math.max(1, c.paramInt), "Минимальное число игроков в зоне", WHITE, opts);
            }
            case "PLAYER_STAY" -> {
                List<DropOption> secs = new ArrayList<>();
                for (int s : new int[]{1, 2, 3, 5, 8, 10, 15, 30}) secs.add(DropOption.item("Удержание " + s + " с", c.paramInt == s, () -> { c.paramInt = s; draftDirty = true; }));
                List<DropOption> cnts = new ArrayList<>();
                for (int n : new int[]{1, 2, 3, 4, 5, 8}) cnts.add(DropOption.item("Игроков ≥ " + n, Math.max(1, c.paramInt2) == n, () -> { c.paramInt2 = n; draftDirty = true; }));
                dropdownBtn(rx, ry, bw3, 18, "Держать: " + Math.max(1, c.paramInt) + " с", "Сколько секунд без выхода", WHITE, secs);
                dropdownBtn(rx + bw3 + 4, ry, bw3, 18, "Игроков ≥ " + Math.max(1, c.paramInt2 == 0 ? 1 : c.paramInt2), "Сколько игроков должны стоять", WHITE, cnts);
            }
            case "PLAYER_COUNT" -> {
                List<DropOption> mins = new ArrayList<>(), maxs = new ArrayList<>();
                for (int n = 1; n <= 10; n++) { int v = n; mins.add(DropOption.item("От " + v, c.paramInt == v, () -> { c.paramInt = v; draftDirty = true; })); }
                maxs.add(DropOption.item("Без ограничения", c.paramInt2 <= 0, () -> { c.paramInt2 = 0; draftDirty = true; }));
                for (int n = 1; n <= 10; n++) { int v = n; maxs.add(DropOption.item("До " + v, c.paramInt2 == v, () -> { c.paramInt2 = v; draftDirty = true; })); }
                dropdownBtn(rx, ry, bw3, 18, "От: " + Math.max(1, c.paramInt), "Минимум игроков", WHITE, mins);
                dropdownBtn(rx + bw3 + 4, ry, bw3, 18, "До: " + (c.paramInt2 <= 0 ? "∞" : c.paramInt2), "Максимум игроков", WHITE, maxs);
            }
            case "HAS_ITEM" -> {
                List<DropOption> items = new ArrayList<>();
                for (int i = 0; i < ITEM_PRESETS.length; i++) {
                    String pid = ITEM_PRESETS[i];
                    items.add(DropOption.item(ITEM_PRESET_LABELS[i], pid.equalsIgnoreCase(c.paramText), () -> {
                        c.paramText = pid; draftDirty = true; if (input != null) input.setValue(pid);
                    }));
                }
                List<DropOption> cnts = new ArrayList<>();
                for (int n : new int[]{1, 2, 3, 4, 8, 16, 32, 64}) cnts.add(DropOption.item("Кол-во: " + n, c.paramInt == n, () -> { c.paramInt = n; draftDirty = true; }));
                dropdownBtn(rx, ry, bw3, 18, "Предмет: " + (c.paramText.isEmpty() ? "выбери" : shortId(c.paramText)), "Выбери предмет или введи ID сверху", GOLD, items);
                dropdownBtn(rx + bw3 + 4, ry, bw3 - 20, 18, "Штук: " + Math.max(1, c.paramInt), "Сколько штук нужно", WHITE, cnts);
                toggleChip(rx + 2 * bw3 - 12, ry, rw - (2 * bw3 - 12), 18, "Забрать при сраб.", "Списать предмет из инвентаря", c.consume, () -> { c.consume = !c.consume; draftDirty = true; });
            }
            case "BLOCK_INTERACT" -> {
                List<DropOption> blks = new ArrayList<>();
                for (int i = 0; i < BLOCK_PRESETS.length; i++) {
                    String bp = BLOCK_PRESETS[i];
                    blks.add(DropOption.item(BLOCK_PRESET_LABELS[i], bp.equalsIgnoreCase(c.paramText), () -> {
                        c.paramText = bp; draftDirty = true; if (input != null) input.setValue(bp);
                    }));
                }
                dropdownBtn(rx, ry, bw3 * 2, 18, "Блок: " + DungeonLogicModel.labelOf(BLOCK_PRESETS, BLOCK_PRESET_LABELS, c.paramText),
                    "Какой блок надо нажать ПКМ внутри зоны (или введи ID сверху)", WHITE, blks);
            }
            case "REDSTONE_POWER" -> {
                List<DropOption> pwrs = new ArrayList<>();
                for (int p : new int[]{1, 4, 8, 12, 15}) pwrs.add(DropOption.item("Сила сигнала ≥ " + p, c.paramInt == p, () -> { c.paramInt = p; draftDirty = true; }));
                dropdownBtn(rx, ry, bw3, 18, "Сила редстоуна ≥ " + Math.clamp(c.paramInt, 1, 15), "Минимальный уровень редстоун-сигнала", RED, pwrs);
            }
            case "MOBS_CLEARED" -> {
                List<DropOption> zOpts = new ArrayList<>();
                zOpts.add(DropOption.item("Эта же область", c.targetKey.isEmpty(), () -> { c.targetKey = ""; draftDirty = true; }));
                for (ParsedZone z : allZones()) {
                    if (z.kindIdx() == 3 || z.kindIdx() == 10 || z.kindIdx() == 7) {
                        zOpts.add(DropOption.item(z.title(), z.fullKey().equalsIgnoreCase(c.targetKey), () -> { c.targetKey = z.fullKey(); draftDirty = true; }));
                    }
                }
                List<DropOption> aliveOpts = new ArrayList<>();
                for (int n : new int[]{0, 1, 2, 3, 5}) aliveOpts.add(DropOption.item("Живых мобов ≤ " + n, c.paramInt == n, () -> { c.paramInt = n; draftDirty = true; }));
                dropdownBtn(rx, ry, bw3 * 2, 18, "Зона боя: " + (c.targetKey.isEmpty() ? "эта область" : c.targetKey), "Где проверять враждебных мобов", GOLD, zOpts);
                dropdownBtn(rx + bw3 * 2 + 4, ry, rw - bw3 * 2 - 4, 18, "Живых ≤ " + Math.max(0, c.paramInt), "0 = полная зачистка", WHITE, aliveOpts);
            }
            case "TRIGGER_ACTIVE" -> {
                List<DropOption> tOpts = new ArrayList<>();
                for (ParsedZone t : zonesByKind("trigger")) {
                    if (t.fullKey().equalsIgnoreCase(draftTrigger.areaKey)) continue;
                    tOpts.add(DropOption.item(t.title(), t.fullKey().equalsIgnoreCase(c.targetKey), () -> { c.targetKey = t.fullKey(); draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3 * 2, 18, "Триггер: " + (c.targetKey.isEmpty() ? "выбери триггер" : c.targetKey),
                    "Какой другой триггер должен быть активен / сработать", PURPLE, tOpts);
            }
            case "FLAG_EQUALS" -> {
                List<DropOption> fOpts = new ArrayList<>();
                Set<String> allF = new LinkedHashSet<>(logic().flags.keySet());
                allF.addAll(logic().defaultFlags.keySet());
                allF.addAll(List.of("puzzle_seals", "levers_pulled", "boss_key", "room_cleared"));
                for (String fn : allF) {
                    fOpts.add(DropOption.item(fn + " (= " + logic().flags.getOrDefault(fn, 0) + ")", fn.equalsIgnoreCase(c.paramText), () -> {
                        c.paramText = fn; draftDirty = true; if (input != null) input.setValue(fn);
                    }));
                }
                List<DropOption> cmpOpts = new ArrayList<>();
                for (String op : COMPARE_OPS) cmpOpts.add(DropOption.item(op, op.equals(c.targetKey), () -> { c.targetKey = op; draftDirty = true; }));
                dropdownBtn(rx, ry, bw3, 18, "Флаг: " + (c.paramText.isEmpty() ? "имя сверху" : c.paramText), "Выбери существующий флаг или введи сверху", BLUE, fOpts);
                dropdownBtn(rx + bw3 + 4, ry, 74, 18, "Оп: " + (c.targetKey.isEmpty() ? "==" : c.targetKey), "Оператор сравнения", GOLD, cmpOpts);
                int vx = rx + bw3 + 82;
                btn(vx, ry, 28, 18, "−1", "Уменьшить порог", WHITE, () -> { c.paramInt--; draftDirty = true; });
                btn(vx + 32, ry, 58, 18, "= " + c.paramInt, "Сбросить в 1", GREEN, () -> { c.paramInt = 1; draftDirty = true; });
                btn(vx + 94, ry, 28, 18, "+1", "Увеличить порог", WHITE, () -> { c.paramInt++; draftDirty = true; });
            }
            case "GATE_STATE" -> {
                List<DropOption> gOpts = new ArrayList<>();
                for (ParsedZone g : zonesByKind("gate")) {
                    gOpts.add(DropOption.item(g.title(), g.fullKey().equalsIgnoreCase(c.targetKey), () -> { c.targetKey = g.fullKey(); draftDirty = true; }));
                }
                List<DropOption> sOpts = List.of(
                    DropOption.item("Ворота ОТКРЫТЫ", c.paramInt == 0, () -> { c.paramInt = 0; draftDirty = true; }),
                    DropOption.item("Ворота ЗАКРЫТЫ", c.paramInt != 0, () -> { c.paramInt = 1; draftDirty = true; })
                );
                dropdownBtn(rx, ry, bw3 * 2, 18, "Ворота: " + (c.targetKey.isEmpty() ? "выбери" : c.targetKey), "Какие ворота проверять", GOLD, gOpts);
                dropdownBtn(rx + bw3 * 2 + 4, ry, rw - bw3 * 2 - 4, 18, c.paramInt == 0 ? "Открыты" : "Закрыты", "Нужное состояние ворот", WHITE, sOpts);
            }
            case "BOSS_PHASE" -> {
                List<DropOption> pOpts = new ArrayList<>();
                for (int i = 0; i < BOSS_PHASE_PRESETS.length; i++) {
                    String bp = BOSS_PHASE_PRESETS[i];
                    pOpts.add(DropOption.item(BOSS_PHASE_LABELS[i], bp.equalsIgnoreCase(c.paramText), () -> { c.paramText = bp; draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3 * 2, 18, "Этап: " + DungeonLogicModel.labelOf(BOSS_PHASE_PRESETS, BOSS_PHASE_LABELS, c.paramText), "Этап ивента Разлома", GOLD, pOpts);
            }
            case "TIME_OF_DAY" -> {
                List<DropOption> tOpts = new ArrayList<>();
                for (int i = 0; i < TIME_PRESETS.length; i++) {
                    String tp = TIME_PRESETS[i];
                    tOpts.add(DropOption.item(TIME_LABELS[i], tp.equalsIgnoreCase(c.paramText), () -> { c.paramText = tp; draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3, 18, "Время: " + DungeonLogicModel.labelOf(TIME_PRESETS, TIME_LABELS, c.paramText), "Время суток мира", BLUE, tOpts);
            }
            case "PLAYER_STATE" -> {
                List<DropOption> psOpts = new ArrayList<>();
                for (int i = 0; i < PSTATE_PRESETS.length; i++) {
                    String pp = PSTATE_PRESETS[i];
                    psOpts.add(DropOption.item(PSTATE_LABELS[i], pp.equalsIgnoreCase(c.paramText), () -> { c.paramText = pp; draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3, 18, "Состояние: " + DungeonLogicModel.labelOf(PSTATE_PRESETS, PSTATE_LABELS, c.paramText), "Требование к игроку в зоне", WHITE, psOpts);
                if ("hp_below".equals(c.paramText)) {
                    List<DropOption> hpOpts = new ArrayList<>();
                    for (int h : new int[]{4, 6, 10, 14, 18}) hpOpts.add(DropOption.item("HP ≤ " + h, c.paramInt == h, () -> { c.paramInt = h; draftDirty = true; }));
                    dropdownBtn(rx + bw3 + 4, ry, bw3, 18, "Порог HP ≤ " + Math.max(1, c.paramInt), "Максимум здоровья (из 20)", RED, hpOpts);
                }
            }
            default -> text("Условие готово — дополнительных параметров не требуется.", rx, ry + 5, rw, DIM);
        }
    }

    private List<DropOption> actionTypeDropOptions(java.util.function.Consumer<String> onPick) {
        List<DropOption> opts = new ArrayList<>();
        opts.add(DropOption.section("Ворота и области"));
        for (int i : new int[]{0, 1, 2, 3, 4}) addActOpt(opts, i, onPick);
        opts.add(DropOption.section("Логика, флаги и цепочки"));
        for (int i : new int[]{5, 6, 7, 8}) addActOpt(opts, i, onPick);
        opts.add(DropOption.section("Эффекты, мобы, телепорт и ивент"));
        for (int i : new int[]{9, 10, 11, 12, 13, 14, 15}) addActOpt(opts, i, onPick);
        return opts;
    }

    private void addActOpt(List<DropOption> opts, int i, java.util.function.Consumer<String> onPick) {
        opts.add(DropOption.item(ACTION_LABELS[i], ACTION_LABELS[i], i <= 2 ? GOLD : i <= 8 ? PURPLE : WHITE, false, () -> onPick.accept(ACTION_TYPES[i])));
    }

    private void renderTriggerActionsTab(TriggerSpec spec) {
        List<ActionSpec> list = editDeactivateList ? spec.deactivateActions : spec.actions;

        int w3 = (wide - 8) / 3;
        btn(x, caret, w3, 19, (!editDeactivateList ? "✓ " : "") + "При активации (" + spec.actions.size() + ")",
            "Действия, когда триггер сработал", !editDeactivateList ? GREEN : DIM, () -> { editDeactivateList = false; editActIdx = -1; reset(); });
        btn(x + w3 + 4, caret, w3, 19, (editDeactivateList ? "✓ " : "") + "При снятии / Hold (" + spec.deactivateActions.size() + ")",
            "Действия при деактивации в режимах Удержание / Переключатель", editDeactivateList ? GOLD : DIM, () -> { editDeactivateList = true; editActIdx = -1; reset(); });
        dropdownBtn(x + (w3 + 4) * 2, caret, wide - (w3 + 4) * 2, 19, "+ Добавить действие",
            "Выбери действие (16 видов)", GREEN, actionTypeDropOptions(type -> {
                ActionSpec na = new ActionSpec(type, "", "", 0, 0);
                if (type.startsWith("GATE_") && spec.targetAreaKey.startsWith("GATE.")) na.targetKey = spec.targetAreaKey;
                if ("PLAY_SOUND".equals(type)) na.paramText = "gate_open";
                if ("PARTICLES".equals(type)) na.paramText = "portal";
                if ("MESSAGE_TITLE".equals(type)) { na.targetKey = "title"; na.paramText = "Механизм активирован!"; na.paramInt = 64; }
                if ("FLAG_SET".equals(type) || "FLAG_ADD".equals(type)) { na.paramText = "puzzle_seals"; na.paramInt = 1; }
                if ("SPAWN_MOBS".equals(type)) { na.paramText = "minecraft:skeleton"; na.paramInt = 3; }
                if ("GIVE_EFFECT".equals(type)) { na.paramText = "speed"; na.paramInt = 15; }
                if ("EVENT_COMMAND".equals(type)) na.paramText = "route_hint";
                list.add(na);
                editActIdx = list.size() - 1;
                draftDirty = true;
                reset();
            }));
        caret += 23;

        if (editActIdx >= 0 && editActIdx < list.size()) {
            ActionSpec a = list.get(editActIdx);
            int cardH = 66;
            area(x, caret, wide, cardH, CARD);
            g.outline(x, caret, wide, cardH, GREEN);
            int cTop = caret + 4;
            dropdownBtn(x + 6, cTop, wide / 2, 18, "Действие: " + DungeonLogicModel.labelOf(ACTION_TYPES, ACTION_LABELS, a.type),
                "Сменить тип действия", GREEN, actionTypeDropOptions(t -> { a.type = t; draftDirty = true; reset(); }));
            btn(x + wide - 88, cTop, 82, 18, "Готово ✓", "Свернуть редактор действия", GREEN, () -> { editActIdx = -1; reset(); });
            renderActionParamRow(a, x + 6, cTop + 22, wide - 12);
            text("Итого: " + a.summary(), x + 6, cTop + 46, wide - 12, GOLD);
            caret += cardH + 5;
        }

        if (list.isEmpty()) {
            info(editDeactivateList
                ? "Действий при деактивации нет (нужны для режимов «Удержание» и «Переключатель», например закрыть ворота обратно)."
                : "Действий пока нет — свободный триггер работает как датчик. Нажми «+ Добавить действие ▾» чтобы связать его с воротами, флагами или эффектами.", DIM);
            return;
        }

        int rowH = 22;
        int visible = compactBody ? list.size() : Math.max(1, (bottom - caret) / rowH);
        if (!compactBody) {
            limit = Math.max(0, list.size() - visible);
            scroll = Math.clamp(scroll, 0, limit);
        } else compactEnd = Math.max(compactEnd, caret + list.size() * rowH);
        int start = compactBody ? 0 : scroll;
        for (int i = start; i < Math.min(list.size(), start + visible); i++) {
            int idx = i;
            ActionSpec a = list.get(i);
            int ry = caret + (i - start) * rowH;
            boolean editing = idx == editActIdx;
            int mainW = wide - 96 - (limit > 0 ? 7 : 0);
            btn(x, ry, mainW, 19, (idx + 1) + ". " + a.summary(), "Нажми чтобы настроить действие", editing ? GREEN : WHITE,
                () -> { editActIdx = editing ? -1 : idx; reset(); });
            int bx = x + mainW + 4;
            btn(bx, ry, 22, 19, "↑", "Выше", WHITE, idx > 0 ? () -> { Collections.swap(list, idx, idx - 1); draftDirty = true; } : null);
            btn(bx + 26, ry, 22, 19, "↓", "Ниже", WHITE, idx < list.size() - 1 ? () -> { Collections.swap(list, idx, idx + 1); draftDirty = true; } : null);
            btn(bx + 52, ry, 36, 19, "×", "Удалить действие", RED, () -> {
                list.remove(idx);
                if (editActIdx >= list.size()) editActIdx = -1;
                draftDirty = true;
                reset();
            });
        }
    }

    private void renderActionParamRow(ActionSpec a, int rx, int ry, int rw) {
        int bw3 = (rw - 8) / 3;
        switch (a.type) {
            case "GATE_OPEN", "GATE_CLOSE", "GATE_TOGGLE" -> {
                List<DropOption> opts = new ArrayList<>();
                for (ParsedZone g : zonesByKind("gate")) {
                    opts.add(DropOption.item(g.title(), g.fullKey().equalsIgnoreCase(a.targetKey), () -> { a.targetKey = g.fullKey(); draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3 * 2, 18, "Ворота: " + (a.targetKey.isEmpty() ? "выбери ворота" : a.targetKey), "Целевые ворота", GOLD, opts);
            }
            case "ZONE_ENABLE", "ZONE_DISABLE", "TELEPORT_ZONE" -> {
                dropdownBtn(rx, ry, bw3 * 2, 18, "Целевая зона: " + (a.targetKey.isEmpty() ? "выбери область" : a.targetKey),
                    "Любая сохранённая зона данжа", BLUE, allZonesDropOptions(a.targetKey, z -> { a.targetKey = z.fullKey(); draftDirty = true; }));
            }
            case "TRIGGER_FIRE", "TRIGGER_RESET" -> {
                List<DropOption> opts = new ArrayList<>();
                for (ParsedZone t : zonesByKind("trigger")) {
                    if ("TRIGGER_FIRE".equals(a.type) && t.fullKey().equalsIgnoreCase(draftTrigger.areaKey)) continue;
                    opts.add(DropOption.item(t.title(), t.fullKey().equalsIgnoreCase(a.targetKey), () -> { a.targetKey = t.fullKey(); draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3 * 2, 18, "Триггер: " + (a.targetKey.isEmpty() ? "выбери триггер" : a.targetKey), "Целевой триггер цепочки", PURPLE, opts);
            }
            case "FLAG_SET", "FLAG_ADD" -> {
                List<DropOption> fOpts = new ArrayList<>();
                Set<String> allF = new LinkedHashSet<>(logic().flags.keySet());
                allF.addAll(logic().defaultFlags.keySet());
                allF.addAll(List.of("puzzle_seals", "levers_pulled", "boss_key", "room_cleared"));
                for (String fn : allF) {
                    fOpts.add(DropOption.item(fn, fn.equalsIgnoreCase(a.paramText), () -> {
                        a.paramText = fn; draftDirty = true; if (input != null) input.setValue(fn);
                    }));
                }
                dropdownBtn(rx, ry, bw3, 18, "Флаг: " + (a.paramText.isEmpty() ? "имя сверху" : a.paramText), "Выбери флаг или введи сверху", BLUE, fOpts);
                int vx = rx + bw3 + 8;
                btn(vx, ry, 28, 18, "−1", "Уменьшить", WHITE, () -> { a.paramInt--; draftDirty = true; });
                btn(vx + 32, ry, 64, 18, ("FLAG_ADD".equals(a.type) && a.paramInt >= 0 ? "+" : "") + a.paramInt, "Сбросить в 1", GREEN, () -> { a.paramInt = 1; draftDirty = true; });
                btn(vx + 100, ry, 28, 18, "+1", "Увеличить", WHITE, () -> { a.paramInt++; draftDirty = true; });
            }
            case "MESSAGE_TITLE" -> {
                List<DropOption> stOpts = new ArrayList<>(), radOpts = new ArrayList<>();
                for (int i = 0; i < MSG_STYLES.length; i++) {
                    String s = MSG_STYLES[i];
                    stOpts.add(DropOption.item(MSG_STYLE_LABELS[i], s.equalsIgnoreCase(a.targetKey), () -> { a.targetKey = s; draftDirty = true; }));
                }
                for (int i = 0; i < MSG_RADII.length; i++) {
                    int rv = Integer.parseInt(MSG_RADII[i]);
                    radOpts.add(DropOption.item(MSG_RADIUS_LABELS[i], a.paramInt == rv, () -> { a.paramInt = rv; draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3, 18, "Вид: " + DungeonLogicModel.labelOf(MSG_STYLES, MSG_STYLE_LABELS, a.targetKey), "Текст вводи в поле сверху", BLUE, stOpts);
                dropdownBtn(rx + bw3 + 4, ry, bw3, 18, "Кому: " + DungeonLogicModel.labelOf(MSG_RADII, MSG_RADIUS_LABELS, String.valueOf(a.paramInt)), "Аудитория сообщения", WHITE, radOpts);
            }
            case "PLAY_SOUND" -> {
                List<DropOption> sOpts = new ArrayList<>();
                for (int i = 0; i < SOUND_PRESETS.length; i++) {
                    String sp = SOUND_PRESETS[i];
                    sOpts.add(DropOption.item(SOUND_LABELS[i], sp.equalsIgnoreCase(a.paramText), () -> { a.paramText = sp; draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3 * 2, 18, "Звук: " + DungeonLogicModel.labelOf(SOUND_PRESETS, SOUND_LABELS, a.paramText), "Выбрать звуковой эффект", BLUE, sOpts);
            }
            case "PARTICLES" -> {
                List<DropOption> pOpts = new ArrayList<>();
                for (int i = 0; i < PARTICLE_PRESETS.length; i++) {
                    String pp = PARTICLE_PRESETS[i];
                    pOpts.add(DropOption.item(PARTICLE_LABELS[i], pp.equalsIgnoreCase(a.paramText), () -> { a.paramText = pp; draftDirty = true; }));
                }
                dropdownBtn(rx, ry, bw3, 18, "Частицы: " + DungeonLogicModel.labelOf(PARTICLE_PRESETS, PARTICLE_LABELS, a.paramText), "Эффект частиц", PURPLE, pOpts);
                dropdownBtn(rx + bw3 + 4, ry, bw3, 18, "Где: " + (a.targetKey.isEmpty() ? "в этой зоне" : a.targetKey), "Зона вспышки", WHITE,
                    allZonesDropOptions(a.targetKey, z -> { a.targetKey = z.fullKey(); draftDirty = true; }));
            }
            case "SPAWN_MOBS" -> {
                List<DropOption> mOpts = new ArrayList<>(), cOpts = new ArrayList<>();
                for (int i = 0; i < MOB_PRESETS.length; i++) {
                    String mp = MOB_PRESETS[i];
                    mOpts.add(DropOption.item(MOB_LABELS[i], mp.equalsIgnoreCase(a.paramText), () -> { a.paramText = mp; draftDirty = true; }));
                }
                for (int n : new int[]{1, 2, 3, 4, 6, 8, 12}) cOpts.add(DropOption.item(n + " моб.", a.paramInt == n, () -> { a.paramInt = n; draftDirty = true; }));
                dropdownBtn(rx, ry, bw3, 18, "Моб: " + DungeonLogicModel.labelOf(MOB_PRESETS, MOB_LABELS, a.paramText), "Тип существа", RED, mOpts);
                dropdownBtn(rx + bw3 + 4, ry, 84, 18, "Шт: " + Math.max(1, a.paramInt), "Количество", WHITE, cOpts);
                dropdownBtn(rx + bw3 + 92, ry, rw - bw3 - 92, 18, "Точка: " + (a.targetKey.isEmpty() ? "здесь" : a.targetKey), "Зона SPAWN/ROOM", BLUE,
                    allZonesDropOptions(a.targetKey, z -> { a.targetKey = z.fullKey(); draftDirty = true; }));
            }
            case "GIVE_EFFECT" -> {
                List<DropOption> eOpts = new ArrayList<>(), dOpts = new ArrayList<>();
                for (int i = 0; i < EFFECT_PRESETS.length; i++) {
                    String ep = EFFECT_PRESETS[i];
                    eOpts.add(DropOption.item(EFFECT_LABELS[i], ep.equalsIgnoreCase(a.paramText), () -> { a.paramText = ep; draftDirty = true; }));
                }
                for (int s : new int[]{5, 10, 15, 30, 60, 120}) dOpts.add(DropOption.item(s + " сек", a.paramInt == s, () -> { a.paramInt = s; draftDirty = true; }));
                dropdownBtn(rx, ry, bw3, 18, "Эффект: " + DungeonLogicModel.labelOf(EFFECT_PRESETS, EFFECT_LABELS, a.paramText), "Эффект зелья", GREEN, eOpts);
                dropdownBtn(rx + bw3 + 4, ry, bw3, 18, "Время: " + Math.max(1, a.paramInt) + " с", "Длительность", WHITE, dOpts);
            }
            case "EVENT_COMMAND" -> {
                List<DropOption> evOpts = new ArrayList<>();
                for (int i = 0; i < EVENT_CMD_PRESETS.length; i++) {
                    String ep = EVENT_CMD_PRESETS[i];
                    evOpts.add(DropOption.item(EVENT_CMD_LABELS[i], ep.equalsIgnoreCase(a.paramText), () -> {
                        a.paramText = ep; draftDirty = true; if (input != null) input.setValue(ep);
                    }));
                }
                dropdownBtn(rx, ry, bw3 * 2, 18, "Команда: " + DungeonLogicModel.labelOf(EVENT_CMD_PRESETS, EVENT_CMD_LABELS, a.paramText), "Безопасная команда Разлома", GOLD, evOpts);
            }
            default -> {}
        }
    }

    private void renderTriggerGraphAndDebugTab(TriggerSpec spec, RuntimeTriggerState rt) {
        List<Choice> cells = new ArrayList<>();
        // Live runtime card
        sectionHeader("Живая диагностика и граф связей", "Срабатываний: " + rt.firedCount, BLUE);
        info("Статус: " + runtimeLabel(rt.status) + " · " + (rt.detail.isEmpty() ? "ожидание" : rt.detail)
            + (rt.delayRemainTicks > 0 ? " · Задержка " + formatTicks(rt.delayRemainTicks) : "")
            + (rt.cooldownRemainTicks > 0 ? " · Откат " + formatTicks(rt.cooldownRemainTicks) : "")
            + ("SEQUENCE".equals(spec.logicOp) ? " · Шаг порядка: " + rt.sequenceStep + "/" + spec.conditions.size() : ""), WHITE);

        // Outgoing targets
        Set<String> outgoing = new LinkedHashSet<>();
        if (!spec.targetAreaKey.isEmpty()) outgoing.add(spec.targetAreaKey);
        for (ActionSpec a : spec.actions) if (!a.targetKey.isEmpty() && a.targetKey.contains(".")) outgoing.add(a.targetKey);
        for (String ok : outgoing) {
            ParsedZone tz = findZone(ok);
            cells.add(choice("→ Исходящая: " + (tz != null ? tz.title() : ok + " (НЕ НАЙДЕНА!)"),
                tz != null ? "Перейти к настройкам цели (Назад вернёт сюда)" : "Битая ссылка — цель удалена!",
                tz != null ? GREEN : RED,
                tz != null ? () -> goConfigure(tz.kindIdx(), tz.name(), 0) : null));
        }
        // Incoming triggers
        for (TriggerSpec inc : incomingTriggers(spec.areaKey)) {
            ParsedZone iz = findZone(inc.areaKey);
            if (iz != null) {
                cells.add(choice("← Входящий: " + iz.title(), "Этот триггер ссылается сюда — кликни чтобы перейти", PURPLE,
                    () -> goConfigure(iz.kindIdx(), iz.name(), 0)));
            }
        }
        if (outgoing.isEmpty() && incomingTriggers(spec.areaKey).isEmpty()) {
            info("Связей пока нет — это свободный триггер. Можно привязать на вкладке «Привязка» или подключить из другого триггера.", GOLD);
        }
        cells.add(choice("Удалить логику триггера", "Очистить все условия и действия (сама область останется)", RED,
            () -> ask("Удалить логику для " + spec.areaKey + "?", () -> {
                DungeonLogicClient.deleteTrigger(spec.areaKey);
                draftTrigger = null; draftDirty = false; reset();
            })));
        grid(cells, 2);
    }

    private void renderNonTriggerConfigurator(String fk) {
        sectionHeader("Настройки области: " + NAMES[kind] + " · " + id, enabled() ? "АКТИВНА" : "ВЫКЛ / ОТКР", GOLD);
        info(HELP[kind], DIM);

        List<Choice> cells = new ArrayList<>();
        if (draftMeta != null) {
            cells.add(choice("Сохранить заметку области", "Сохранить описание из поля сверху для " + fk, GREEN, () -> {
                draftMeta.areaKey = fk;
                DungeonLogicClient.saveMeta(draftMeta);
                showToast(true, "Заметка для " + fk + " сохранена.");
            }));
        }
        cells.add(choice("+ Создать триггер для этой области",
            "Перейти к разметке нового триггера с готовой привязкой к " + fk, PURPLE, () -> {
                pendingTargetForNewTrigger = fk;
                kind = 8; id = autoGenerateName(8);
                go(1);
            }));
        cells.add(choice("Добавить триггер-логику прямо сюда",
            "Превратить саму область " + fk + " в активный логический узел с условиями", BLUE, () -> {
                draftTrigger = new TriggerSpec(fk);
                draftTrigger.conditions.add(new ConditionSpec("PLAYER_ENTER", false, "", "", 1, 0, false));
                draftTriggerKey = fk;
                draftDirty = true;
                subTab = 0;
                reset();
            }));
        if (kind == 0) {
            boolean hasEntry = findZone("ENTRY." + id) != null;
            cells.add(choice(hasEntry ? "Открыть вход ворот ENTRY." + id : "+ Создать вход ворот ENTRY." + id,
                "Область перед воротами для автозакрытия", hasEntry ? BLUE : GOLD, () -> {
                    if (hasEntry) goConfigure(1, id, 0);
                    else { kind = 1; go(1); }
                }));
        }
        // Show all triggers currently targeting this zone!
        for (TriggerSpec inc : incomingTriggers(fk)) {
            ParsedZone iz = findZone(inc.areaKey);
            if (iz != null) {
                cells.add(choice("← Управляется: " + iz.title() + " (" + inc.conditions.size() + " усл.)",
                    "Кликни чтобы открыть логику этого триггера", PURPLE, () -> goConfigure(iz.kindIdx(), iz.name(), 0)));
            }
        }
        grid(cells, 2);
    }

    // ===== PAGE 3: GLOBAL LOGIC, FLAGS & VALIDATION =====

    private void pageLogicHub() {
        long errCnt = logic().issues.stream().filter(i -> "ERROR".equals(i.severity)).count();
        tabs(new String[]{
            "Все триггеры (" + zonesByKind("trigger").size() + ")",
            "Флаги данжа (" + logic().flags.size() + ")",
            "Проверка (" + logic().issues.size() + (errCnt > 0 ? " · !" + errCnt : "") + ")"
        }, subTab, this::switchSubTab);

        if (subTab == 0) {
            String[] lfLabels = {"Все триггеры", "Свободные (не подключены)", "Активные / Сработавшие", "С ошибками"};
            List<DropOption> lfOpts = new ArrayList<>();
            for (int i = 0; i < lfLabels.length; i++) {
                int idx = i;
                lfOpts.add(DropOption.item(lfLabels[i], logicFilter == i, () -> { logicFilter = idx; scroll = 0; }));
            }
            dropdownBtn(x, caret, 220, 18, "Показать: " + lfLabels[logicFilter], "Фильтр списка триггеров", PURPLE, lfOpts);
            btn(x + 226, caret, 150, 18, "+ Новый триггер", "Создать область триггера (A/B)", GREEN, () -> {
                kind = 8; id = autoGenerateName(8); go(1);
            });
            btn(x + wide - 170, caret, 170, 18, "↺ Сбросить всю логику", "Сбросить все срабатывания, таймеры и флаги", RED,
                () -> ask("Сбросить все триггеры, последовательности и флаги к начальным?", DungeonLogicClient::resetAll));
            caret += 23;

            List<Choice> cells = new ArrayList<>();
            for (ParsedZone t : zonesByKind("trigger")) {
                String fk = t.fullKey();
                TriggerSpec ts = getTrigger(fk);
                RuntimeTriggerState rt = getRuntime(fk);
                boolean free = ts == null || ts.isStandalone();
                boolean active = rt != null && (rt.activeNow || rt.firedCount > 0);
                boolean err = hasIssue(fk, "ERROR");
                if (logicFilter == 1 && !free) continue;
                if (logicFilter == 2 && !active) continue;
                if (logicFilter == 3 && !err) continue;

                String desc = free ? "[Свободный]"
                    : ("[" + DungeonLogicModel.labelOf(LOGIC_OPS, LOGIC_OP_LABELS, ts.logicOp).split(" ")[0]
                        + " · " + ts.conditions.size() + "→" + ts.actions.size()
                        + (ts.targetAreaKey.isEmpty() ? "" : " · " + ts.targetAreaKey) + "]");
                int col = err ? RED : free ? GOLD : active ? GREEN : PURPLE;
                cells.add(choice(t.name() + "  " + desc,
                    (ts != null && !ts.label.isEmpty() ? ts.label + " · " : "") + "Статус: " + (rt == null ? "Ожидание" : runtimeLabel(rt.status)),
                    col, () -> goConfigure(8, t.name(), 0)));
            }
            if (cells.isEmpty()) info("Нет триггеров под выбранный фильтр.", DIM);
            grid(cells, wide >= 460 ? 2 : 1);
        } else if (subTab == 1) {
            info("Флаги данжа — общие переменные/счётчики для сложных головоломок (например: levers_pulled = 3, boss_key = 1).", DIM);
            int bw = (wide - 8) / 3;
            btn(x, caret, bw, 19, "+ Задать флаг (сессия)", "Задать флаг из поля сверху (имя=число)", GREEN, () -> applyFlagDraft(false));
            btn(x + bw + 4, caret, bw, 19, "+ Флаг по умолчанию", "Сохранить начальное значение флага в конфиг", BLUE, () -> applyFlagDraft(true));
            btn(x + (bw + 4) * 2, caret, wide - (bw + 4) * 2, 19, "↺ Сбросить к умолч.", "Вернуть все флаги к начальным значениям", GOLD,
                () -> ask("Сбросить текущие значения всех флагов?", DungeonLogicClient::resetAll));
            caret += 24;

            Set<String> names = new TreeSet<>(logic().flags.keySet());
            names.addAll(logic().defaultFlags.keySet());
            if (names.isEmpty()) {
                info("Флагов пока нет. Введи сверху например «seals_lit=0» и нажми «+ Флаг по умолчанию».", DIM);
                return;
            }
            List<String> list = new ArrayList<>(names);
            int rowH = 22, vis = compactBody ? list.size() : Math.max(1, (bottom - caret) / rowH);
            if (!compactBody) {
                limit = Math.max(0,list.size()-vis);
                scroll = Math.clamp(scroll,0,limit);
            } else compactEnd=Math.max(compactEnd,caret+list.size()*rowH);
            int start=compactBody?0:scroll;
            for (int i = start; i < Math.min(list.size(), start + vis); i++) {
                String fn = list.get(i);
                int val = logic().flags.getOrDefault(fn, 0);
                boolean isDef = logic().defaultFlags.containsKey(fn);
                int ry = caret + (i - start) * rowH;
                int mw = wide - 148 - (limit > 0 ? 7 : 0);
                btn(x, ry, mw, 19, fn + "  =  " + val + (isDef ? "  [умолч. " + logic().defaultFlags.get(fn) + "]" : ""),
                    "Логический флаг данжа", isDef ? BLUE : WHITE, null);
                int bx = x + mw + 4;
                btn(bx, ry, 28, 19, "−1", "Уменьшить на 1", WHITE, () -> DungeonLogicClient.setFlag(fn, val - 1, false));
                btn(bx + 32, ry, 28, 19, "+1", "Увеличить на 1", GREEN, () -> DungeonLogicClient.setFlag(fn, val + 1, false));
                btn(bx + 64, ry, 34, 19, "=0", "Обнулить", GOLD, () -> DungeonLogicClient.setFlag(fn, 0, false));
                btn(bx + 102, ry, 38, 19, "×", "Удалить флаг", RED, () -> DungeonLogicClient.deleteFlag(fn));
            }
        } else {
            if (logic().issues.isEmpty()) {
                info("✓ Ошибок и предупреждений в логике данжа не найдено!", GREEN);
                return;
            }
            List<Choice> cells = new ArrayList<>();
            for (ValidationIssue iss : logic().issues) {
                int col = "ERROR".equals(iss.severity) ? RED : "WARN".equals(iss.severity) ? GOLD : BLUE;
                ParsedZone pz = findZone(iss.areaKey);
                cells.add(choice("[" + iss.severity + "] " + iss.areaKey + " · " + iss.message,
                    pz != null ? "Кликни чтобы открыть и исправить " + iss.areaKey : iss.message,
                    col, pz != null ? () -> goConfigure(pz.kindIdx(), pz.name(), 0) : null));
            }
            grid(cells, 1);
        }
    }

    private void applyFlagDraft(boolean persistDefault) {
        String raw = flagDraft.trim();
        if (raw.isEmpty()) { showToast(false, "Введи имя флага сверху (например: seals=0)."); return; }
        String name = raw;
        int val = 0;
        int eq = raw.indexOf('=');
        if (eq > 0) {
            name = raw.substring(0, eq).trim();
            try { val = Integer.parseInt(raw.substring(eq + 1).trim()); } catch (NumberFormatException ignored) {}
        }
        DungeonLogicClient.setFlag(name, val, persistDefault);
        flagDraft = "";
        if (input != null) input.setValue("");
    }

    // ===== PAGE 4: INTERACTIVE 2D BLUEPRINT WITH FOCUS DROPDOWN & LOGIC WIRING LINES =====

    private void pagePlan() {
        var player = minecraft.player;
        var pPos = player == null ? first() : player.blockPosition();
        if (pPos == null && frame.boxes().isEmpty()) {
            info("Нет зон и нет позиции игрока для отображения 2D-плана.", DIM);
            return;
        }

        // Top Toolbar: Focus Dropdown + Zoom + Wiring toggle + Quick Configure
        int bw = (wide - 20) / 6;
        List<DropOption> focusOpts = new ArrayList<>();
        for (int i = 0; i < MAP_FOCUS_LABELS.length; i++) {
            int idx = i;
            focusOpts.add(DropOption.item(MAP_FOCUS_LABELS[i], mapFocus == i, () -> { mapFocus = idx; zoom = 1.0; }));
        }
        dropdownBtn(x, caret, bw + 34, 18, "Фокус: " + MAP_FOCUS_LABELS[mapFocus], "Автомасштаб по всем зонам, игроку или выбранной зоне", BLUE, focusOpts);
        int x1 = x + bw + 38;
        btn(x1, caret, 24, 18, "−", "Отдалить", WHITE, () -> zoom = Math.max(0.5, zoom / 1.4));
        btn(x1 + 28, caret, 54, 18, String.format(Locale.ROOT, "%.0f%%", zoom * 100), "Сбросить масштаб 100%", GOLD, () -> zoom = 1.0);
        btn(x1 + 86, caret, 24, 18, "+", "Приблизить", WHITE, () -> zoom = Math.min(6.0, zoom * 1.4));
        toggleChip(x1 + 114, caret, 126, 18, "Линии связей", "Показать связи Триггер → Ворота/Комната", showWiringOnMap, () -> showWiringOnMap = !showWiringOnMap);
        btn(x + wide - 114, caret, 114, 18, exists() ? "Настроить ⚙" : "К разметке",
            exists() ? "Настроить выбранную зону " + id : "Создать область", exists() ? PURPLE : GREEN,
            () -> { if (exists()) goConfigure(kind, id, 0); else go(1); });
        caret += 22;

        // Build list of boxes matching zones + optional A-B draft
        List<EditorFrame.Box> boxes = new ArrayList<>(frame.boxes());
        boolean hasSelBox = both();
        if (hasSelBox) {
            boxes.add(new EditorFrame.Box(dimension,
                Math.min(first().getX(), second().getX()), 0, Math.min(first().getZ(), second().getZ()),
                Math.max(first().getX(), second().getX()), 0, Math.max(first().getZ(), second().getZ()), GREEN));
        }

        // Compute smart viewport bounds based on mapFocus (FIXES the 2000-block speck bug!)
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        if (mapFocus == 1 && pPos != null) {
            minX = pPos.getX() - 40; maxX = pPos.getX() + 40;
            minZ = pPos.getZ() - 40; maxZ = pPos.getZ() + 40;
        } else if (mapFocus == 2 && exists() && getCenter(key()) != null) {
            int[] c = parseCenter(getCenter(key()));
            minX = c[0] - 48; maxX = c[0] + 48; minZ = c[2] - 48; maxZ = c[2] + 48;
        } else {
            for (var box : boxes) {
                minX = Math.min(minX, box.minX()); minZ = Math.min(minZ, box.minZ());
                maxX = Math.max(maxX, box.maxX()); maxZ = Math.max(maxZ, box.maxZ());
            }
            if (minX == Integer.MAX_VALUE && pPos != null) {
                minX = pPos.getX() - 24; maxX = pPos.getX() + 24;
                minZ = pPos.getZ() - 24; maxZ = pPos.getZ() + 24;
            }
        }
        // Pad by 10% for breathing room
        int padX = Math.max(6, (maxX - minX) / 10);
        int padZ = Math.max(6, (maxZ - minZ) / 10);
        minX -= padX; maxX += padX; minZ -= padZ; maxZ += padZ;

        double spanX = Math.max(12.0, (maxX - minX + 1) / zoom);
        double spanZ = Math.max(12.0, (maxZ - minZ + 1) / zoom);
        double cxWorld = (minX + maxX) * 0.5;
        double czWorld = (minZ + maxZ) * 0.5;
        double viewMinX = cxWorld - spanX * 0.5, viewMinZ = czWorld - spanZ * 0.5;

        int mapH = compactBody ? Math.max(70,Math.min(130,compactBottom-compactTop-12)) : Math.max(130, bottom - caret - 20);
        double scale = Math.min((wide - 16.0) / spanX, (mapH - 16.0) / spanZ);
        int ox = x + (wide - (int) (spanX * scale)) / 2;
        int oz = caret + (mapH - (int) (spanZ * scale)) / 2;

        area(x, caret, wide, mapH, RAIL);
        g.outline(x, caret, wide, mapH, LINE);
        for (int gx = x + 12; gx < x + wide - 4; gx += 18)
            for (int gz = caret + 12; gz < caret + mapH - 4; gz += 18) area(gx, gz, 1, 1, 0xff1e2a34);

        // Draw boxes and allow clicking to select matching zone
        int hoverIdx = -1;
        for (int bi = 0; bi < boxes.size(); bi++) {
            var box = boxes.get(bi);
            int a = ox + (int) ((box.minX() - viewMinX) * scale);
            int b = oz + (int) ((box.minZ() - viewMinZ) * scale);
            int dx = Math.max(4, (int) ((box.maxX() - box.minX() + 1) * scale));
            int dz = Math.max(4, (int) ((box.maxZ() - box.minZ() + 1) * scale));
            int ca = Math.max(x + 2, a), cb = Math.max(caret + 2, b);
            int cr = Math.min(x + wide - 2, a + dx), cd = Math.min(caret + mapH - 2, b + dz);
            if (cr <= ca || cd <= cb) continue;
            boolean over = !hasOpenDropdown() && g.mouseX() >= ca && g.mouseX() < cr && g.mouseY() >= cb && g.mouseY() < cd;
            if (over) hoverIdx = bi;
            int col = box.color();
            area(ca, cb, cr - ca, cd - cb, (over ? 0x5c000000 : 0x2c000000) | (col & 0xffffff));
            g.outline(ca, cb, cr - ca, cd - cb, over ? WHITE : col);

            // Match center against logic().areaCenters so clicking a box selects that exact zone!
            final int bCx = (box.minX() + box.maxX()) / 2, bCz = (box.minZ() + box.maxZ()) / 2;
            ParsedZone matched = matchZoneAtXZ(bCx, bCz);
            if (matched != null) {
                if (cr - ca >= 36 && cd - cb >= 14) {
                    text(matched.name(), ca + 3, cb + 3, cr - ca - 6, matched.kindIdx() == 8 ? PURPLE : WHITE);
                }
                registerHit(ca, cb, cr - ca, cd - cb, () -> {
                    boolean already = matched.kindIdx() == kind && matched.name().equals(id);
                    if (already) goConfigure(matched.kindIdx(), matched.name(), 0);
                    else { kind = matched.kindIdx(); id = matched.name(); loadDraftForCurrentZone(false); }
                });
            }
        }

        // Draw live Logic Wiring Lines (Trigger -> Target Gate/Room/Trigger) on top of 2D blueprint!
        if (showWiringOnMap) {
            for (TriggerSpec ts : logic().triggers.values()) {
                String srcCenterStr = logic().areaCenters.get(ts.areaKey);
                if (srcCenterStr == null) continue;
                int[] sc = parseCenter(srcCenterStr);
                int sx = Math.clamp(ox + (int) ((sc[0] - viewMinX + 0.5) * scale), x + 3, x + wide - 4);
                int sz = Math.clamp(oz + (int) ((sc[2] - viewMinZ + 0.5) * scale), caret + 3, caret + mapH - 4);

                Set<String> targets = new LinkedHashSet<>();
                if (!ts.targetAreaKey.isEmpty()) targets.add(ts.targetAreaKey);
                for (ActionSpec act : ts.actions) if (act.targetKey.contains(".")) targets.add(act.targetKey);
                for (String tk : targets) {
                    String dstStr = logic().areaCenters.get(tk.toUpperCase(Locale.ROOT));
                    if (dstStr == null) continue;
                    int[] dc = parseCenter(dstStr);
                    int tx = Math.clamp(ox + (int) ((dc[0] - viewMinX + 0.5) * scale), x + 3, x + wide - 4);
                    int tz = Math.clamp(oz + (int) ((dc[2] - viewMinZ + 0.5) * scale), caret + 3, caret + mapH - 4);
                    int lineCol = ts.areaKey.equalsIgnoreCase(key()) ? GREEN : PURPLE;
                    drawLine(sx, sz, tx, tz, lineCol, true);
                    area(sx - 2, sz - 2, 5, 5, PURPLE);
                    area(tx - 2, tz - 2, 5, 5, GOLD);
                }
            }
        }

        // Player dot + North arrow
        if (pPos != null) {
            int px = ox + (int) ((pPos.getX() - viewMinX + 0.5) * scale);
            int pz = oz + (int) ((pPos.getZ() - viewMinZ + 0.5) * scale);
            if (px >= x + 3 && px <= x + wide - 5 && pz >= caret + 3 && pz <= caret + mapH - 5) {
                area(px - 2, pz - 2, 5, 5, WHITE);
                g.outline(px - 3, pz - 3, 7, 7, GREEN);
            } else {
                text("Ты: " + pPos.getX() + ", " + pPos.getZ() + " (вне вида)", x + wide - 175, caret + 5, 170, DIM);
            }
        }
        text("С ↑", x + 6, caret + 5, 28, GOLD);
        if (hoverIdx >= 0) {
            var hb = boxes.get(hoverIdx);
            boolean isSel = hasSelBox && hoverIdx == boxes.size() - 1;
            ParsedZone mz = isSel ? null : matchZoneAtXZ((hb.minX() + hb.maxX()) / 2, (hb.minZ() + hb.maxZ()) / 2);
            String desc = (isSel ? "Текущее выделение A–B" : mz != null ? mz.title() + " (клик: выбрать, 2й клик: настроить)" : "Зона #" + (hoverIdx + 1))
                + " · X " + hb.minX() + ".." + hb.maxX() + "  Z " + hb.minZ() + ".." + hb.maxZ()
                + " (" + (hb.maxX() - hb.minX() + 1) + "×" + (hb.maxZ() - hb.minZ() + 1) + ")";
            setHoverTip(desc);
        }

        caret += mapH + 5;
        text("Фиол. линии — связи триггеров  ·  Клик по области = выбор, повторный клик = Настройка ⚙", x + 1, caret + 2, wide - 2, DIM);
    }

    private ParsedZone matchZoneAtXZ(int cx, int cz) {
        ParsedZone best = null;
        int bestDist = 8;
        for (var entry : logic().areaCenters.entrySet()) {
            int[] c = parseCenter(entry.getValue());
            int d = Math.abs(c[0] - cx) + Math.abs(c[2] - cz);
            if (d < bestDist) {
                ParsedZone pz = findZone(entry.getKey());
                if (pz != null) { best = pz; bestDist = d; }
            }
        }
        return best;
    }

    private static int[] parseCenter(String csv) {
        try {
            String[] p = csv.split(",");
            return new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())};
        } catch (Throwable t) {
            return new int[]{0, 64, 0};
        }
    }

    // ===== PAGE 5: GATES & CORE =====

    private void pageGatesAndCore() {
        tabs(new String[]{"Ворота и входы", "Ядро допуска и ивент"}, gateCoreSub, i -> {
            if (gateCoreSub != i) { pushHistory(); gateCoreSub = i; reset(); }
        });
        if (gateCoreSub == 0) {
            List<ParsedZone> gates = zonesByKind("gate");
            Set<String> entries = new HashSet<>();
            for (ParsedZone z : zonesByKind("entry")) entries.add(z.name());
            sectionHeader("Ворота и связанные входы", "Ворот: " + gates.size() + " · Входов: " + entries.size(), GOLD);
            renderSelectedActionBar();

            List<Choice> cells = new ArrayList<>();
            cells.add(choice("+ Новые ворота", "Перейти к разметке нового проёма ворот", GREEN, () -> { kind = 0; id = autoGenerateName(0); go(1); }));
            cells.add(choice("3D-мастер дверей (Studio)", "Анимации, формы решётки, материалы и звуки (/dunencounter studio)", BLUE, () -> { onClose(); command("dunencounter studio"); }));

            String q = filter.trim().toLowerCase(Locale.ROOT);
            for (ParsedZone gate : gates) {
                if (!q.isEmpty() && !gate.name().toLowerCase(Locale.ROOT).contains(q)) continue;
                boolean paired = entries.contains(gate.name());
                int trigCnt = incomingTriggers(gate.fullKey()).size();
                String st = (gate.active() ? "ЗАКР" : "ОТКР") + (paired ? " · вход ✓" : " · нет входа!") + (trigCnt > 0 ? " · ←" + trigCnt + " триг." : "");
                cells.add(choice(
                    gate.name() + "  [" + st + "]",
                    "Клик: выбрать · Нажми «Настроить ⚙» чтобы привязать триггеры",
                    !paired ? RED : gate.active() ? GOLD : GREEN,
                    () -> { kind = 0; id = gate.name(); loadDraftForCurrentZone(false); }
                ));
                if (!paired) {
                    cells.add(choice("+ Вход ENTRY." + gate.name(), "Разметить область входа перед воротами", BLUE, () -> { kind = 1; id = gate.name(); go(1); }));
                }
            }
            if (gates.isEmpty()) info("В этом мире пока нет сохранённых ворот.", DIM);
            grid(cells, wide >= 460 ? 2 : 1);
        } else {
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
            cells.add(choice("Проверить арену / преграды", "Диагностика восстановления арены", BLUE, () -> AdminHubClient.sendAction("ev_cmd", "", "status", "")));
            cells.add(choice("Мой маршрут (/cmroute)", "Показать текущий шаг маршрута и следующий зал", WHITE, () -> { onClose(); command("cmroute"); }));
            cells.add(choice("Волны и босс (/cmhub event)", "Перейти к управлению волнами и боссом", GOLD, () -> command("cmhub event")));
            cells.add(choice("3D-мастерская маршрутов", "Открыть /dunencounter studio (3D-двери, полигоны, мобы, лут)", BLUE, () -> { onClose(); command("dunencounter studio"); }));
            cells.add(choice("Удалить ядро", "Остановить попытку и удалить ядро (взносы сбросятся)", RED,
                () -> ask("Остановить попытку и удалить ядро? Взносы сбросятся.", () -> AdminHubClient.sendAction("ev_cmd", "", "core delete", ""))));
            cells.add(choice("← Админ-панель (/admin)", "Вернуться в общую админку сервера", WHITE, () -> command("cmhub")));
            grid(cells, 2);
        }
    }

    private static String formatTicks(int ticks) {
        if (ticks <= 0) return "0 с";
        if (ticks % 20 == 0) return (ticks / 20) + " с";
        return String.format(Locale.ROOT, "%.1f с", ticks / 20.0);
    }

    @Override protected void btn(int a, int b, int width, int height, String label, String tip, int color, Runnable run) {
        if (compactBody) {
            compactEnd = Math.max(compactEnd, b + height);
            // Do not register an invisible or partially clipped hit box.
            if (b < compactTop || b + height > compactBottom || a < x || a >= x + wide) return;
            width = Math.min(width, x + wide - a);
            if (width <= 0) return;
        }
        super.btn(a,b,width,height,label,tip,color,run);
    }

    @Override protected void registerHit(int a,int b,int width,int height,Runnable run) {
        if (compactBody) {
            int right=Math.min(a+width,x+wide), low=Math.min(b+height,compactBottom);
            a=Math.max(a,x);b=Math.max(b,compactTop);
            width=right-a;height=low-b;
            if(width<=0||height<=0)return;
        }
        super.registerHit(a,b,width,height,run);
    }

    @Override protected void grid(List<Choice> list,int columns) {
        if (!compactBody) { super.grid(list,columns); return; }
        int cell = (wide + 4) / columns;
        int rows = (list.size() + columns - 1) / columns;
        compactEnd = Math.max(compactEnd, caret + rows * 22);
        for (int i=0;i<list.size();i++) {
            Choice c=list.get(i);
            btn(x+cell*(i%columns),caret+22*(i/columns),cell-4,19,c.label(),c.tip(),c.color(),c.action());
        }
    }

    private void compactPage() {
        compactTop=caret;
        compactBottom=Math.max(compactTop+1,bottom);
        int viewport=compactBottom-compactTop;
        int offset=scroll*COMPACT_STEP;
        caret-=offset;
        compactEnd=caret;
        compactBody=true;
        g.enableScissor(x,compactTop,x+wide,compactBottom);
        try {
            renderPage();
        } finally {
            g.disableScissor();
            compactBody=false;
        }
        int contentHeight=Math.max(0,Math.max(caret,compactEnd)-compactTop+offset);
        limit=Math.max(0,(contentHeight-viewport+COMPACT_STEP-1)/COMPACT_STEP);
        scroll=Math.clamp(scroll,0,limit);
        if (limit>0) {
            int h=Math.max(8,viewport*viewport/Math.max(viewport,contentHeight));
            area(x+wide-3,compactTop,3,viewport,LINE);
            area(x+wide-3,compactTop+(viewport-h)*scroll/limit,3,h,GREEN);
        }
        caret=compactBottom;
    }

    @Override protected void content() {
        String backTip = backStack.isEmpty() ? "" : backStack.peekLast().label();
        String fwdTip = fwdStack.isEmpty() ? "" : fwdStack.peekLast().label();
        navBar(!backStack.isEmpty(), backTip, () -> stepHistory(true),
            !fwdStack.isEmpty(), fwdTip, () -> stepHistory(false),
            "Перейти", quickJumpOptions(),
            () -> { DungeonLogicClient.requestSync(); command("cmdungeon editor"); });

        if (height < 350 || wide < 480) compactPage();
        else renderPage();
    }

    private void renderPage() {
        switch (page) {
            case 0 -> pageZones();
            case 1 -> pageMarkup();
            case 2 -> pageConfigure();
            case 3 -> pageLogicHub();
            case 4 -> pagePlan();
            case 5 -> pageGatesAndCore();
            default -> pageZones();
        }
    }
}
