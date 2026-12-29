package me.copimine.client.admin;

import java.util.*;
import me.copimine.fabric.admin.AdminHubWire;
import me.copimine.fabric.admin.AdminPrankEngine;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.narcotics.NarcoticsModule;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public final class AdminHubScreen extends WorkshopScreen {
    static final String[] TITLES = {"Обзор", "Игроки", "Мир", "Разлом", "Варка", "Модерация", "Модули", "Сервер"};
    static final Item[] ICONS = {Items.COMPASS, Items.PLAYER_HEAD, Items.GRASS_BLOCK, Items.END_CRYSTAL,
        Items.CAULDRON, Items.SHIELD, Items.COMMAND_BLOCK, Items.BLAZE_ROD};
    private static final String[] PLAYER_TABS = {"Помощь", "Предметы", "Вещества", "Приколы", "Режимы", "Санкции"};
    private AdminHubWire.SyncFrame data;
    private int tab, group, ticks;
    private String selected = "", appealCode = "", query = "", value = "", reason = "", nonce = "", dimension = "";
    private boolean handMode = true, drugApplyMode = false;
    private long expires;
    private final List<Choice> cells = new ArrayList<>();
    private record View(int tab,int group,String selected,String appeal,String query,String value,String reason,int scroll,boolean hand,boolean effect) {}
    private final Deque<View> back=new ArrayDeque<>(),forward=new ArrayDeque<>();
    private final Map<Integer,View> lastTab=new HashMap<>();
    private final Map<String,View> lastPanel=new HashMap<>();
    private View snapshot(){return new View(tab,group,selected,appealCode,query,value,reason,scroll,handMode,drugApplyMode);}
    private String panelKey(int t,int g,String sel){return t+":"+g+":"+sel;}
    private void saveView(){View old=snapshot();lastTab.put(tab,old);lastPanel.put(panelKey(tab,group,selected),old);}
    private void push(Deque<View> d,View v){d.addLast(v);while(d.size()>40)d.removeFirst();}
    private void beginNavigation(){saveView();push(back,snapshot());forward.clear();}
    private void restore(View v){tab=v.tab();group=v.group();selected=v.selected();appealCode=v.appeal();query=v.query();value=v.value();reason=v.reason();handMode=v.hand();drugApplyMode=v.effect();
        if(tab==1&&!selected.isEmpty()&&player()==null){selected="";group=0;reason="";value="";}
        reset();scroll=v.scroll();}
    private void stepHistory(boolean backwards){Deque<View> src=backwards?back:forward,dst=backwards?forward:back;if(src.isEmpty())return;saveView();push(dst,snapshot());restore(src.removeLast());}
    private void toList(){beginNavigation();selected="";group=0;value=reason=appealCode="";reset();}
    private void selectPlayer(String uuid){beginNavigation();selected=uuid;group=0;value=reason=appealCode="";View remembered=lastPanel.get(panelKey(tab,group,selected));if(remembered!=null)restore(remembered);else reset();}
    @Override protected void init(){int keep=scroll;super.init();w=Math.min(width-10,920);h=Math.min(height-10,520);left=(width-w)/2;top=(height-h)/2;x=left+(w>=480?110:39);wide=left+w-9-x;y=top+36;bottom=top+h-25;reset();scroll=keep;}


    public AdminHubScreen(AdminHubWire.SyncFrame frame) {
        super("Управление CopiMine");
        data = frame;
        tab = Math.clamp(frame.openTab(), 0, 7);
    }

    public void applySync(AdminHubWire.SyncFrame next) {
        data = next;
        if (next.openTab() >= 0 && next.openTab()!=tab) { open(next.openTab()); return; }
        if (!selected.isEmpty() && player() == null) {
            selected = "";
            reason = "";
            group = 0;
            reset();
            showToast(false, "Игрок вышел. Действие отменено.");
        }
    }

    @Override public void tick() {
        super.tick();
        if (++ticks % 20 == 0) AdminHubClient.requestRefresh(tab);
    }

    private void open(int id) { int next=Math.clamp(id,0,7);if(next==tab)return;beginNavigation();View old=lastTab.get(next);if(old!=null){restore(old);return;}tab=next;group=0;selected="";appealCode="";value=reason="";reset(); }
    private void section(int id) { if(group==id)return;beginNavigation();group=id;appealCode="";value=reason="";View old=lastPanel.get(panelKey(tab,group,selected));if(old!=null)restore(old);else reset(); }
    @Override protected void navigate(int delta) { for (int i = 0; i < 8; i++) if (ORDER[i] == tab) { open(ORDER[Math.floorMod(i + delta, 8)]); return; } }
    private static final int[] ORDER = {0, 1, 7, 2, 5, 3, 4, 6};
    @Override protected void menu() { for (int i = 0; i < 8; i++) { int id = ORDER[i]; nav(i, 8, ICONS[id], TITLES[id], tab == id, () -> open(id)); } }

    private AdminHubWire.PlayerRow player() {
        for (var p : data.players()) if (p.uuid().equals(selected)) return p;
        return null;
    }

    @Override protected String heading() { return player() == null ? TITLES[tab] : "Игроки / " + player().name() + " / " + PLAYER_TABS[Math.clamp(group,0,5)]; }

    @Override protected String caption() {
        return switch (tab) {
            case 1 -> player() == null
                ? "Выбери игрока · шесть разделов действий · " + data.onlineCount() + " онлайн"
                : (int) player().hp() + "/" + (int) player().maxHp() + " HP · еда " + player().food() + " · " + player().ping() + " мс · " + mode(player().mode());
            case 2 -> "Настройки мира действуют для всего сервера";
            case 3 -> phase() + "   ·   " + (data.bossMaxHp() > 0 ? "Босс " + (int) data.bossHp() + " / " + (int) data.bossMaxHp() : "Волна " + data.eventWave());
            case 4 -> "Собрано установок · " + data.activeStills();
            case 5 -> "Баны " + data.bannedCount() + "    Заявки " + data.appeals().size();
            case 6 -> "Серверные инструменты и журнал действий";
            case 7 -> "Сервер работает " + data.uptimeSec() / 3600 + " ч " + data.uptimeSec() / 60 % 60 + " мин    ·    " + data.onlineCount() + " онлайн";
            default -> "Игроки " + data.onlineCount() + " / " + data.maxPlayers() + "    Администраторы " + data.adminCount();
        };
    }

    private String phase() {
        return switch (data.eventPhase()) {
            case "RECOVERY_REQUIRED" -> "Пауза · нужно восстановление";
            case "COLLECTING" -> "Сбор осколков";
            case "READY_FOR_PLAYERS" -> "Ожидание на печатях";
            case "BOSS_ACTIVE" -> "Бой с боссом";
            case "IDLE", "UNCONFIGURED" -> "Ожидание запуска";
            default -> data.eventPhase().replace("INTERMISSION_", "Печати · ").replace("WAVE_", "Волна ").replace('_', ' ');
        };
    }

    @Override protected void controls() {
        if (tab == 0) field("Объявление для всех игроков", value, 150, s -> value = s);
        if (tab == 1 && selected.isEmpty()) field("Поиск по нику", query, 32, s -> query = s);
        if (tab == 1 && !selected.isEmpty()) {
            if (group == 0) field("Текст личного сообщения", reason, 140, s -> reason = s);
            else if (group == 1) field("Поиск предмета или название для выдачи в руку", value, 64, s -> value = s);
            else if (group == 2) field("Поиск по названию вещества", value, 48, s -> value = s);
            else if (group == 3) field("Поиск прикола (всего 31)", value, 32, s -> value = s);
            else if (group == 5) field("Причина предупреждения или санкции", reason, 140, s -> reason = s);
        }
        if (tab == 7 && group == 1) field("Радиус границы · 1000–100000", value, 8, s -> value = s);
        if (tab == 5 && group == 0) field("Ник или UUID для снятия бана", value, 40, s -> value = s);
        if (tab == 5 && group == 1) field("Объявление для всех игроков", value, 150, s -> value = s);
        if (tab == 5 && group == 2 && !appealCode.isEmpty()) field("Комментарий к решению по обращению", reason, 140, s -> reason = s);
        if (tab == 7 && group == 0) field("Поиск по списку или ник для добавления", value, 16, s -> value = s);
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
        item(label, confirm ? GOLD : WHITE, () -> {
            Runnable run = () -> send(code, "", arg, "");
            if (confirm) ask(label + "? " + arg, run);
            else run.run();
        });
    }

    private void ev(String label, String cmd, boolean confirm) { action(label, "ev_cmd", cmd, confirm); }

    private void target(String label, String code, String a, String b, boolean dangerous) {
        target(label, label, code, a, b, dangerous ? RED : WHITE, dangerous);
    }

    private void target(String label, String tip, String code, String a, String b, int color, boolean dangerous) {
        var p = player();
        String ref = p.name() + "#" + p.uuid();
        boolean required = Set.of("pm", "warn", "kick", "ban", "tempban").contains(code);
        item(label, tip, color, () -> {
            if (required && a.isBlank()) {
                showToast(false, code.equals("pm") ? "Введи сообщение сверху." : "Укажи причину сверху.");
                return;
            }
            Runnable run = () -> send(code, ref, a, b);
            if (dangerous) ask(label + " · " + p.name() + "? " + (required ? a : ""), run);
            else run.run();
        });
    }

    private void me(String label, String code) { target(label, code, "", "", false); }

    private void playerSubTabs() {
        // 1 crisp row on wide panels (854/1366), 2 clean 3-tab rows on compact panels (320..512) so zero labels truncate
        if (wide >= 440) {
            String[] all = {"Помощь", "Предметы", "Вещества", "Приколы", "Режимы", "Санкции", "← Список"};
            tabs(all, group, i -> {
                if (i == 6) toList();
                else { section(i); }
            });
        } else {
            tabs(new String[]{"Помощь", "Предметы", "Вещества"}, group < 3 ? group : -1, i -> { section(i); });
            tabs(new String[]{"Приколы", "Режимы", "Санкции", "Список"}, group >= 3 ? group - 3 : -1, i -> {
                if (i == 3) toList();
                else { section(i + 3); }
            });
        }
    }

    private void players() {
        var p = player();
        if (p == null) {
            for (var row : data.players()) {
                if (!row.name().toLowerCase(Locale.ROOT).contains(query.strip().toLowerCase(Locale.ROOT))) continue;
                var state = !row.authOk() ? "вход" : row.frozen() ? "заморожен" : row.muted() ? "мут" : row.supreme() ? "владелец" : row.op() ? "админ" : row.ping() + " мс";
                cells.add(choice(row.name() + "   ·   " + state, row.name() + "   " + (int) row.hp() + " HP   " + row.dim(), row.authOk() ? WHITE : DIM, () -> {
                    selectPlayer(row.uuid());
                }));
            }
            if (cells.isEmpty()) info("Нет игроков по этому запросу.", DIM);
            grid(cells, wide > 390 ? 2 : 1);
            return;
        }
        playerSubTabs();
        String flags = (p.frozen() ? " · ЗАМОРОЖЕН" : "") + (p.muted() ? " · МУТ" : "") + (p.vanished() ? " · НЕВИДИМ" : "");
        info(p.dim().replace("minecraft:", "") + "  " + p.x() + " " + p.y() + " " + p.z() + "   ·   AC " + p.acVl() + flags, DIM);
        if (!p.authOk()) { info("Дождись подтверждения входа.", GOLD); return; }

        int cols = wide >= 420 ? 3 : 2;
        if (group == 0) {
            // ===== ПОМОЩЬ, ИНВЕНТАРЬ И ТЕЛЕПОРТ =====
            target("Инвентарь", "Открыть и редактировать инвентарь игрока", "open_inv", "", "", GREEN, false);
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
            target("Сообщение", "pm", reason, "", false);
            me("Сводка", "player_report");
            me("Этап данжа", "route_player");
            me("Дать подсказку", "route_hint");
        } else if (group == 1) {
            // ===== КАСТОМНЫЕ ПРЕДМЕТЫ В ЛАПКУ И НАБОРЫ =====
            String dest = handMode ? "hand" : "inv";
            item(handMode ? "Куда: В лапку" : "Куда: В инвентарь",
                "Переключить выдачу прямо в главную руку (текущий предмет сохранится в инвентаре) или в сумку",
                GREEN, () -> handMode = !handMode);
            String customName = value.strip();
            if (!customName.isEmpty()) {
                target("Меч «" + customName + "»", "Выдать именной незеритовый меч в руку", "give_named_item", "netherite_sword|" + dest, customName, GOLD, false);
                target("Тотем «" + customName + "»", "Выдать именной тотем в руку", "give_named_item", "totem_of_undying|" + dest, customName, GOLD, false);
                target("Печенька «" + customName + "»", "Выдать именную печеньку в руку", "give_named_item", "cookie|" + dest, customName, GOLD, false);
            }
            if (match("незерит комплект броня меч")) target("Набор: Незерит", "Незеритовая броня, меч в руку, кирка и щит", "give_kit", "netherite", "", GOLD, false);
            if (match("элитры фейерверк полет")) target("Набор: Элитры", "Элитры + 64 фейерверка", "give_kit", "elytra", "", GOLD, false);
            if (match("тотемы яблоки")) target("Набор: Тотемы ×3", "3 тотема и 8 золотых яблок", "give_kit", "totems", "", GOLD, false);
            if (match("еда морковь яблоки")) target("Набор: Еда", "64 золотых моркови + 16 яблок", "give_kit", "food", "", GOLD, false);
            if (match("инструменты алмазные кирка")) target("Набор: Инструменты", "Алмазная кирка, топор, лопата, факелы", "give_kit", "tools", "", GOLD, false);
            if (match("варка завод котел")) target("Набор: Варка", "Полный комплект для постройки завода варки", "give_kit", "brew", "", GOLD, false);
            if (match("заряд разлома ивент")) target("Заряд Разлома", "give_event_item", "charge", dest, false);
            if (match("печать разлома ивент")) target("Печать Разлома", "give_event_item", "seal", dest, false);
            if (match("записка разлома ивент")) target("Записка Разлома", "give_event_item", "note", dest, false);
            String[] bpNames = {"Чертёж · Основа", "Чертёж · Медь", "Чертёж · Корпус", "Чертёж · Цех"};
            for (int i = 0; i < 4; i++) {
                if (match(bpNames[i])) target(bpNames[i], "give_event_item", "blueprint_" + i, dest, false);
            }
            // All 43 native CopiMine custom artifacts sorted by Russian label!
            List<Artifacts.ArtifactItem> arts = new ArrayList<>(Artifacts.ITEMS.values());
            arts.sort(Comparator.comparing(Artifacts.ArtifactItem::label, String.CASE_INSENSITIVE_ORDER));
            for (var art : arts) {
                if (!match(art.label()) && !match(art.id())) continue;
                target(art.label(), "Артефакт (" + art.id() + ") → " + (handMode ? "в руку" : "в инвентарь"),
                    "give_artifact", art.id(), dest, WHITE, false);
            }
            if (cells.size() <= 1) info("По запросу ничего не найдено — очисти поиск или нажми именной предмет.", DIM);
        } else if (group == 2) {
            // ===== НАРКОТИКИ, ЭФФЕКТЫ ТРИПА И ДЕТОКС =====
            target("Сбросить эффект", "Снять активный трип, GLSL-шейдер, искажение голоса и эффекты", "trip_clear", "", "", GREEN, false);
            target("Полный детокс", "Снять трип, эффекты и полностью обнулить толерантность/ломку", "trip_detox", "", "", GREEN, false);
            target("Статус трипа", "Показать активный трип и стадию нагрузки", "trip_status", "", "", WHITE, false);
            item(drugApplyMode ? "Режим: эффект" : "Режим: предмет", "Переключить между выдачей существующего предмета и отдельным наложением эффекта", GOLD, () -> drugApplyMode = !drugApplyMode);
            target("Выдать всё", "По одному предмету всех существующих видов; если места нет, ничего не изменится", "trip_all", "", "inv", GREEN, true);
            var catalog = new ArrayList<>(NarcoticsModule.ITEMS.entrySet());
            catalog.sort(Comparator.comparing(e->NarcoticsModule.nameOf(e.getKey()),String.CASE_INSENSITIVE_ORDER));
            for (var entry : catalog) {
                String id = entry.getKey(); String name=NarcoticsModule.nameOf(id);
                if(!match(name)&&!match(id))continue;
                if(drugApplyMode) target("Эффект · "+name, "Наложить только этот эффект", "trip_give", id,"",GOLD,true);
                else target("Выдать · "+name,"Выдать один предмет в руку", "trip_item",id,"hand",WHITE,false);
            }
        } else if (group == 3) {
            // ===== 16 СЛОЖНЫХ ПРИКОЛОВ + 15 КЛАССИЧЕСКИХ СЦЕН =====
            target("Остановить все", "Мгновенно остановить все приколы и вернуть атрибуты игрока", "prank_stop", "", "", RED, false);
            for (var entry : AdminPrankEngine.PRANK_LABELS.entrySet()) {
                if (!match(entry.getValue()) && !match(entry.getKey())) continue;
                target(entry.getValue(), "Сложный безопасный прикол (без разрушений и урона)", "prank", entry.getKey(), "", GOLD, false);
            }
            for (int i = 0; i < AdminPrankEngine.CLASSIC_SCENE_NAMES.length; i++) {
                String label = AdminPrankEngine.CLASSIC_SCENE_NAMES[i];
                if (!match(label)) continue;
                target(label, "Классическая сцена розыгрыша", "prank", "scene_" + (i + 1), "", WHITE, false);
            }
        } else if (group == 4) {
            // ===== РЕЖИМЫ И ФИЗИКА ИГРОКА =====
            for (String s : new String[]{"survival", "creative", "adventure", "spectator"}) target(mode(s), "gamemode", s, "", true);
            target("Полёт вкл/выкл", "fly", "", "", false);
            target("Бессмертие (God)", "Переключить полную неуязвимость игрока", "godmode", "", "", GOLD, false);
            target(p.vanished() ? "Сделать видимым" : "Скрыть игрока", "vanish", "", "", false);
            target("Подсветка", "Переключить свечение сквозь стены", "glowing", "", "", WHITE, false);
            target("Ночное зрение", "Переключить ночное зрение", "night_vision", "", "", WHITE, false);
            target("Наблюдать за ним", "spectate", "", "", true);
            action("Вернуться назад", "return_visit", "", false);
            target("Рост 0.45×", "Уменьшить игрока", "scale", "0.45", "", WHITE, false);
            target("Рост 1×", "Стандартный рост", "scale", "1.0", "", WHITE, false);
            target("Рост 2×", "Увеличить игрока до титана", "scale", "2.0", "", WHITE, false);
            target("Скорость 0.5×", "Замедлить шаг", "speed", "0.05", "", WHITE, false);
            target("Скорость 1×", "Стандартная скорость", "speed", "0.10", "", WHITE, false);
            target("Скорость 2×", "Ускорить игрока в 2 раза", "speed", "0.20", "", WHITE, false);
            target("Гравитация: Луна", "Низкая лунная гравитация", "gravity", "0.02", "", WHITE, false);
            target("Гравитация: 1×", "Обычная гравитация", "gravity", "0.08", "", WHITE, false);
            target("Гравитация: Тяж.", "Тяжёлая гравитация", "gravity", "0.18", "", WHITE, false);
            target("Сбросить физику", "Вернуть рост, скорость, гравитацию и снять бессмертие", "reset_attrs", "", "", GREEN, false);
        } else {
            // ===== САНКЦИИ И АНТИЧИТ =====
            target(p.frozen() ? "Разморозить" : "Заморозить", "freeze", "", "", true);
            target(p.muted() ? "Снять мут" : "Ограничить чат", "mute", reason, "", true);
            target("Предупредить", "warn", reason, "", true);
            target("Кик", "kick", reason, "", true);
            for (String days : new String[]{"1", "7", "30"}) target("Бан · " + days + " дн.", "tempban", reason, days, true);
            target("Бан навсегда", "ban", reason, "", true);
            target("Сбросить AC", "ac_reset", "", "", true);
        }
        playerActionGrid(cols);
    }

    /** Keep every approved action discoverable without relying on a mouse wheel hint alone. */
    private void playerActionGrid(int cols) {
        final int originalBottom = bottom;
        int rowCount = Math.max(1, (bottom-caret)/22);
        int fullRows = (cells.size()+cols-1)/cols;
        if (fullRows>rowCount && originalBottom-caret>=44) {
            bottom=originalBottom-22;
            grid(cells,cols);
            bottom=originalBottom;
            int visible=Math.max(1,(originalBottom-22-caret)/22);
            int first=scroll*cols+1, last=Math.min(cells.size(),(scroll+visible)*cols);
            int by=originalBottom-20;
            btn(x,by,28,18,"‹","Предыдущий ряд",DIM,scroll>0?()->scroll=Math.max(0,scroll-visible):null);
            btn(x+wide-28,by,28,18,"›","Следующий ряд",GREEN,scroll<limit?()->scroll=Math.min(limit,scroll+visible):null);
            String page=first+"–"+last+" / "+cells.size()+" действий";
            text(page,x+32,by+5,Math.max(1,wide-64),WHITE);
        } else {
            grid(cells,cols);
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

    private void metric(int col, String title, String val, double fraction, int color) {
        int stride = (wide + 4) / 3, a = x + stride * col;
        area(a, caret, stride - 4, 33, RAIL);
        text(title, a + 5, caret + 4, stride - 13, DIM);
        text(val, a + 5, caret + 17, stride - 13, color);
        area(a, caret + 31, stride - 4, 2, LINE);
        area(a, caret + 31, Math.max(1, (int) ((stride - 4) * Math.max(0, Math.min(1, fraction)))), 2, color);
    }

    private String state(String label, boolean on) { return label + " · " + (on ? "вкл" : "выкл"); }

    @Override protected void content() {
        cells.clear();
        int bw=Math.min(84,Math.max(46,(wide-8)/3));
        btn(x,caret,bw,18,"‹ Назад","Предыдущий экран с сохранённым состоянием",DIM,back.isEmpty()?null:()->stepHistory(true));
        btn(x+bw+4,caret,bw,18,"Вперёд ›","Следующий экран с сохранённым состоянием",GREEN,forward.isEmpty()?null:()->stepHistory(false));
        caret+=22;
        int cols = wide >= 430 ? 3 : 2;
        switch (tab) {
            case 0 -> {
                metric(0, "Игроки", data.onlineCount() + " / " + data.maxPlayers(), data.onlineCount() / (double) Math.max(1, data.maxPlayers()), GREEN);
                metric(1, "Сервер", String.format(Locale.ROOT, "%.1f TPS", data.tps()), data.tps() / 20., data.tps() < 18 ? RED : GREEN);
                double ram = data.heapUsedMb() / (double) Math.max(1, data.heapMaxMb());
                metric(2, "Память", Math.round(ram * 100) + " %", ram, ram > .85 ? RED : GOLD);
                caret += 38;
                info(String.format(Locale.ROOT, "%.1f мс/тик   ·   %d / %d МБ   ·   %d ч %d мин", data.mspt(), data.heapUsedMb(), data.heapMaxMb(), data.uptimeSec() / 3600, data.uptimeSec() / 60 % 60), DIM);
                info("Разлом · " + phase(), GOLD);
                item("Игроки", GREEN, () -> open(1));
                item("Доступ", GREEN, () -> open(7));
                item("Правила мира", GREEN, () -> { open(2); section(1); });
                item("Модерация", WHITE, () -> open(5));
                item("Управление боем", WHITE, () -> open(3));
                item("Открыть данж", WHITE, () -> command("cmdungeon editor"));
                action("Объявление", "broadcast", value, true);
                action("На весь экран", "title_all", value, true);
                action("После слежки · назад", "return_visit", "", false);
                action("Сохранить мир", "save_all", "", true);
                item("Журнал", WHITE, () -> { open(6); section(1); });
            }
            case 1 -> { players(); return; }
            case 2 -> {
                tabs(new String[]{"Время и погода", "Правила", "Сервер"}, group, this::section);
                if (group == 0) {
                    presets("time_set", "day noon sunset night", "Утро|Полдень|Закат|Ночь", false);
                    presets("weather_set", "clear rain thunder", "Ясно|Дождь|Гроза", false);
                    presets("difficulty", "peaceful easy normal hard", "Мирная|Лёгкая|Обычная|Сложная", true);
                } else if (group == 1) {
                    String[] keys = {"pvp", "keep_inv", "mob_grief", "mob_spawn", "daylight", "weather"};
                    String[] labels = {"PvP", "Вещи при смерти", "Урон блокам", "Спавн мобов", "Смена дня", "Смена погоды"};
                    boolean[] flags = {data.pvp(), data.keepInv(), data.mobGrief(), data.mobSpawn(), data.advanceTime(), data.advanceWeather()};
                    for (int i = 0; i < keys.length; i++) action(state(labels[i], flags[i]), "gamerule_toggle", keys[i], true);
                    action(data.endOpen() ? "Закрыть Энд" : "Открыть Энд", "end_toggle", "", false);
                    action(data.netherOpen() ? "Закрыть Незер" : "Открыть Незер", "nether_toggle", "", false);
                } else {
                    info("Доступ и обслуживание находятся в разделе «Сервер».", DIM);
                    item("Белый список", GREEN, () -> open(7));
                    item("Граница мира", WHITE, () -> { open(7); section(1); });
                    item("Обслуживание", WHITE, () -> { open(7); section(2); });
                }
            }
            case 3 -> {
                tabs(new String[]{"Событие", "Репетиции", "Босс", "Музыка"}, group, this::section);
                if (group == 0) {
                    if ("RECOVERY_REQUIRED".equals(data.eventPhase())) {
                        info("Сбой · открой сводку и проверь арену.", GOLD);
                        info("Освободи проёмы перед восстановлением.", WHITE);
                    } else info("Сначала проверь ядро и допуск группы.", DIM);
                    item("Данж и ядро", GREEN, () -> command("cmdungeon editor"));
                    ev("Сводка", "status", false);
                    ev("Продолжить", "resume", true);
                    item("Остановить", RED, () -> ask("Завершить попытку и вернуть блоки арены?", () -> send("ev_cmd", "", "stop", "")));
                    ev("Принудит. старт", "start", true);
                    action("На арену", "ev_tp_arena", "", false);
                } else if (group == 1) {
                    info("Без наград и открытия Энда.", GOLD);
                    for (int i = 1; i <= 7; i++) ev("Волна " + i, "wave " + i, true);
                    for (int i = 1; i <= 4; i++) ev("Фаза " + i, "phase " + i, true);
                } else if (group == 2) {
                    ev("Сцена III", "cinematic 3", true);
                    ev("Сцена IV", "cinematic 4", true);
                    ev("Крест", "special cross", true);
                    ev("Схлопывание", "special implosion", true); ev("Разлом небес", "special storm", true);
                    ev("Урон 150", "damage 150", true);
                    ev("Убрать босса", "despawn", true);
                    ev("Убрать мобов", "clearmobs", true);
                } else presets("ev_cmd", "boss_awakening boss_rift boss_overload boss_last_seal victory stop", "Пробуждение|Разлом|Перегрузка|Печать|Победа|Выключить", false);
            }
            case 4 -> {
                info("Железный слиток + Shift + ПКМ по котлу или люку.", DIM);
                action("Статус цехов", "brew_cmd", "status", false);
                action("Ближайший цех", "brew_tp_nearest", "", false);
                action("Получить набор", "brew_kit", "", true);
                action("Охладить все", "brew_cmd", "cool", true);
                action("Смыть налёт", "brew_cmd", "wash", true);
                String[] types = {"Основа", "Медь", "Корпус", "Цех"};
                for (int i = 0; i < 4; i++) action("Чертёж · " + types[i], "brew_cmd", "blueprint " + i, false);
            }
            case 5 -> {
                tabs(new String[]{"Блокировки", "Чат", "Обращения"}, group, this::section);
                if (group == 0) {
                    cols = 1;
                    String id = value.strip();
                    if (!id.isEmpty()) item("Снять бан · " + id, GOLD, () -> ask("Снять бан · " + id + "?", () -> send("pardon", id, "", "")));
                    for (var row : data.bans()) {
                        var r = row.split("[|]", 3);
                        if (r.length < 3 || !match(r[0]) && !match(r[1])) continue;
                        cells.add(choice(r[0] + "   ·   " + r[2], "Снять блокировку " + r[0], WHITE, () -> ask("Снять бан · " + r[0] + "? " + r[2], () -> send("pardon", r[1], "", ""))));
                    }
                    if (data.bans().isEmpty()) info("Список блокировок пуст.", DIM);
                    else if (data.bannedCount() > data.bans().size()) info("Первые 128 · для остальных введи точный ник или UUID", GOLD);
                    item("Карточки игроков", GREEN, () -> open(1));
                } else if (group == 1) {
                    info(data.globalChatMuted() ? "Общий чат отключён" : "Общий чат открыт", GREEN);
                    action(data.globalChatMuted() ? "Включить чат" : "Выключить чат", "chat_mute_toggle", "", true);
                    action("Очистить чат", "chat_clear", "", true);
                    action("Объявление", "broadcast", value, true);
                    action("На весь экран", "title_all", value, true);
                } else {
                    AdminHubWire.AppealRow picked = null;
                    for (var a : data.appeals()) if (a.code().equals(appealCode)) { picked = a; break; }
                    if (picked != null) {
                        cols = 2;
                        var ap = picked;
                        info("Обращение " + ap.code() + "   ·   " + ap.player(), GREEN);
                        info("Причина: " + ap.rule() + "   ·   " + ap.created(), DIM);
                        item("Одобрить и разбанить", GREEN, () -> ask("Одобрить " + ap.code() + " и снять бан с " + ap.player() + "?", () -> { send("ac_approve", ap.code(), reason, ""); appealCode = ""; reason = ""; reset(); }));
                        item("Отклонить", RED, () -> ask("Отклонить обращение " + ap.code() + " (" + ap.player() + ")?", () -> { send("ac_reject", ap.code(), reason, ""); appealCode = ""; reason = ""; reset(); }));
                        item("К списку обращений", WHITE, () -> { appealCode = ""; reason = ""; reset(); });
                    } else {
                        cols = 1;
                        if (data.appeals().isEmpty()) info("Новых обращений нет.", DIM);
                        for (var a : data.appeals()) item(a.code() + " · " + a.player() + " · " + a.rule(), WHITE, () -> { appealCode = a.code(); reason = ""; reset(); });
                    }
                }
            }
            case 6 -> {
                tabs(new String[]{"Инструменты", "Журнал"}, group, this::section);
                if (group == 1) {
                    cols = 1;
                    for (String line : data.recentFeed()) item(line, WHITE, () -> showToast(true, line));
                    if (cells.isEmpty()) info("Журнал пока пуст.", DIM);
                } else {
                    String[] ops = {"list", "whitelist reload", "spark tps", "spark health", "spark profiler start", "spark profiler stop", "grim alerts", "cmelection status", "cmeco status", "cmshop", "cmmap list", "cmadmin blocks", "bluemap", "lp editor", "lp sync", "cmnarcotics reload"};
                    String[] names = {"Онлайн", "Обновить whitelist", "TPS", "Состояние", "Spark старт", "Spark стоп", "Оповещения AC", "Выборы", "Экономика", "Магазин", "Карты", "Блоки", "Карта мира", "Права", "Синхр. прав", "Перечитать варку"};
                    for (int i = 0; i < ops.length; i++) action(names[i], "server_cmd", ops[i], i >= 13);
                }
            }
            case 7 -> {
                tabs(new String[]{"Доступ", "Граница", "Обслуживание"}, group, this::section);
                if (group == 0) {
                    cols = wide >= 390 ? 2 : 1;
                    info((data.whitelist() ? "Только по списку" : "Свободный вход") + "   ·   " + data.allowed().size() + (data.allowed().size() == 128 ? "+" : "") + " записей", GREEN);
                    action(data.whitelist() ? "Открыть вход" : "Вход по списку", "whitelist_toggle", "", true);
                    String name = value.strip();
                    cells.add(choice("+ Добавить ник", "Введи полный ник в поле сверху", GREEN, name.matches("[a-zA-Z0-9_]{1,16}") ? () -> ask("Добавить " + name + " в белый список?", () -> send("allow_add", "", name, "")) : null));
                    for (var row : data.allowed()) {
                        var r = row.split("[|]", 2);
                        if (r.length != 2 || !match(r[0])) continue;
                        cells.add(choice(r[0] + "   ·   убрать", "Закрыть доступ по списку для " + r[0], WHITE, () -> ask("Убрать " + r[0] + " из белого списка?", () -> send("allow_remove", "", r[0], r[1]))));
                    }
                } else if (group == 1) {
                    info("Текущий радиус   " + data.borderRadius() + " блоков", GREEN);
                    info("Новое значение   1 000 – 100 000", DIM);
                    action("Задать радиус", "border_set", value, true);
                    action(data.endOpen() ? "Закрыть Энд" : "Открыть Энд", "end_toggle", "", false);
                    action(data.netherOpen() ? "Закрыть Незер" : "Открыть Незер", "nether_toggle", "", false);
                } else {
                    info("Очистка затрагивает все миры сервера.", GOLD);
                    action("Сохранить мир", "save_all", "", true);
                    action("Очистить дроп", "purge_drops", "", true);
                    action("Убрать монстров", "purge_hostiles", "", true);
                    item("Модули", WHITE, () -> open(6));
                    item("Журнал", WHITE, () -> { open(6); section(1); });
                    item("Общий чат", WHITE, () -> { open(5); section(1); });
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
