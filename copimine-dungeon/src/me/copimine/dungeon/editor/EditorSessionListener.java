package me.copimine.dungeon.editor;

import me.copimine.dungeon.domain.Cuboid;
import me.copimine.dungeon.domain.DungeonRoomDefinition;
import me.copimine.dungeon.domain.MobPickPolicy;
import me.copimine.dungeon.domain.MobTemplate;
import me.copimine.dungeon.domain.ScalingMode;
import me.copimine.dungeon.domain.WaveSpec;
import me.copimine.dungeon.domain.EditorOverlay;
import me.copimine.dungeon.domain.GateStyle;
import me.copimine.dungeon.domain.GateDefinition;
import me.copimine.dungeon.command.CommandActor;
import me.copimine.dungeon.command.CommandResponse;
import me.copimine.dungeon.domain.UnlockMode;
import me.copimine.dungeon.domain.OverlayType;
import me.copimine.dungeon.store.DungeonDefinitionStore;
import me.copimine.dungeon.editor.ZoneInventory;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import net.kyori.adventure.text.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.bukkit.util.BoundingBox;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Session-lifecycle guard (spec OV4.3): "dropping, unequipping, changing world,
 * revoke, death and logout immediately remove editor overlays and
 * subscriptions." Tearing the session down removes the overlay and any pending
 * selection so nothing leaks into the ordinary fight.
 */
public final class EditorSessionListener implements Listener {

    private final EditorSessionManager sessions;

    private final DungeonBuilderWand wand;
    private final DungeonDefinitionStore store;
    private final Map<UUID, Integer> lastRightClickTick = new LinkedHashMap<>();
    private final Map<UUID, GatePreview> gatePreviews = new LinkedHashMap<>();

    private record GatePreview(GateDefinition gate, boolean opening, int expiresAt) { }

    public CommandResponse previewGate(CommandActor actor, GateDefinition gate, boolean opening) {
        Player player = actor.id() == null ? null : Bukkit.getPlayer(actor.id());
        if (player == null || !mayEdit(player) || !gate.world().equals(player.getWorld().getName())) {
            return CommandResponse.fail("Предпросмотр доступен строителю в мире шлюза.");
        }
        if (distanceToBoundsSquared(player.getEyeLocation(), gate.bounds()) > 96D * 96D) {
            return CommandResponse.fail("Подойдите к шлюзу, чтобы увидеть предпросмотр.");
        }
        gatePreviews.put(player.getUniqueId(), new GatePreview(gate, opening, Bukkit.getCurrentTick() + 100));
        return CommandResponse.ok(List.of("Предпросмотр «" + gate.id() + "» · "
                + (opening ? "зелёный: проход" : "оранжевый: занятый объём") + " · 5 секунд."));
    }

    public EditorSessionListener(EditorSessionManager sessions) {
        this(sessions, null, null);
    }

    public EditorSessionListener(EditorSessionManager sessions, DungeonBuilderWand wand,
                                 DungeonDefinitionStore store) {
        this.sessions = sessions;
        this.wand = wand;
        this.store = store;
    }

    @EventHandler
    public void onWandClick(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Action action = event.getAction();
        if (wand == null || event.getHand() == null
                || (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK
                    && action != Action.RIGHT_CLICK_AIR && action != Action.LEFT_CLICK_AIR)) return;
        boolean left = action==Action.LEFT_CLICK_BLOCK || action==Action.LEFT_CLICK_AIR;
        boolean far = distant.contains(player.getUniqueId());
        if (action==Action.LEFT_CLICK_AIR && !far) return;
        ItemStack tool = heldWand(player);
        if (tool == null) return;
        event.setCancelled(true);
        if (!mayEdit(player)) {
            sessions.close(player.getUniqueId());
            player.sendActionBar(Component.text("Для жезла нужны права строителя подземелий."));
            return;
        }
        if (!wand.isAuthentic(tool, player.getUniqueId())) {
            player.sendActionBar(Component.text("Этот жезл не привязан к вам на этом сервере."));
            return;
        }
        // Paper can report one right-click for both hands. Left-click is
        // normally reported for the main hand even when the tool is offhand.
        if (left && event.getHand() != EquipmentSlot.HAND) return;
        if (!left) {
            int tick = Bukkit.getCurrentTick();
            if (java.util.Objects.equals(lastRightClickTick.put(player.getUniqueId(), tick), tick)) return;
        }
        EditorSession session = sessions.open(player.getUniqueId(), player.getName());
        if (action == Action.RIGHT_CLICK_AIR && !player.isSneaking()
                && player.getTargetEntity(3) instanceof LivingEntity) {
            // Aiming at a reached mob is the "add this mob to the wave" gesture;
            // the entity handler owns that click and must not also open the menu.
            // The range matches vanilla entity reach, so pointing past a mob
            // still opens the tool menu.
            return;
        }
        if (!left && (player.isSneaking() || action == Action.RIGHT_CLICK_AIR && !far)) {
            openToolMenu(player, session);
            return;
        }
        var block = event.getClickedBlock();
        if (block == null && far) block = player.getTargetBlockExact(Math.min(64,session.overlayRangeBlocks()));
        if (block == null) {
            if (!left) openToolMenu(player,session);
            return;
        }
        String world = block.getWorld().getName();
        if (!world.equals(session.world())) {
            session.clearSelection();
            session.setWorld(world);
        }
        if (session.mode().readOnly()) {
            player.sendActionBar(Component.text("Режим осмотра арены. Выберите режим выделения через Shift+ПКМ."));
            return;
        }
        session.previewZone(null);
        boolean first = left;
        remember(player, session);
        session.setOverlayVisible(true);
        if (first) session.setCorner1(block.getX(), block.getY(), block.getZ());
        else session.setCorner2(block.getX(), block.getY(), block.getZ());
        Cuboid selection = session.selection();
        player.sendActionBar(Component.text("Точка " + (first ? 1 : 2) + " · " + session.mode().label() + " · "
                + block.getX() + ", " + block.getY() + ", " + block.getZ()
                + (selection == null ? "" : " · " + dimensions(selection))));
    }

    /**
     * Point the wand at a live mob to put it into the wave currently open in the
     * editor. The builder sees the text name instead of remembering template ids.
     */
    @EventHandler
    public void onWandEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (wand == null || event.getHand() != EquipmentSlot.HAND) return;
        ItemStack tool = heldWand(player);
        if (tool == null || !wand.isAuthentic(tool, player.getUniqueId())) return;
        if (!mayEdit(player) || !sessions.hasSession(player.getUniqueId())) return;
        event.setCancelled(true);
        EditorSession session = sessions.open(player.getUniqueId(), player.getName());
        if (!(event.getRightClicked() instanceof LivingEntity entity)) {
            player.sendActionBar(Component.text("В волну можно добавить только живого моба."));
            return;
        }
        DungeonRoomDefinition room = session.selectedRoomId() == null ? null
                : store.catalog().rooms().get(session.selectedRoomId());
        if (room == null || session.selectedWaveIndex() < 0
                || session.selectedWaveIndex() >= room.waves().size()) {
            player.sendActionBar(Component.text("Сначала: жезл → «Волны и состав» → выберите волну."));
            return;
        }
        List<MobTemplate> candidates = MobPickPolicy.candidates(entity.getType().name());
        if (candidates.isEmpty()) {
            player.sendActionBar(Component.text(entity.getType().name() + " не является шаблоном подземелья."));
            return;
        }
        if (candidates.size() == 1) {
            addPickedMob(player, session, candidates.get(0));
            return;
        }
        openMobChoice(player, session, candidates, entity.getType().name());
    }

    private ItemStack heldWand(Player player) {
        ItemStack main = player.getInventory().getItemInMainHand();
        ItemStack off = player.getInventory().getItemInOffHand();
        UUID owner = player.getUniqueId();
        if (wand.isAuthentic(main, owner)) return main;
        if (wand.isAuthentic(off, owner)) return off;
        if (wand.looksLikeWand(main)) return main;
        return wand.looksLikeWand(off) ? off : null;
    }

    private record Corners(String world, int[] a, int[] b) {}
    private final java.util.Set<UUID> distant = new java.util.HashSet<>();
    private final Map<UUID,Corners> previous = new LinkedHashMap<>();

    private void remember(Player player, EditorSession session) {
        previous.put(player.getUniqueId(), new Corners(session.world(),session.corner1(),session.corner2()));
    }

    private static String point(int[] pos) {
        return pos == null ? "не задана" : pos[0] + "  " + pos[1] + "  " + pos[2];
    }

    private void openToolMenu(Player player, EditorSession session) {
        Menu menu = new Menu(player.getUniqueId(), 45, "Данж · " + (session.selectedRoomId() == null ? "выберите комнату" : session.selectedRoomId()));
        Cuboid box = session.selection();
        mapButton(menu, 10, Material.CYAN_CONCRETE, "А   " + point(session.corner1()),
                "ЛКМ по блоку или нажмите для правки", p -> openPrecision(p, session, 1));
        mapButton(menu, 12, Material.ORANGE_CONCRETE, "Б   " + point(session.corner2()),
                "ПКМ по блоку или нажмите для правки", p -> openPrecision(p, session, 1));
        mapButton(menu, 14, Material.SCAFFOLDING, box == null ? "Укажите оба угла" : dimensions(box) + " · " + box.volume() + " блоков",
                "Режим · " + session.mode().label(), p -> {
                    if (session.selection() != null) openSelectionMenu(p, session);
                    else p.closeInventory();
                });
        Corners last = previous.get(player.getUniqueId());
        if (last != null && player.getWorld().getName().equals(last.world())) {
            mapButton(menu,16,Material.CLOCK,"Вернуть выделение","Отмена или повтор последнего клика",p -> {
                remember(p,session);
                session.clearSelection();
                session.setWorld(last.world());
                if (last.a()!=null) session.setCorner1(last.a()[0],last.a()[1],last.a()[2]);
                if (last.b()!=null) session.setCorner2(last.b()[0],last.b()[1],last.b()[2]);
                openToolMenu(p,session);
            });
        }
        mapButton(menu, 37, Material.BOOK, "Как выделить участок", "ЛКМ — А • ПКМ — Б • Shift+ПКМ — меню", Player::closeInventory);
        mapButton(menu, 40, Material.GLASS, simple.contains(player.getUniqueId()) ? "Только частицы" : "Объёмные рамки",
                "Сменить вид границ только для себя", p -> {
                    if (!simple.add(p.getUniqueId())) simple.remove(p.getUniqueId());
                    openToolMenu(p,session);
                });
        mapButton(menu, 39, Material.SPYGLASS, distant.contains(player.getUniqueId()) ? "Дальний выбор включён" : "Ближний выбор",
                "До 64 блоков по прицелу • Shift+ПКМ для меню", p -> {
                    if (!distant.add(p.getUniqueId())) distant.remove(p.getUniqueId());
                    openToolMenu(p,session);
                });
        menu.button(43,Material.ARROW,"Вернуться к стройке",Player::closeInventory);
        Material[] icons = {Material.STONE_BRICKS, Material.TARGET, Material.IRON_DOOR,
                Material.CHISELED_STONE_BRICKS, Material.SPAWNER, Material.CHEST, Material.CAMPFIRE,
                Material.FILLED_MAP, Material.ENDER_EYE};
        EditorMode[] modes = EditorMode.values();
        for (int i = 0; i < modes.length; i++) {
            EditorMode mode = modes[i];
            menu.button(i, icons[i], mode.label(), p -> {
                session.setMode(mode);
                p.closeInventory();
                p.sendActionBar(Component.text("Режим " + mode.label() + " · ЛКМ точка 1 · ПКМ точка 2"));
            });
        }
        menu.button(21, Material.IRON_DOOR, "Вход, защита и музыка", p -> openEntrance(p, session));
        menu.button(19, Material.SPYGLASS, "Точные координаты", p -> openPrecision(p, session, 1));
        menu.button(18, Material.COMPASS, "Выбрать комнату", p -> openRoomMenu(p, session, 0));
        menu.button(20, Material.GLOW_INK_SAC, session.overlayVisible() ? "Скрыть рамки" : "Показать рамки", p -> {
            session.setOverlayVisible(!session.overlayVisible());
            openToolMenu(p, session);
        });
        menu.button(22, Material.STRUCTURE_VOID, "Очистить выделение", p -> {
            remember(p,session);
            session.clearSelection();
            p.closeInventory();
        });
        if (session.selectedRoomId() != null) {
            menu.button(23, Material.SPAWNER, "Волны и состав", p -> openWaves(p, session, 0));
            menu.button(25, Material.CHEST, "Добыча", p -> openRewards(p, session));
            menu.button(24, Material.BOOK, "Проверить " + session.selectedRoomId(), p -> {
                p.closeInventory();
                p.performCommand("cmdungeon room validate " + session.selectedRoomId());
            });
            if (player.hasPermission(EditorPermissions.ADMIN)) {
                menu.button(26, Material.WRITABLE_BOOK, "Опубликовать " + session.selectedRoomId(),
                        p -> openPublishMenu(p, session));
            }
        }
        var focused = focus(player, nearbyObjects(player, session), session.overlayRangeBlocks());
        if (focused != null && focused.type() != OverlayType.DRAFT && focused.type() != OverlayType.PROTECTED) {
            menu.button(28, Material.SPYGLASS, "Настройки · " + focused.id(),
                    p -> openObjectMenu(p, session, focused));
        }
        menu.button(30, Material.TINTED_GLASS, "Дальность " + session.overlayRangeBlocks() + " блоков", p -> {
            int old = session.overlayRangeBlocks();
            session.setOverlayRangeBlocks(old >= 96 ? 16 : old + 16);
            openToolMenu(p, session);
        });
        menu.button(32, Material.COMPARATOR, session.overlayFilter() == null ? "Фильтр · все"
                : "Фильтр · " + session.overlayFilter().label(), p -> openOverlayFilter(p, session));
        // Owner rework: zones are the simple way to keep and reuse volumes.
        menu.button(27, Material.RECOVERY_COMPASS, "Зоны · " + sessions.inventory(player.getUniqueId()).size(),
                p -> openZoneMenu(p, session));
        if (session.selection() != null) {
            menu.button(35, Material.NAME_TAG, "Сохранить выделение как зону", p -> {
                p.closeInventory();
                p.performCommand("cmdungeon zone add зона_" + player.getName().toLowerCase(java.util.Locale.ROOT));
            });
            menu.button(34, Material.LIME_CONCRETE, "Применить выделение", p -> openSelectionMenu(p, session));
        }
        player.openInventory(menu.inventory);
    }

    private void openZoneMenu(Player player, EditorSession session) {
        session.previewZone(null);
        ZoneInventory inventory = sessions.inventory(player.getUniqueId());
        List<ZoneInventory.Zone> zones = inventory.zones();
        int size = Math.min(54, Math.max(27, 18 + zones.size() / 9 * 9 + (zones.size() % 9 == 0 ? 0 : 9)));
        Menu menu = new Menu(player.getUniqueId(), size, "Зоны · " + zones.size());
        for (int i = 0; i < zones.size() && i < size - 9; i++) {
            ZoneInventory.Zone zone = zones.get(i);
            menu.button(i, zone.owner() == null ? Material.RECOVERY_COMPASS : Material.LODESTONE,
                    zone.label() + " · " + zone.bounds().volume() + " блоков",
                    p -> openZone(p, session, zone.id()));
        }
        int row = size - 9;
        if (session.selection() != null) {
            menu.button(row, Material.LIME_CONCRETE, "Сохранить выделение как зону", p -> {
                p.closeInventory();
                p.performCommand("cmdungeon zone add зона_" + p.getName().toLowerCase(java.util.Locale.ROOT));
            });
        }
        menu.button(row + 4, Material.COMPASS, "Выбрать зону под собой", p -> {
            p.closeInventory();
            p.performCommand("cmdungeon zone pick");
        });
        menu.button(row + 8, Material.ARROW, "Назад к жезлу", p -> openToolMenu(p, session));
        player.openInventory(menu.inventory);
    }

    private void openZone(Player player, EditorSession session, String zoneId) {
        ZoneInventory inventory = sessions.inventory(player.getUniqueId());
        ZoneInventory.Zone zone = inventory.find(zoneId).orElse(null);
        if (zone == null) {
            openZoneMenu(player, session);
            return;
        }
        Menu menu = new Menu(player.getUniqueId(), 27, "Зона · " + zone.id());
        session.previewZone(zone.id());
        mapButton(menu, 4, Material.MAP, zone.label(), zone.bounds().describe() + " · " + zone.world()
                + " · " + zone.bounds().volume() + " блоков", p -> openZone(p, session, zone.id()));
        menu.button(10, Material.STRUCTURE_VOID, "Заменить объём текущим выделением", p -> {
            p.closeInventory();
            p.performCommand("cmdungeon zone resize " + zone.id());
        });
        menu.button(11, Material.NAME_TAG, "Взять как цель редактора", p -> {
            if (zone.owner() != null) session.setTarget(zone.owner());
            p.closeInventory();
            p.sendActionBar(Component.text(zone.owner() == null
                    ? "У зоны нет объекта. Сначала привяжите её."
                    : "Цель: " + zone.owner().describe()));
        });
        if (zone.owner() != null) {
            menu.button(12, Material.IRON_DOOR, "Настройки " + zone.owner().describe(), p -> {
                p.closeInventory();
                p.performCommand("cmdungeon " + zone.owner().kind().token() + " show " + zone.owner().id());
            });
        }
        mapButton(menu,14,Material.CYAN_CONCRETE,"Загрузить оба угла","Редактировать копию выделения",p -> {
            if (!zone.world().equals(p.getWorld().getName())) {
                p.sendMessage("Перейдите в мир " + zone.world());
                return;
            }
            remember(p,session);
            session.setWorld(zone.world());
            Cuboid b = zone.bounds();
            session.setCorner1(b.minX(),b.minY(),b.minZ());
            session.setCorner2(b.maxX(),b.maxY(),b.maxZ());
            session.previewZone(null);
            session.setOverlayVisible(true);
            if (session.mode().readOnly()) session.setMode(EditorMode.ROOM);
            openPrecision(p,session,1);
        });
        menu.button(16,Material.ENDER_EYE,"Показать в мире",p -> {
            session.setOverlayVisible(true);
            p.closeInventory();
        });
        menu.button(15, Material.BARRIER, "Удалить зону", p -> {
            p.closeInventory();
            p.performCommand("cmdungeon zone remove " + zone.id());
        });
        if (zone.owner() == null) {
            String roomId = session.selectedRoomId();
            if (roomId != null && store.catalog().room(roomId) != null) {
                mapButton(menu, 13, Material.TRIPWIRE_HOOK, "Границы комнаты " + roomId,
                        "Объём комнаты станет объёмом этой зоны",
                        p -> {
                            p.closeInventory();
                            p.performCommand("cmdungeon zone " + zone.id() + " link " + roomId);
                        });
            } else {
                mapButton(menu, 13, Material.GRAY_DYE, "Сначала выберите комнату",
                        "Жезл → «Выбрать комнату», затем вернитесь в зону",
                        p -> openRoomMenu(p, session, 0));
            }
        }
        menu.button(22, Material.ARROW, "Назад к списку", p -> openZoneMenu(p, session));
        player.openInventory(menu.inventory);
    }

    private void mapButton(Menu menu, int slot, Material material, String text, String lore,
                           java.util.function.Consumer<Player> action) {
        menu.button(slot, material, text, action);
        var item = menu.inventory.getItem(slot);
        if (item == null) return;
        var meta = item.getItemMeta();
        meta.lore(List.of(Component.text(lore)));
        item.setItemMeta(meta);
        menu.inventory.setItem(slot, item);
    }

    private void openOverlayFilter(Player player, EditorSession session) {
        Menu menu = new Menu(player.getUniqueId(), 18, "Слои редактора");
        int slot = 0;
        for (OverlayType layer : OverlayType.values()) {
            menu.button(slot++, Material.GLASS, layer.label(), p -> {
                session.setOverlayFilter(layer);
                openToolMenu(p, session);
            });
        }
        menu.button(9, Material.SPYGLASS, "Показывать все слои", p -> {
            session.setOverlayFilter(null);
            openToolMenu(p, session);
        });
        menu.button(13, Material.ARROW, "Назад", p -> openToolMenu(p, session));
        player.openInventory(menu.inventory);
    }

    private void openEntrance(Player player, EditorSession session) {
        Menu menu = new Menu(player.getUniqueId(), 27, "Настройки данжа");
        String id = session.selectedRoomId();
        if (id != null) {
            menu.button(10, Material.LODESTONE, "Вход под ногами · " + id, p -> {
                p.closeInventory();
                p.performCommand("cmdungeon room entry " + id);
            });
            menu.button(11, Material.TRIPWIRE_HOOK, "Вход по выделенной области", p -> {
                p.closeInventory();
                p.performCommand("cmdungeon room trigger " + id);
            });
            menu.button(12, Material.IRON_DOOR, "Входная дверь из выделения", p -> {
                p.closeInventory();
                p.performCommand("cmdungeon gate entrance " + id + "_in");
            });
        } else menu.button(11, Material.COMPASS, "Выбрать комнату", p -> openRoomMenu(p, session, 0));
        if (player.hasPermission(EditorPermissions.ADMIN)) {
            String key = id == null ? "main" : id;
            menu.button(14, Material.SHIELD, "Защитить выделение до победы · " + key, p -> {
                p.closeInventory();
                p.performCommand("cmdungeon protect add " + key);
            });
            menu.button(15, Material.MAP, "Показать область · " + key, p -> {
                p.closeInventory();
                p.performCommand("cmdungeon protect show " + key);
            });
            menu.button(16, Material.JUKEBOX, "Переключить музыку данжа", p -> {
                p.closeInventory();
                p.performCommand("cmdungeon music toggle");
            });
        }
        menu.button(18, Material.ARROW, "Назад", p -> openToolMenu(p, session));
        player.openInventory(menu.inventory);
    }

    private void openPrecision(Player player, EditorSession session, int step) {
        Menu menu = new Menu(player.getUniqueId(), 36, "Координаты · шаг " + step);
        for (int row=0; row<3; row++) {
            int[] corner = row==0 ? session.corner1() : session.corner2();
            String label = row==2 ? "Вся область" : "Угол " + (row+1) + " · "
                    + (corner==null ? "выбрать" : java.util.Arrays.toString(corner));
            String action = row==2 ? "shift" : "nudge"+(row+1);
            String position = "pos"+(row+1);
            menu.button(row*9, row==0 ? Material.CYAN_CONCRETE : row==1 ? Material.ORANGE_CONCRETE : Material.COMPASS,
                    label, p -> {
                        if (!action.equals("shift")) { remember(p,session); p.performCommand("cmdungeon "+position); }
                        openPrecision(p,session,step);
                    });
            for(int col=0;col<6;col++) {
                int axis=col/2, delta=col%2==0 ? -step : step;
                String command = "cmdungeon "+action+" "+(axis==0?delta:0)+" "+(axis==1?delta:0)+" "+(axis==2?delta:0);
                menu.button(9*row+2+col, delta<0 ? Material.RED_DYE : Material.LIME_DYE,
                        label+" · "+"XYZ".charAt(axis)+(delta>0?"+":"")+delta, p -> {
                            remember(p,session);
                            p.performCommand(command);
                            openPrecision(p,session,step);
                        });
            }
        }
        menu.button(27, Material.ARROW, "Назад", p -> openToolMenu(p,session));
        menu.button(29, Material.REPEATER, "Сменить шаг · 1 / 4 / 16", p ->
                openPrecision(p,session,step==1 ? 4 : step==4 ? 16 : 1));
        menu.button(31, Material.ENDER_EYE, "Посмотреть в мире", Player::closeInventory);
        if(session.selection()!=null) menu.button(35, Material.EMERALD, "Применить · "+dimensions(session.selection()),
                p -> openSelectionMenu(p,session));
        player.openInventory(menu.inventory);
    }

    private void openSelectionMenu(Player player, EditorSession session) {
        Menu menu = new Menu(player.getUniqueId(), 18, "Выделение · " + dimensions(session.selection()));
        String roomId = session.selectedRoomId();
        menu.button(0, Material.BRICKS, "Создать комнату", p -> {
            String id = "room_" + UUID.randomUUID().toString().substring(0, 8);
            p.performCommand("cmdungeon create " + id);
            if (store.catalog().room(id) != null) session.selectRoom(id);
            openToolMenu(p, session);
        });
        if (roomId != null && store.catalog().room(roomId) != null) {
            menu.button(2, Material.BRICKS, "Границы · " + roomId,
                    p -> runAndReturn(p, session, "room bounds " + roomId));
            menu.button(4, Material.TARGET, "Триггер · " + roomId,
                    p -> runAndReturn(p, session, "room trigger " + roomId));
            menu.button(6, Material.IRON_DOOR, "Добавить шлюз", p ->
                    runAndReturn(p, session, "gate add gate_" + UUID.randomUUID().toString().substring(0, 8)));
            menu.button(10, Material.SPAWNER, "Создать зону спавна", p ->
                    runAndReturn(p, session, "spawn zone spawn_" + UUID.randomUUID().toString().substring(0, 8)));
            menu.button(8, Material.CHISELED_STONE_BRICKS, "Добавить секрет", p ->
                    runAndReturn(p, session, "secret add secret_" + UUID.randomUUID().toString().substring(0, 8)));
        }
        menu.button(13, Material.ARROW, "Назад", p -> openToolMenu(p, session));
        player.openInventory(menu.inventory);
    }

    private void openObjectMenu(Player player, EditorSession session, Inspect target) {
        session.selectRoom(target.room());
        String prefix = switch (target.type()) {
            case GATE -> "gate";
            case SECRET -> store.catalog().secret(target.id()) != null ? "secret" : "gate";
            default -> "";
        };
        Menu menu = new Menu(player.getUniqueId(), 36, target.type().label() + " · " + target.id());
        menu.button(0, Material.BOOK, target.details(), p -> p.sendMessage(target.details()));
        if (!prefix.isEmpty()) {
            int slot = 9;
            for (GateStyle style : GateStyle.values()) {
                if (prefix.equals("secret") && !style.isSecretFamily()) continue;
                menu.button(slot++, Material.PURPUR_BLOCK, "Стиль · " + style.token(),
                        p -> runAndReturn(p, session, prefix + " style " + target.id() + " " + style.token()));
            }
            slot = 18;
            for (UnlockMode mode : UnlockMode.values()) {
                menu.button(slot++, Material.TRIPWIRE_HOOK, "Открытие · " + mode.token(),
                        p -> runAndReturn(p, session, prefix + " unlock " + target.id() + " " + mode.token()));
            }
            if (session.selection() != null) menu.button(27, Material.TARGET, "Заменить объём выделением",
                    p -> runAndReturn(p, session, prefix + " bounds " + target.id()));
            if (prefix.equals("secret")) {
                menu.button(23, Material.TARGET, "Блок и жест активации",
                        p -> openSecretTriggers(p, session, target));
                menu.button(25, Material.BOOK, "Веха · зачистка выбранной комнаты",
                        p -> openSecretMilestones(p, session, target, 0));
            }
            if (prefix.equals("gate")) {
                menu.button(22, Material.IRON_DOOR, "Сделать входом",
                        p -> runAndReturn(p, session, "gate role " + target.id() + " entrance"));
                menu.button(23, Material.IRON_TRAPDOOR, "Сделать выходом",
                        p -> runAndReturn(p, session, "gate role " + target.id() + " exit"));
                menu.button(25, Material.COMPASS, "Направление", p -> openGateDirections(p, session, target.id()));
            }
        } else if (target.room() != null) {
            if (target.type() == OverlayType.SPAWN && session.selection() != null) {
                menu.button(18, Material.SPAWNER, "Заменить зону выделением",
                        p -> runAndReturn(p, session, "spawn bounds " + target.id()));
            }
            menu.button(9, Material.BOOK, "Проверить комнату",
                    p -> runAndReturn(p, session, "room validate " + target.room()));
            if (session.selection() != null) menu.button(13, Material.TARGET, "Применить выделение",
                    p -> openSelectionMenu(p, session));
        }
        menu.button(31, Material.ARROW, "Назад", p -> openToolMenu(p, session));
        player.openInventory(menu.inventory);
    }

    private void openSecretTriggers(Player player, EditorSession session, Inspect target) {
        var secret = store.catalog().secret(target.id());
        if (secret == null) { openToolMenu(player, session); return; }
        var menu = new Menu(player.getUniqueId(), 27, "Активация · " + secret.id());
        Material[] icons = {Material.REDSTONE, Material.CHISELED_STONE_BRICKS, Material.STONE,
                Material.STONE_BUTTON, Material.LEVER, Material.STONE_PRESSURE_PLATE, Material.TARGET};
        String[] labels = {"Автоматически", "ПКМ по блоку", "Удар по блоку", "Нажать кнопку",
                "Переключить рычаг", "Наступить на плиту", "Выстрел в мишень"};
        var actions = me.copimine.dungeon.domain.SecretTrigger.Action.values();
        for (int i = 0; i < actions.length; i++) {
            var action = actions[i];
            menu.button(i + 1, icons[i], (secret.trigger().action() == action ? "✓ " : "") + labels[i], p -> {
                p.performCommand("cmdungeon secret trigger " + secret.id() + " " + action.token());
                openSecretTriggers(p, session, target);
            });
        }
        if (secret.trigger().block() != null) {
            menu.button(13, Material.PAPER, "Блок · " + secret.trigger().block().x() + " "
                    + secret.trigger().block().y() + " " + secret.trigger().block().z(), p -> {});
        }
        menu.button(22, Material.ARROW, "Назад", p -> openObjectMenu(p, session, target));
        player.openInventory(menu.inventory);
    }

    private void openSecretMilestones(Player player, EditorSession session, Inspect target, int page) {
        var secret = store.catalog().secret(target.id());
        if (secret == null) { openToolMenu(player, session); return; }
        var menu = new Menu(player.getUniqueId(), 54, "Веха · подтверждённая зачистка");
        var rooms = store.catalog().rooms().values().stream().sorted(Comparator.comparing(DungeonRoomDefinition::id)).toList();
        for (int index = page * 45; index < Math.min((page + 1) * 45, rooms.size()); index++) {
            var room = rooms.get(index);
            menu.button(index % 45, Material.BOOK, (room.id().equals(secret.trigger().milestoneRoom()) ? "✓ " : "")
                    + room.id(), p -> {
                p.performCommand("cmdungeon secret milestone " + secret.id() + " " + room.id());
                openSecretMilestones(p, session, target, page);
            });
        }
        if (page > 0) menu.button(45, Material.ARROW, "Предыдущая", p -> openSecretMilestones(p, session, target, page - 1));
        if ((page + 1) * 45 < rooms.size()) menu.button(53, Material.ARROW, "Следующая",
                p -> openSecretMilestones(p, session, target, page + 1));
        menu.button(49, Material.ARROW, "Назад", p -> openObjectMenu(p, session, target));
        player.openInventory(menu.inventory);
    }

    private void openWaves(Player player, EditorSession session, int page) {
        DungeonRoomDefinition room = store.catalog().rooms().get(session.selectedRoomId());
        if (room == null) {
            openToolMenu(player, session);
            return;
        }
        Menu menu = new Menu(player.getUniqueId(), 54, "Волны · " + room.id());
        int first = page * 36;
        for (int i = first; i < Math.min(first + 36, room.waves().size()); i++) {
            int waveIndex = i;
            WaveSpec wave = room.waves().get(i);
            menu.button(i - first, Material.SPAWNER, "Волна " + (i + 1) + " · " + wave.totalCount()
                    + " мобов · " + wave.delayTicks() + " тиков", p -> openWave(p, session, waveIndex));
        }
        menu.button(36, Material.LIME_CONCRETE, "Добавить волну", p -> {
            p.performCommand("cmdungeon wave add " + room.id());
            openWaves(p, session, Math.min(room.waves().size(), 63) / 36);
        });
        menu.button(38, Material.COMPARATOR, "Активных одновременно · " + room.maxConcurrentEnemies(), p ->
                openNumber(p, "Лимит активных врагов", room.maxConcurrentEnemies(), 1, 500, 5,
                        "mobs concurrent-cap " + room.id(), next -> openWaves(next, session, page)));
        int slot = 41;
        for (ScalingMode mode : ScalingMode.values()) {
            menu.button(slot++, Material.REDSTONE, (room.scalingMode() == mode ? "✓ " : "") + mode.token(), p -> {
                p.performCommand("cmdungeon mobs scaling " + room.id() + " " + mode.token());
                openWaves(p, session, page);
            });
        }
        if (page > 0) menu.button(45, Material.ARROW, "Предыдущая страница", p -> openWaves(p, session, page - 1));
        menu.button(49, Material.ARROW, "К жезлу", p -> openToolMenu(p, session));
        if (first + 36 < room.waves().size()) {
            menu.button(53, Material.ARROW, "Следующая страница", p -> openWaves(p, session, page + 1));
        }
        player.openInventory(menu.inventory);
    }

    private void openWave(Player player, EditorSession session, int index) {
        DungeonRoomDefinition room = store.catalog().rooms().get(session.selectedRoomId());
        if (room == null || index >= room.waves().size()) {
            openWaves(player, session, 0);
            return;
        }
        session.selectWave(index);
        WaveSpec wave = room.waves().get(index);
        Menu menu = new Menu(player.getUniqueId(), 36, "Состав волны " + (index + 1));
        int slot = 0;
        for (MobTemplate template : MobTemplate.values()) {
            int count = wave.group().stream().filter(group -> group.template() == template)
                    .mapToInt(me.copimine.dungeon.domain.EnemyGroup::count).sum();
            boolean vanilla = template.name().startsWith("ORDINARY_");
            Material icon = Material.matchMaterial(template.baseType() + "_SPAWN_EGG");
            mapButton(menu, slot++, icon == null ? Material.SPAWNER : icon,
                    (vanilla ? "Ванильный · " : "Ивентовый · ") + template.id() + " × " + count,
                    "База " + template.baseType() + " · нажмите, чтобы менять количество",
                    p -> openWaveMob(p, session, index, template));
        }
        menu.button(27, Material.CLOCK, "Задержка · " + wave.delayTicks() + " тиков",
                p -> openNumber(p, "Задержка в тиках", wave.delayTicks(), 0, 72000, 20,
                        "wave delay " + room.id() + " " + index, next -> openWave(next, session, index)));
        menu.button(29, Material.LEAD, "Жезлом по мобу в мире",
                p -> p.sendActionBar(Component.text("ПКМ жезлом по мобу добавит его в волну " + (index + 1))));
        menu.button(31, Material.ARROW, "К волнам", p -> openWaves(p, session, index / 36));
        player.openInventory(menu.inventory);
    }

    /** One template inside a wave: +/- counts, exact value, remove. */
    private void openWaveMob(Player player, EditorSession session, int index, MobTemplate template) {
        DungeonRoomDefinition room = store.catalog().rooms().get(session.selectedRoomId());
        if (room == null || index >= room.waves().size()) {
            openWaves(player, session, 0);
            return;
        }
        session.selectWave(index);
        int count = waveCount(room.waves().get(index), template);
        Material icon = Material.matchMaterial(template.baseType() + "_SPAWN_EGG");
        Menu menu = new Menu(player.getUniqueId(), 27, "Моб · " + template.id());
        mapButton(menu, 4, icon == null ? Material.SPAWNER : icon, template.id() + " × " + count,
                "База " + template.baseType() + " · волна " + (index + 1),
                p -> openWaveMob(p, session, index, template));
        menu.button(11, Material.RED_STAINED_GLASS_PANE, "-5",
                p -> applyWaveCount(p, session, index, template, MobPickPolicy.adjust(count, -5)));
        menu.button(12, Material.RED_STAINED_GLASS_PANE, "-1",
                p -> applyWaveCount(p, session, index, template, MobPickPolicy.decrement(count)));
        menu.button(14, Material.LIME_STAINED_GLASS_PANE, "+1",
                p -> applyWaveCount(p, session, index, template, MobPickPolicy.increment(count)));
        menu.button(15, Material.LIME_STAINED_GLASS_PANE, "+5",
                p -> applyWaveCount(p, session, index, template, MobPickPolicy.adjust(count, 5)));
        menu.button(22, Material.NAME_TAG, "Задать число · " + count,
                p -> openNumber(p, template.id(), count, 0, MobPickPolicy.MAX_COUNT, 10,
                        "wave mob " + room.id() + " " + index + " " + template.id(),
                        next -> openWaveMob(next, session, index, template)));
        menu.button(26, Material.ARROW, "К волне", p -> openWave(p, session, index));
        player.openInventory(menu.inventory);
    }

    /** Ambiguous base type (a zombie may be three templates): let the builder choose. */
    private void openMobChoice(Player player, EditorSession session, List<MobTemplate> candidates,
                               String baseType) {
        Menu menu = new Menu(player.getUniqueId(), 27, "Какой шаблон? " + baseType);
        for (int i = 0; i < candidates.size() && i < 9; i++) {
            MobTemplate template = candidates.get(i);
            Material icon = Material.matchMaterial(template.baseType() + "_SPAWN_EGG");
            mapButton(menu, 10 + i, icon == null ? Material.SPAWNER : icon, template.id(),
                    (template.isDungeonExtension() ? "Ивентовый" : "Переиспользуемый") + " шаблон",
                    p -> addPickedMob(p, session, template));
        }
        menu.button(22, Material.ARROW, "Отмена", p -> openWave(p, session, session.selectedWaveIndex()));
        player.openInventory(menu.inventory);
    }

    private void addPickedMob(Player player, EditorSession session, MobTemplate template) {
        DungeonRoomDefinition room = session.selectedRoomId() == null ? null
                : store.catalog().rooms().get(session.selectedRoomId());
        int index = session.selectedWaveIndex();
        if (room == null || index < 0 || index >= room.waves().size()) {
            player.closeInventory();
            player.sendActionBar(Component.text("Сначала выберите волну в редакторе."));
            return;
        }
        int before = waveCount(room.waves().get(index), template);
        int next = MobPickPolicy.increment(before);
        player.performCommand("cmdungeon wave mob " + room.id() + " " + index + " "
                + template.id() + " " + next);
        player.closeInventory();
        // performCommand reports "handled", not "applied": the grammar can still
        // refuse the write. Read the catalog back and only claim success when the
        // stored count actually moved.
        DungeonRoomDefinition after = store.catalog().rooms().get(room.id());
        int stored = after == null || index >= after.waves().size() ? before
                : waveCount(after.waves().get(index), template);
        if (stored > before) {
            player.sendActionBar(Component.text("Волна " + (index + 1) + " · " + template.id()
                    + " × " + stored));
        } else {
            player.sendActionBar(Component.text("Не удалось добавить " + template.id()
                    + " в волну " + (index + 1) + " — команда отказала."));
        }
    }

    private void applyWaveCount(Player player, EditorSession session, int index, MobTemplate template,
                                int count) {
        DungeonRoomDefinition room = store.catalog().rooms().get(session.selectedRoomId());
        if (room == null) {
            openToolMenu(player, session);
            return;
        }
        player.performCommand("cmdungeon wave mob " + room.id() + " " + index + " "
                + template.id() + " " + count);
        openWaveMob(player, session, index, template);
    }

    private static int waveCount(WaveSpec wave, MobTemplate template) {
        return wave.group().stream().filter(group -> group.template() == template)
                .mapToInt(me.copimine.dungeon.domain.EnemyGroup::count).sum();
    }

    private void openNumber(Player player, String label, int value, int min, int max, int step,
                            String command, Consumer<Player> parent) {
        Menu menu = new Menu(player.getUniqueId(), 27, label);
        int[] deltas = {-step * 10, -step, -1, 1, step, step * 10};
        for (int i = 0; i < deltas.length; i++) {
            int delta = deltas[i];
            int adjusted = Math.clamp(value + delta, min, max);
            menu.button(i + 1, delta < 0 ? Material.RED_STAINED_GLASS_PANE : Material.LIME_STAINED_GLASS_PANE,
                    (delta > 0 ? "+" : "") + delta, p -> openNumber(p, label, adjusted, min, max, step, command, parent));
        }
        menu.button(13, Material.LIME_CONCRETE, "Сохранить · " + value, p -> {
            p.performCommand("cmdungeon " + command + " " + value);
            parent.accept(p);
        });
        menu.button(22, Material.ARROW, "Назад", parent);
        player.openInventory(menu.inventory);
    }

    private void openRewards(Player player, EditorSession session) {
        DungeonRoomDefinition room = store.catalog().rooms().get(session.selectedRoomId());
        if (room == null) {
            openToolMenu(player, session);
            return;
        }
        Menu menu = new Menu(player.getUniqueId(), 27, "Добыча · " + room.id());
        menu.button(0, Material.CHEST, "Таблица · " + room.reward().lootTableId(), p -> openLootTables(p, session, 0));
        menu.button(8, Material.TARGET, "Якорь из одного выделенного блока", p -> {
            p.performCommand("cmdungeon reward anchor " + room.id());
            openRewards(p, session);
        });
        var modes = me.copimine.dungeon.domain.RewardMode.values();
        Material[] icons = {Material.CHEST, Material.ITEM_FRAME, Material.ENDER_CHEST};
        String[] labels = {"Сундук", "Дропы над полом", "Личная выдача"};
        for (int i = 0; i < modes.length; i++) {
            var mode = modes[i];
            menu.button(11 + i * 2, icons[i], (mode == room.reward().mode() ? "✓ " : "") + labels[i], p -> {
                p.performCommand("cmdungeon reward mode " + room.id() + " " + mode.token());
                openRewards(p, session);
            });
        }
        menu.button(22, Material.ARROW, "Назад", p -> openToolMenu(p, session));
        player.openInventory(menu.inventory);
    }

    private void openLootTables(Player player, EditorSession session, int page) {
        String room = session.selectedRoomId();
        var tables = java.util.Arrays.stream(org.bukkit.loot.LootTables.values())
                .map(org.bukkit.loot.LootTables::getKey)
                .filter(key -> key.getKey().startsWith("chests/") && Bukkit.getLootTable(key) != null)
                .sorted(Comparator.comparing(org.bukkit.NamespacedKey::toString)).toList();
        Menu menu = new Menu(player.getUniqueId(), 54, "Таблицы добычи");
        int first = page * 45;
        for (int i = first; i < Math.min(first + 45, tables.size()); i++) {
            String table = tables.get(i).toString();
            menu.button(i - first, Material.CHEST, table, p -> {
                p.performCommand("cmdungeon reward loot " + room + " " + table);
                openRewards(p, session);
            });
        }
        if (page > 0) menu.button(45, Material.ARROW, "Предыдущая", p -> openLootTables(p, session, page - 1));
        menu.button(49, Material.ARROW, "Назад", p -> openRewards(p, session));
        if (first + 45 < tables.size()) {
            menu.button(53, Material.ARROW, "Следующая", p -> openLootTables(p, session, page + 1));
        }
        player.openInventory(menu.inventory);
    }

    private void openGateDirections(Player player, EditorSession session, String id) {
        Menu menu = new Menu(player.getUniqueId(), 18, "Направление · " + id);
        String[] directions = {"auto", "north", "south", "east", "west", "up", "down"};
        for (int i = 0; i < directions.length; i++) {
            String direction = directions[i];
            menu.button(i, Material.COMPASS, direction,
                    p -> runAndReturn(p, session, "gate direction " + id + " " + direction));
        }
        menu.button(13, Material.ARROW, "Назад", p -> openToolMenu(p, session));
        player.openInventory(menu.inventory);
    }

    private void runAndReturn(Player player, EditorSession session, String command) {
        player.performCommand("cmdungeon " + command);
        openToolMenu(player, session);
    }

    private void openRoomMenu(Player player, EditorSession session, int page) {
        var rooms = store.catalog().rooms().values().stream()
                .filter(room -> room.world().equals(player.getWorld().getName())).toList();
        Menu menu = new Menu(player.getUniqueId(), 54, "Комнаты · " + player.getWorld().getName());
        int first = page * 45;
        for (int i = 0; i < 45 && first + i < rooms.size(); i++) {
            var room = rooms.get(first + i);
            menu.button(i, room.id().equals(session.selectedRoomId()) ? Material.LODESTONE : Material.BRICKS,
                    room.displayName() + " · " + room.id(), p -> {
                        session.selectRoom(room.id());
                        session.setOverlayVisible(true);
                        p.closeInventory();
                        p.sendActionBar(Component.text("Выбрана комната " + room.displayName()));
                    });
        }
        if (page > 0) menu.button(45, Material.ARROW, "Предыдущая страница",
                p -> openRoomMenu(p, session, page - 1));
        menu.button(49, Material.BLAZE_ROD, "К настройкам жезла", p -> openToolMenu(p, session));
        if (first + 45 < rooms.size()) menu.button(53, Material.ARROW, "Следующая страница",
                p -> openRoomMenu(p, session, page + 1));
        player.openInventory(menu.inventory);
    }

    private void openPublishMenu(Player player, EditorSession session) {
        String roomId = session.selectedRoomId();
        Menu menu = new Menu(player.getUniqueId(), 9, "Публикация · " + roomId);
        menu.button(2, Material.LIME_CONCRETE, "Опубликовать " + roomId, p -> {
            p.closeInventory();
            p.performCommand("cmdungeon room publish " + roomId);
        });
        menu.button(6, Material.RED_CONCRETE, "Вернуться", p -> openToolMenu(p, session));
        player.openInventory(menu.inventory);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !player.getUniqueId().equals(menu.viewer)
                || !mayEdit(player) || !wand.isAuthentic(heldWand(player), menu.viewer)
                || !sessions.hasSession(menu.viewer)) return;
        Consumer<Player> action = menu.actions.get(event.getRawSlot());
        if (action != null) Bukkit.getScheduler().runTask(wand.plugin(), () -> {
            if (player.isOnline() && mayEdit(player) && sessions.hasSession(menu.viewer)
                    && player.getOpenInventory().getTopInventory().getHolder() == menu
                    && wand.isAuthentic(heldWand(player), menu.viewer)) action.accept(player);
        });
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    private static final class Menu implements InventoryHolder {
        private final UUID viewer;
        private final Inventory inventory;
        private final Map<Integer, Consumer<Player>> actions = new LinkedHashMap<>();

        private Menu(UUID viewer, int rows, String name) {
            this.viewer = viewer;
            this.inventory = Bukkit.createInventory(this, rows, Component.text(name));
        }

        private void button(int slot, Material material, String text, Consumer<Player> action) {
            ItemStack item = new ItemStack(material);
            var meta = item.getItemMeta();
            var color = switch (material) {
                case CYAN_CONCRETE, SEA_LANTERN -> net.kyori.adventure.text.format.NamedTextColor.AQUA;
                case ORANGE_CONCRETE, CLOCK -> net.kyori.adventure.text.format.NamedTextColor.GOLD;
                case BARRIER, RED_DYE, STRUCTURE_VOID -> net.kyori.adventure.text.format.NamedTextColor.RED;
                case LIME_DYE, LIME_CONCRETE, EMERALD -> net.kyori.adventure.text.format.NamedTextColor.GREEN;
                default -> net.kyori.adventure.text.format.NamedTextColor.WHITE;
            };
            meta.displayName(Component.text(text,color).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC,false));
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
            actions.put(slot, action);
        }

        @Override public Inventory getInventory() {
            return inventory;
        }
    }

    private record Inspect(OverlayType type, String id, String room, Cuboid bounds, String details, boolean selected) { }

    private record Frame(OverlayType type, Cuboid box) {}
    private record Border(List<Frame> layout, List<org.bukkit.entity.BlockDisplay> parts) {}
    private final Map<UUID,Border> borders = new LinkedHashMap<>();
    private final java.util.Set<UUID> simple = new java.util.HashSet<>();

    private void discard(UUID id) {
        Border border = borders.remove(id);
        if (border != null) border.parts().forEach(org.bukkit.entity.Entity::remove);
    }

    public void clearFrames() {
        List.copyOf(borders.keySet()).forEach(this::discard);
    }

    private void renderFrames(Player player, List<Inspect> entries) {
        UUID id = player.getUniqueId();
        if (simple.contains(id) || entries.isEmpty()) { discard(id); return; }
        var layout = entries.stream().limit(2).map(i -> new Frame(i.type(),i.bounds())).distinct().toList();
        Border old = borders.get(id);
        if (old != null && old.layout().equals(layout) && !old.parts().isEmpty()
                && old.parts().getFirst().getWorld()==player.getWorld()
                && old.parts().getFirst().getLocation().distanceSquared(player.getLocation())<24*24
                && old.parts().stream().allMatch(org.bukkit.entity.Entity::isValid)) return;
        discard(id);
        List<org.bukkit.entity.BlockDisplay> parts = new ArrayList<>();
        borders.put(id,new Border(layout,parts));
        var world = player.getWorld();
        for (Frame frame : layout) {
            Cuboid b = frame.box();
            Material material = switch (frame.type()) {
                case DRAFT -> Material.SEA_LANTERN;
                case PROTECTED -> Material.RED_STAINED_GLASS;
                case ROOM -> Material.CYAN_STAINED_GLASS;
                case GATE, REWARD -> Material.HONEY_BLOCK;
                case TRIGGER, REST -> Material.LIME_STAINED_GLASS;
                default -> Material.AMETHYST_BLOCK;
            };
            float width = frame.type()==OverlayType.DRAFT ? .085f : .055f;
            int[] lo = {b.minX(),b.minY(),b.minZ()};
            int[] hi = {b.maxX()+1,b.maxY()+1,b.maxZ()+1};
            // Track from the builder's loaded chunk. Never load a distant corner to draw a line.
            Location origin = player.getLocation();
            for (int axis=0;axis<3;axis++) for (int mask=0;mask<4;mask++) {
                int a=(axis+1)%3, z=(axis+2)%3;
                int[] start=lo.clone();
                if ((mask&1)!=0) start[a]=hi[a];
                if ((mask&2)!=0) start[z]=hi[z];
                var offset = new org.joml.Vector3f((float)(start[0]-origin.getX()),(float)(start[1]-origin.getY()),
                        (float)(start[2]-origin.getZ())).sub(width/2,width/2,width/2);
                var scale = new org.joml.Vector3f(width).setComponent(axis,hi[axis]-lo[axis]+width);
                var edge = world.spawn(origin,org.bukkit.entity.BlockDisplay.class, display -> {
                    display.setVisibleByDefault(false);
                    display.setPersistent(false);
                    display.setInvulnerable(true);
                    display.setBlock(material.createBlockData());
                    display.setBrightness(new org.bukkit.entity.Display.Brightness(15,15));
                    display.setTransformation(new org.bukkit.util.Transformation(offset,new org.joml.Quaternionf(),
                            scale,new org.joml.Quaternionf()));
                });
                parts.add(edge);
                player.showEntity(wand.plugin(),edge);
            }
        }
    }

    public void drawOverlays() {
        if (wand == null || store == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            GatePreview preview = gatePreviews.get(id);
            if (preview != null) {
                if (!mayEdit(player) || !preview.gate().world().equals(player.getWorld().getName())
                        || Bukkit.getCurrentTick() - preview.expiresAt() >= 0) {
                    gatePreviews.remove(id);
                } else {
                    Color color = Color.fromRGB(preview.opening() ? 0x4BFF9C : 0xFF9D42);
                    drawOutline(player, preview.gate().bounds(), player.getEyeLocation(), 96D, 220, color, true);
                }
            }
            if (!mayEdit(player) || !wand.isAuthentic(heldWand(player), id)) {
                discard(id);
                previous.remove(id);
                if (sessions.hasSession(id)) sessions.close(id);
                continue;
            }
            EditorSession session = sessions.open(id, player.getName());
            if (!session.overlayVisible()) { discard(id); continue; }
            Location eye = player.getEyeLocation();
            double range = session.overlayRangeBlocks();
            if (player.getWorld().getName().equals(session.world())) {
                showCorner(player, session.corner1(), range, 0x43F6E9);
                showCorner(player, session.corner2(), range, 0xFFAE58);
            }
            Inspect previewBox = null;
            String previewZoneId = session.previewZoneId();
            if (previewZoneId != null) {
                var zone = sessions.inventory(id).find(previewZoneId).orElse(null);
                if (zone != null && zone.world().equals(player.getWorld().getName())) {
                    previewBox = new Inspect(OverlayType.DRAFT,zone.label(),null,zone.bounds(),"просмотр зоны",true);
                } else {
                    session.previewZone(null);
                }
            }
            List<Inspect> objects = new ArrayList<>(nearbyObjects(player, session));
            if (previewBox != null) objects.add(0,previewBox);
            Inspect focused = focus(player, objects, session.overlayRangeBlocks());
            if (focused != null) {
                player.sendActionBar(Component.text(focused.type().label() + " · " + focused.id()
                        + " · " + dimensions(focused.bounds()) + " · " + focused.details(),
                        net.kyori.adventure.text.format.TextColor.color(focused.type().color())));
            } else if (objects.isEmpty()) {
                player.sendActionBar(Component.text("В радиусе " + (int) range + " блоков нет зон"
                        + (session.overlayFilter() == null ? "" : " · фильтр " + session.overlayFilter().label())));
            }
            Inspect previewSelection = previewBox;
            var entries = objects.stream()
                    .sorted(Comparator.comparingInt((Inspect entry) -> entry==previewSelection ? -1 : entry.type() == OverlayType.DRAFT
                                    ? 0 : entry == focused ? 1 : entry.selected() ? 2 : 3)
                            .thenComparingDouble(entry -> distanceToBoundsSquared(eye, entry.bounds())))
                    .limit(10)
                    .toList();
            renderFrames(player,entries);
            int remaining = simple.contains(id) ? 640 : 260;
            for (int index = 0; index < entries.size() && remaining > 0; index++) {
                Inspect entry = entries.get(index);
                boolean active = entry == focused || entry.selected() || entry.type() == OverlayType.DRAFT;
                int share = remaining / (entries.size() - index);
                int budget = Math.min(remaining, active ? Math.max(share, 240) : share);
                remaining -= drawOutline(player, entry.bounds(), eye, range, budget,
                        Color.fromRGB(entry.type().color()), active);
            }
        }
    }

    private static void showCorner(Player player, int[] pos, double range, int rgb) {
        if (pos==null) return;
        Location center=new Location(player.getWorld(),pos[0]+.5,pos[1]+.5,pos[2]+.5);
        if (center.distanceSquared(player.getEyeLocation())>range*range) return;
        var dust=new Particle.DustOptions(Color.fromRGB(rgb),1.65F);
        for(int i=-4;i<=4;i++) for(int axis=0;axis<3;axis++) {
            double v=i*.19;
            player.spawnParticle(Particle.DUST,center.clone().add(axis==0?v:0,axis==1?v:0,axis==2?v:0),
                    1,0,0,0,0,dust,true);
        }
    }

    private static int drawOutline(Player player, Cuboid bounds, Location eye, double range, int budget,
                                   Color color, boolean active) {
        var outline = EditorOverlay.visibleOutline(bounds, eye.getX(), eye.getY(), eye.getZ(), range, budget, true);
        var edge = new Particle.DustOptions(color, active ? 1.7F : 1.2F);
        var guide = new Particle.DustOptions(color, active ? 1.2F : 1.0F);
        for (var sample : outline) {
            Location at = new Location(player.getWorld(), sample.x(), sample.y(), sample.z());
            player.spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, sample.guide() ? guide : edge, true);
        }
        return outline.size();
    }

    private List<Inspect> nearbyObjects(Player player, EditorSession session) {
        String world = player.getWorld().getName();
        Location eye = player.getEyeLocation();
        double range = session.overlayRangeBlocks();
        var entries = new ArrayList<Inspect>();
        var catalog = store.catalog();
        if (world.equals(session.world())) {
            Cuboid selection = session.selection();
            if (selection != null) {
                entries.add(new Inspect(OverlayType.DRAFT, "выделение", session.selectedRoomId(),
                        selection, session.mode().label(), true));
            } else {
                int[] start = session.corner1();
                boolean first = start != null;
                if (!first) start = session.corner2();
                if (start != null) {
                    Cuboid corner = Cuboid.fromCorners(start, start);
                    entries.add(new Inspect(OverlayType.DRAFT, first ? "точка 1" : "точка 2",
                            session.selectedRoomId(), corner,
                            first ? "ПКМ по блоку — установить точку 2" : "ЛКМ по блоку — установить точку 1", true));
                }
            }
        }
        for (var room : catalog.rooms().values()) {
            if (!world.equals(room.world())) continue;
            boolean selected = room.id().equals(session.selectedRoomId());
            entries.add(new Inspect(OverlayType.ROOM, room.id(), room.id(), room.bounds(),
                    "волны " + room.waves().size() + " · лимит " + room.maxConcurrentEnemies(), selected));
            if (room.trigger() != null) entries.add(new Inspect(OverlayType.TRIGGER, room.id(), room.id(), room.trigger(),
                    "вход в бой · " + room.displayName(), selected));
        }
        for (var gate : catalog.gates().values()) {
            if (!world.equals(gate.world())) continue;
            entries.add(new Inspect(gate.style().isSecretFamily() ? OverlayType.SECRET : OverlayType.GATE,
                    gate.id(), gate.roomId(), gate.bounds(), (gate.initialOpen() ? "вход" : "выход")
                    + " · " + gate.style().token() + " · " + gate.unlock().token() + " · " + gate.direction(), false));
        }
        for (var secret : catalog.secrets().values()) {
            if (!world.equals(secret.world())) continue;
            var trigger = secret.trigger();
            String details = secret.unlock().token() + " · " + secret.style().token()
                    + " · " + trigger.action().token()
                    + (trigger.milestoneRoom().isBlank() ? "" : " · веха " + trigger.milestoneRoom());
            entries.add(new Inspect(OverlayType.SECRET, secret.id(), secret.roomId(), secret.bounds(), details, false));
            if (trigger.block() != null) {
                var cell = trigger.block();
                entries.add(new Inspect(OverlayType.SECRET, secret.id(), secret.roomId(),
                        Cuboid.of(cell.x(), cell.y(), cell.z(), cell.x(), cell.y(), cell.z()),
                        "Блок активации · " + details, false));
            }
        }
        for (var anchor : catalog.spawns().values()) {
            if (!world.equals(anchor.world())) continue;
            var room = catalog.room(anchor.roomId());
            boolean reward = room != null && anchor.id().equals(room.reward().anchorId());
            entries.add(new Inspect(reward ? OverlayType.REWARD : OverlayType.SPAWN, anchor.id(), anchor.roomId(),
                    anchor.bounds(),
                    "комната " + anchor.roomId(), false));
        }
        if (wand.plugin() instanceof me.copimine.dungeon.CopiMineDungeon plugin && plugin.areas()!=null)
            plugin.areas().visit(world,(name,box) -> entries.add(new Inspect(OverlayType.PROTECTED,
                    name,null,box,"границы защиты",false)));
        return entries.stream().filter(entry -> entry.bounds() != null
                && (entry.type()==OverlayType.DRAFT || session.overlayFilter() == null || session.overlayFilter() == entry.type())
                && distanceToBoundsSquared(eye, entry.bounds()) <= range * range).toList();
    }

    private static Inspect focus(Player player, List<Inspect> entries, int range) {
        var eye = player.getEyeLocation();
        var start = eye.toVector();
        var facing = eye.getDirection();
        Inspect best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (Inspect entry : entries) {
            Cuboid c = entry.bounds();
            var box = new BoundingBox(c.minX(), c.minY(), c.minZ(), c.maxX() + 1D, c.maxY() + 1D, c.maxZ() + 1D);
            var hit = box.rayTrace(start, facing, range);
            if (hit == null) continue;
            // Small interactive objects win ties against the enclosing room and its trigger.
            double weight = entry.type() == OverlayType.ROOM ? 1.6 : entry.type() == OverlayType.TRIGGER ? .7
                    : entry.type() == OverlayType.DRAFT ? 2.2 : 0;
            double distance = start.distance(hit.getHitPosition()) + weight;
            if (distance < bestScore) {
                best = entry;
                bestScore = distance;
            }
        }
        return best;
    }

    private static String dimensions(Cuboid c) {
        return (c.maxX() - c.minX() + 1) + "×" + (c.maxY() - c.minY() + 1) + "×" + (c.maxZ() - c.minZ() + 1);
    }

    private static double distanceToBoundsSquared(Location eye, Cuboid bounds) {
        double x = Math.max(bounds.minX() - eye.getX(), Math.max(0, eye.getX() - bounds.maxX() - 1.0D));
        double y = Math.max(bounds.minY() - eye.getY(), Math.max(0, eye.getY() - bounds.maxY() - 1.0D));
        double z = Math.max(bounds.minZ() - eye.getZ(), Math.max(0, eye.getZ() - bounds.maxZ() - 1.0D));
        return x * x + y * y + z * z;
    }

    private static boolean mayEdit(Player player) {
        return player.hasPermission(EditorPermissions.BUILDER) || player.hasPermission(EditorPermissions.ADMIN);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHeldSlotChange(PlayerItemHeldEvent event) {
        if (wand != null && !wand.isAuthentic(event.getPlayer().getInventory().getItem(event.getNewSlot()),
                event.getPlayer().getUniqueId())
                && !wand.isAuthentic(event.getPlayer().getInventory().getItemInOffHand(),
                        event.getPlayer().getUniqueId())) {
            sessions.close(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (wand != null && !wand.isAuthentic(event.getMainHandItem(), event.getPlayer().getUniqueId())
                && !wand.isAuthentic(event.getOffHandItem(), event.getPlayer().getUniqueId())) {
            sessions.close(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        discard(event.getPlayer().getUniqueId());
        previous.remove(event.getPlayer().getUniqueId());
        distant.remove(event.getPlayer().getUniqueId());
        simple.remove(event.getPlayer().getUniqueId());
        lastRightClickTick.remove(event.getPlayer().getUniqueId());
        gatePreviews.remove(event.getPlayer().getUniqueId());
        sessions.close(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        discard(event.getPlayer().getUniqueId());
        previous.remove(event.getPlayer().getUniqueId());
        gatePreviews.remove(event.getPlayer().getUniqueId());
        sessions.close(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        discard(event.getPlayer().getUniqueId());
        previous.remove(event.getPlayer().getUniqueId());
        Player player = event.getEntity();
        gatePreviews.remove(player.getUniqueId());
        sessions.close(player.getUniqueId());
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (wand != null && wand.isAuthentic(event.getItemDrop().getItemStack(),
                event.getPlayer().getUniqueId())) {
            sessions.close(event.getPlayer().getUniqueId());
        }
    }
}
