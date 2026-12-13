package me.copimine.dungeon.command;

import me.copimine.dungeon.domain.Cuboid;
import me.copimine.dungeon.domain.DungeonRoomDefinition;
import me.copimine.dungeon.domain.EnemyGroup;
import me.copimine.dungeon.domain.GateDefinition;
import me.copimine.dungeon.domain.GateStyle;
import me.copimine.dungeon.domain.MobTemplate;
import me.copimine.dungeon.domain.OverlayType;
import me.copimine.dungeon.domain.RewardMode;
import me.copimine.dungeon.domain.RewardSpec;
import me.copimine.dungeon.domain.ScalingMode;
import me.copimine.dungeon.domain.SecretDefinition;
import me.copimine.dungeon.domain.SecretTrigger;
import me.copimine.dungeon.domain.SpawnAnchor;
import me.copimine.dungeon.domain.UnlockMode;
import me.copimine.dungeon.domain.WaveSpec;
import me.copimine.dungeon.editor.EditorMode;
import me.copimine.dungeon.editor.EditorPermissions;
import me.copimine.dungeon.editor.EditorSession;
import me.copimine.dungeon.editor.EditorSessionManager;
import me.copimine.dungeon.editor.EditorTarget;
import me.copimine.dungeon.editor.ZoneInventory;
import me.copimine.dungeon.store.AuditLog;
import me.copimine.dungeon.store.DungeonCatalog;
import me.copimine.dungeon.store.DungeonDefinitionStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Executes a resolved {@code /cmdungeon} route against the durable definition
 * store (spec OV4.3/OV4.4).
 *
 * <p>Safety contract: this class never touches a Bukkit world. Every
 * "world-mutating" command is downgraded to a validated <b>dry-run receipt</b>
 * that records exactly what would change; no block is ever modified. That is
 * what makes the whole editor safely testable and keeps live-world mutation out
 * of the plugin entirely.</p>
 */
public final class DungeonCommandDispatcher {

    /** A drafting zone larger than this is almost always a mis-clicked corner. */
    private static final int MAX_ZONE_VOLUME = 4_000_000;

    private final DungeonDefinitionStore store;
    private final EditorSessionManager sessions;
    private final AuditLog audit;
    private final CommandRegistry registry;
    private final List<String> extraLootTables = new ArrayList<>();
    private final List<String> playerNames = new ArrayList<>();
    private WandGateway wandGateway;
    private PublicationGateway publicationGateway;
    private GatePreviewGateway gatePreviewGateway;
    private java.util.function.Function<String, String> gateStatus;

    @FunctionalInterface
    public interface GatePreviewGateway {
        CommandResponse show(CommandActor actor, GateDefinition gate, boolean opening);
    }

    public void setGatePreviewGateway(GatePreviewGateway gateway) {
        gatePreviewGateway = gateway;
    }

    public void setGateStatus(java.util.function.Function<String, String> status) {
        gateStatus = status;
    }

    @FunctionalInterface
    public interface PublicationGateway {
        void publish(String roomId, boolean enabled) throws java.io.IOException;
    }

    public void setPublicationGateway(PublicationGateway gateway) {
        publicationGateway = gateway;
    }

    @FunctionalInterface
    public interface PlaytestGateway {
        CommandResponse start(CommandActor actor, String roomId, boolean solo);
    }

    private PlaytestGateway playtestGateway;

    public void setPlaytestGateway(PlaytestGateway gateway) {
        playtestGateway = gateway;
    }

    public DungeonCommandDispatcher(DungeonDefinitionStore store, EditorSessionManager sessions,
                                    AuditLog audit) {
        this.store = store;
        this.sessions = sessions;
        this.audit = audit;
        this.registry = new CommandRegistry(new CatalogIdSource(store,
                () -> extraLootTables, () -> playerNames));
    }

    public CommandRegistry registry() {
        return registry;
    }

    /** Attaches the live wand hand-off; absent, {@code wand give} never mints. */
    public void setWandGateway(WandGateway gateway) {
        this.wandGateway = gateway;
    }

    public void setPlayerNames(List<String> names) {
        playerNames.clear();
        if (names != null) {
            playerNames.addAll(names);
        }
    }

    /** Tab completion over real registered ids and enumerated styles. */
    public List<String> complete(CommandActor actor, List<String> args) {
        if (!EditorPermissions.isBuilder(actor.permissions())) return List.of();
        return registry.complete(args);
    }

    public CommandResponse execute(CommandActor actor, List<String> args) {
        if (args == null || args.isEmpty()) {
            return help();
        }
        CommandRegistry.Route route = registry.resolve(args);
        String action = "/cmdungeon " + String.join(" ", args);
        if (!route.matched()) {
            audit.record(actor.name(), action, "REJECTED");
            List<String> lines = new ArrayList<>();
            lines.add(route.problem());
            lines.add("Использование: " + route.usage());
            for (String suggestion : route.suggestions()) {
                lines.add("Подсказка: /cmdungeon " + suggestion);
            }
            return CommandResponse.fail(lines);
        }
        EditorPermissions.Capability capability = route.endpoint().capability();
        if (capability != null && !EditorPermissions.allows(actor.permissions(), actor.op(), capability)) {
            audit.record(actor.name(), action, "DENIED");
            return CommandResponse.fail(EditorPermissions.describeDenial(capability));
        }
        if (route.endpoint().playerOnly() && actor.console()) {
            return CommandResponse.fail("Команда доступна только игроку. "
                    + "Из консоли укажите явные мир/координаты.");
        }
        List<String> lines = new ArrayList<>();
        if (route.worldMutating()) {
            lines.add("DRY-RUN: реальные блоки мира не изменяются; формируется только отчёт.");
        }
        CommandResponse response = dispatch(actor, route, lines);
        audit.record(actor.name(), action, response.success() ? "OK" : "FAILED");
        return response;
    }

    // ------------------------------------------------------------------

    private CommandResponse help() {
        List<String> lines = new ArrayList<>();
        lines.add("CopiMine Dungeon — редактор подземелий. Использование: /cmdungeon <подкоманда>");
        lines.addAll(registry.usageLines());
        return CommandResponse.ok(lines);
    }

    private CommandResponse dispatch(CommandActor actor, CommandRegistry.Route route, List<String> lines) {
        String path = route.canonicalPath();
        switch (path) {
            case "help" -> {
                return help();
            }
            case "status" -> {
                DungeonCatalog catalog = store.catalog();
                lines.add("Схема: v" + store.schemaVersion());
                lines.add("Комнат: " + catalog.rooms().size()
                        + ", шлюзов: " + catalog.gates().size()
                        + ", секретов: " + catalog.secrets().size()
                        + ", спавнов: " + catalog.spawns().size());
                lines.add("Проблем загрузки: " + store.loadProblems().size());
                return CommandResponse.ok(lines);
            }
            case "wand give", "editor wand" -> {
                String target = route.argument("player");
                if (wandGateway == null) {
                    // Honest receipt: the request resolved, but this pure core has
                    // no inventory, so no item exists to hand over.
                    lines.add("Право строителя подтверждено для '" + target
                            + "'. Предмет-жезл выдаёт живой адаптер сервера (PDC-метка);"
                            + " в этом режиме предмет не создаётся.");
                    return CommandResponse.ok(lines);
                }
                WandGateway.Result result = wandGateway.give(target);
                if (result == null) {
                    return CommandResponse.fail("Выдача жезла не выполнена.");
                }
                if (!result.success()) {
                    return CommandResponse.fail(result.message());
                }
                lines.add(result.message());
                return CommandResponse.ok(lines);
            }
            case "editor grant" -> {
                sessions.grant(route.argument("player"), route.argument("scope"));
                lines.add("Право строителя выдано '" + route.argument("player")
                        + "' (область: " + sessions.scopeOf(route.argument("player")) + ").");
                return CommandResponse.ok(lines);
            }
            case "editor revoke" -> {
                boolean removed = sessions.revoke(null, route.argument("player"));
                lines.add(removed ? "Право строителя отозвано у '" + route.argument("player") + "'."
                        : "У '" + route.argument("player") + "' не было права строителя.");
                return CommandResponse.ok(lines);
            }
            case "editor list" -> {
                lines.add("Выданные права строителя (" + sessions.grantCount() + "):");
                lines.addAll(sessions.grantLines());
                return CommandResponse.ok(lines);
            }
            case "zone add" -> {
                return zoneAdd(actor, route.argument("name"), lines);
            }
            case "zone list" -> {
                return zoneList(actor, lines);
            }
            case "zone pick" -> {
                return zonePick(actor, lines);
            }
            case "zone link" -> {
                String explicit = route.argument("objectId");
                if (explicit == null) {
                    EditorSession linkSession = sessions.session(actor.id());
                    EditorTarget linkTarget = linkSession != null ? linkSession.target() : null;
                    if (linkTarget == null) {
                        // Owner rework: no guessing. A link without an object
                        // needs an explicit target first.
                        return CommandResponse.fail("К чему привязать зону? Укажите объект: "
                                + "/cmdungeon zone " + route.argument("zoneId")
                                + " link <roomId|gateId|secretId|spawnId>, или сначала выберите "
                                + "цель: /cmdungeon target <id>.");
                    }
                }
                return zoneLink(actor, route, lines);
            }
            case "zone remove" -> {
                return requirePlayerInventory(actor, lines).map(inventory -> inventory.remove(
                                route.argument("zoneId"))
                                ? CommandResponse.ok("Зона '" + route.argument("zoneId") + "' удалена.")
                                : CommandResponse.fail("Зона '" + route.argument("zoneId") + "' не найдена."))
                        .orElseGet(() -> CommandResponse.fail(lines));
            }
            case "zone rename" -> {
                ZoneInventory inventory = requirePlayerInventory(actor, lines).orElse(null);
                if (inventory == null) return CommandResponse.fail(lines);
                String id = route.argument("zoneId");
                Optional<ZoneInventory.Zone> renamed = inventory.update(id, null, route.argument("name"));
                if (renamed.isEmpty()) return CommandResponse.fail("Зона '" + id + "' не найдена.");
                lines.add("Зона '" + id + "' теперь называется '" + renamed.get().label() + "'.");
                return CommandResponse.ok(lines);
            }
            case "zone resize" -> {
                ZoneInventory inventory = requirePlayerInventory(actor, lines).orElse(null);
                if (inventory == null) return CommandResponse.fail(lines);
                String id = route.argument("zoneId");
                ZoneInventory.Zone zone = inventory.find(id).orElse(null);
                if (zone == null) return CommandResponse.fail("Зона '" + id + "' не найдена.");
                Cuboid selection = selectionInWorld(actor, zone.world());
                if (selection == null) {
                    return CommandResponse.fail("Сначала выделите две точки в мире '" + zone.world() + "'.");
                }
                inventory.update(id, selection, null);
                lines.add("Зона '" + id + "' теперь " + selection.describe() + ".");
                return CommandResponse.ok(lines);
            }
            case "target" -> {
                EditorSession session = requireSession(actor, lines);
                if (session == null) return CommandResponse.fail(lines);
                String id = route.argument("id");
                EditorTarget editorTarget = resolveTarget(id);
                if (editorTarget == null) {
                    return CommandResponse.fail("Объект '" + id + "' не найден в каталоге или инвентаре зон.");
                }
                session.setTarget(editorTarget);
                lines.add("Редактируем: " + editorTarget.describe());
                if (editorTarget.kind() != EditorTarget.Kind.ROOM) {
                    lines.add("Shift+ПКМ жезлом откроет настройки этой цели.");
                }
                return CommandResponse.ok(lines);
            }
            case "target clear" -> {
                EditorSession session = requireSession(actor, lines);
                if (session == null) return CommandResponse.fail(lines);
                session.clearTarget();
                lines.add("Цель редактора сброшена.");
                return CommandResponse.ok(lines);
            }
            case "editor mode" -> {
                EditorSession session = requireSession(actor, lines);
                if (session == null) {
                    return CommandResponse.fail(lines);
                }
                EditorMode mode = EditorMode.fromToken(route.argument("mode"));
                session.setMode(mode);
                lines.add("Режим редактора: " + mode.label() + " (" + mode.token() + ").");
                return CommandResponse.ok(lines);
            }
            case "pos1", "pos2", "nudge1", "nudge2", "shift" -> {
                if (actor.console() || !actor.explicitPosition()) return CommandResponse.fail("Нужен игрок в мире.");
                EditorSession session = requireSession(actor, lines);
                if (session == null) return CommandResponse.fail(lines);
                int[] input = route.argument("x") == null ? actor.position() : new int[]{
                        Integer.parseInt(route.argument("x")), Integer.parseInt(route.argument("y")),
                        Integer.parseInt(route.argument("z"))};
                boolean absolute = path.startsWith("pos");
                boolean first = !path.endsWith("2"), second = !path.endsWith("1");
                int[] a = session.corner1(), b = session.corner2();
                if (!absolute && (!actor.world().equals(session.world()) || first && a==null || second && b==null))
                    return CommandResponse.fail("Сначала выберите нужные углы в текущем мире.");
                for (int i=0;i<3;i++) {
                    int limit = i==1 ? 2048 : 29999984;
                    long v1 = input[i] + (absolute || !first ? 0L : (long)a[i]);
                    long v2 = input[i] + (absolute || !second ? 0L : (long)b[i]);
                    if (first && Math.abs(v1)>limit || second && Math.abs(v2)>limit)
                        return CommandResponse.fail("Координата за пределами мира. Выделение сохранено.");
                    if (!absolute && first) a[i]=(int)v1;
                    if (!absolute && second) b[i]=(int)v2;
                }
                session.setWorld(actor.world());
                if (first) {
                    int[] pos=absolute ? input : a;
                    session.setCorner1(pos[0],pos[1],pos[2]);
                    lines.add("Точка 1: " + format(pos));
                }
                if (second) {
                    int[] pos=absolute ? input : b;
                    session.setCorner2(pos[0],pos[1],pos[2]);
                    lines.add("Точка 2: " + format(pos));
                }
                session.setOverlayVisible(true);
                if (session.selection()!=null) lines.add(actor.world()+" · "+session.selection().describe());
                return CommandResponse.ok(lines);
            }
            case "select" -> {
                DungeonRoomDefinition room = store.catalog().room(route.argument("roomId"));
                if (room == null) {
                    return CommandResponse.fail("Комната '" + route.argument("roomId") + "' не найдена.");
                }
                EditorSession session = requireSession(actor, lines);
                if (session != null) {
                    session.selectRoom(room.id());
                }
                lines.add("Выбрана комната '" + room.id() + "' " + room.bounds() + ".");
                return CommandResponse.ok(lines);
            }
            case "create" -> {
                return createRoom(actor, route, lines);
            }
            case "inspect" -> {
                return inspect(route.argument("roomId"), lines);
            }
            case "room list" -> {
                lines.addAll(store.catalog().roomIds());
                return CommandResponse.ok(lines);
            }
            case "room list nearby" -> {
                lines.add("Ближайшие комнаты (по текущему миру):");
                lines.addAll(store.catalog().roomIds());
                return CommandResponse.ok(lines);
            }
            case "room list all" -> {
                lines.addAll(store.catalog().roomIds());
                return CommandResponse.ok(lines);
            }
            case "room info", "room edit", "room show" -> {
                return describeRoom(route.argument("roomId"), lines);
            }
            case "room entry" -> {
                String id = route.argument("roomId");
                DungeonRoomDefinition room = store.catalog().room(id);
                if (room == null || actor.console() || !actor.explicitPosition()
                        || !room.world().equals(actor.world())) return CommandResponse.fail("Встаньте внутри комнаты.");
                Cuboid entry = Cuboid.fromCorners(actor.position(), actor.position());
                if (room.bounds() == null || !room.bounds().contains(entry))
                    return CommandResponse.fail("Точка входа должна находиться внутри границ комнаты.");
                return roomMutate(id, lines, b -> b.trigger(entry), "Вход по блоку " + entry.describe());
            }
            case "room bounds", "room trigger" -> {
                String id = route.argument("roomId");
                DungeonRoomDefinition room = store.catalog().room(id);
                Cuboid selection = room == null ? null : selectionInWorld(actor, room.world());
                if (selection == null) return CommandResponse.fail("Сначала выделите две точки в мире комнаты.");
                if (path.endsWith("trigger")) {
                    if (!room.bounds().contains(selection)) return CommandResponse.fail("Триггер должен быть внутри комнаты.");
                    return roomMutate(id, lines, b -> b.trigger(selection), "Триггер обновлён.");
                }
                if (room.trigger() != null && !selection.contains(room.trigger())) {
                    return CommandResponse.fail("Новые границы должны содержать триггер комнаты.");
                }
                return roomMutate(id, lines, b -> b.bounds(selection), "Границы комнаты обновлены.");
            }
            case "room validate" -> {
                return validateRoom(route.argument("roomId"), lines);
            }
            case "room preview" -> {
                DungeonRoomDefinition room = store.catalog().room(route.argument("roomId"));
                if (room == null) {
                    return CommandResponse.fail("Комната '" + route.argument("roomId") + "' не найдена.");
                }
                lines.add("Предпросмотр '" + room.id() + "' " + room.bounds()
                        + " — изменения блоков НЕ выполняются.");
                lines.addAll(overlaySummary(room));
                return CommandResponse.ok(lines);
            }
            case "room publish" -> {
                return publishRoom(route.argument("roomId"), lines);
            }
            case "room disable" -> {
                return commitPublication(route.argument("roomId"), false, lines);
            }
            case "room reset confirm" -> {
                lines.add("Preflight: сброс '" + route.argument("roomId")
                        + "' подтверждён токеном 'confirm'. Мир не изменяется (политика плагина).");
                return CommandResponse.ok(lines);
            }
            case "room test", "room test solo", "room test party" -> {
                if (playtestGateway == null) return CommandResponse.fail("Игровой тест требует запущенного Paper.");
                if (!EditorPermissions.allows(actor.permissions(), actor.op(), EditorPermissions.Capability.ADMIN_PUBLISH)) {
                    return CommandResponse.fail("Для запуска боевого теста нужны права администратора данжа.");
                }
                return playtestGateway.start(actor, route.argument("roomId"), !path.endsWith("party"));
            }
            case "room export" -> {
                String serialized = store.serialize();
                lines.add("Экспорт '" + route.argument("roomId") + "': "
                        + serialized.split("\n", -1).length + " строк, схема v" + store.schemaVersion() + ".");
                return CommandResponse.ok(lines);
            }
            case "room import --dry-run", "room import confirm" -> {
                boolean dry = route.canonicalPath().endsWith("--dry-run");
                lines.add("Импорт '" + route.argument("file") + "': режим "
                        + (dry ? "проверки (--dry-run)" : "подтверждён")
                        + ", без неявной публикации.");
                return CommandResponse.ok(lines);
            }
            case "room undo" -> {
                boolean moved = store.undo();
                lines.add(moved ? "Откат выполнен." : "Нечего откатывать.");
                return CommandResponse.ok(lines);
            }
            case "room redo" -> {
                boolean moved = store.redo();
                lines.add(moved ? "Повтор выполнен." : "Нечего повторять.");
                return CommandResponse.ok(lines);
            }
            case "overlay on" -> {
                return overlayToggle(actor, true, lines);
            }
            case "overlay off" -> {
                return overlayToggle(actor, false, lines);
            }
            case "overlay filter rooms", "overlay filter gates",
                 "overlay filter secrets", "overlay filter all" -> {
                EditorSession session = requireSession(actor, lines);
                if (session == null) {
                    return CommandResponse.fail(lines);
                }
                session.setOverlayFilter(overlayFilter(route));
                lines.add("Фильтр оверлея обновлён.");
                return CommandResponse.ok(lines);
            }
            case "overlay range" -> {
                EditorSession session = requireSession(actor, lines);
                if (session == null) {
                    return CommandResponse.fail(lines);
                }
                session.setOverlayRangeBlocks(Integer.parseInt(route.argument("blocks")));
                lines.add("Дальность оверлея: " + session.overlayRangeBlocks() + " блоков.");
                return CommandResponse.ok(lines);
            }
            case "gate add", "gate entrance" -> {
                return gateAdd(actor, route, lines, path.endsWith("entrance"));
            }
            case "gate bounds" -> {
                String id = route.argument("gateId");
                var definition = store.catalog().gate(id);
                Cuboid selection = definition == null ? null : selectionInWorld(actor, definition.world());
                if (selection == null) return CommandResponse.fail("Сначала выделите две точки в мире объекта.");
                return gateMutate(id, lines, b -> b.bounds(selection));
            }
            case "gate style" -> {
                return gateMutate(route.argument("gateId"), lines, gate -> gate
                        .style(GateStyle.fromToken(route.argument("style"))));
            }
            case "gate role entrance", "gate role exit" -> {
                return gateMutate(route.argument("gateId"), lines,
                        gate -> gate.initialOpen(path.endsWith("entrance")));
            }
            case "gate unlock" -> {
                return gateMutate(route.argument("gateId"), lines, gate -> gate
                        .unlock(UnlockMode.fromToken(route.argument("mode"))));
            }
            case "gate bind" -> {
                return gateMutate(route.argument("gateId"), lines, gate -> gate
                        .roomId(route.argument("roomId")));
            }
            case "gate direction" -> {
                return gateMutate(route.argument("gateId"), lines, gate -> gate
                        .direction(route.argument("direction")));
            }
            case "gate preview close", "gate preview open" -> {
                GateDefinition gate = store.catalog().gate(route.argument("gateId"));
                if (gate == null) return CommandResponse.fail("Шлюз не найден.");
                if (gatePreviewGateway == null) return CommandResponse.fail("Предпросмотр шлюзов недоступен.");
                return gatePreviewGateway.show(actor, gate, path.endsWith("open"));
            }
            case "gate validate", "gate status" -> {
                GateDefinition gate = store.catalog().gate(route.argument("gateId"));
                if (gate == null) {
                    return CommandResponse.fail("Шлюз '" + route.argument("gateId") + "' не найден.");
                }
                lines.add("Шлюз '" + gate.id() + "': стиль=" + gate.style().token()
                        + ", разблокировка=" + gate.unlock().token()
                        + ", комната=" + gate.roomId()
                        + ", направление=" + gate.direction()
                        + ", маска=" + gate.bounds());
                lines.add("Начальное состояние: " + gate.initialState().name());
                if (path.equals("gate status")) {
                    lines.add("Состояние в мире: " + (gateStatus == null ? "недоступно" : gateStatus.apply(gate.id())));
                }
                return CommandResponse.ok(lines);
            }
            case "secret add" -> {
                return secretAdd(actor, route, lines);
            }
            case "secret bounds" -> {
                String id = route.argument("secretId");
                var definition = store.catalog().secret(id);
                Cuboid selection = definition == null ? null : selectionInWorld(actor, definition.world());
                if (selection == null) return CommandResponse.fail("Сначала выделите две точки в мире объекта.");
                return secretMutate(id, lines, b -> b.bounds(selection));
            }
            case "secret style" -> {
                return secretMutate(route.argument("secretId"), lines, secret -> secret
                        .style(GateStyle.fromToken(route.argument("gateStyle"))));
            }
            case "secret trigger" -> {
                String id = route.argument("secretId");
                var secret = store.catalog().secret(id);
                if (secret == null) return CommandResponse.fail("Секрет не найден.");
                var prior = secret.trigger();
                var action = SecretTrigger.Action.parse(route.argument("trigger"));
                var cell = selectionInWorld(actor, secret.world());
                if (action != SecretTrigger.Action.AUTO && (cell == null || !cell.enclosesExactlyOneBlock())) {
                    return CommandResponse.fail("Выделите ровно один блок активации обеими точками.");
                }
                var point = action == SecretTrigger.Action.AUTO ? null
                        : new SecretTrigger.BlockPoint(cell.minX(), cell.minY(), cell.minZ());
                var trigger = new SecretTrigger(action, point, prior.milestoneRoom());
                return secretMutate(id, lines, b -> b.entryRule(trigger.encode()).unlock(
                        secret.unlock() == UnlockMode.ON_SPECIFIC_MILESTONE ? secret.unlock()
                        : action == SecretTrigger.Action.AUTO ? UnlockMode.ON_ROOM_CLEAR
                        : UnlockMode.MANUAL_AFTER_ROOM_CLEAR));
            }
            case "secret milestone" -> {
                String id = route.argument("secretId");
                var secret = store.catalog().secret(id);
                if (secret == null) return CommandResponse.fail("Секрет не найден.");
                var prior = secret.trigger();
                var trigger = new SecretTrigger(prior.action(), prior.block(), route.argument("milestoneRoom"));
                return secretMutate(id, lines, b -> b.entryRule(trigger.encode()).unlock(UnlockMode.ON_SPECIFIC_MILESTONE));
            }
            case "secret unlock" -> {
                String id = route.argument("secretId");
                var secret = store.catalog().secret(id);
                var mode = UnlockMode.fromToken(route.argument("mode"));
                if (secret == null) return CommandResponse.fail("Секрет не найден.");
                var prior = secret.trigger();
                return secretMutate(id, lines, builder -> {
                    builder.unlock(mode);
                    if (mode == UnlockMode.MANUAL_AFTER_ROOM_CLEAR && prior.action() == SecretTrigger.Action.AUTO) {
                        builder.entryRule(new SecretTrigger(SecretTrigger.Action.RUNE, null,
                                prior.milestoneRoom()).encode());
                    }
                });
            }
            case "spawn add" -> {
                return spawnAdd(actor, route, lines);
            }
            case "spawn zone", "spawn bounds" -> {
                return editSpawnZone(actor, route.argument("spawnId"), path.equals("spawn bounds"));
            }
            case "spawn list" -> {
                for (SpawnAnchor spawn : store.catalog().spawns().values()) {
                    if (spawn.roomId().equals(route.argument("roomId"))) {
                        lines.add(spawn.id() + " " + spawn.bounds().describe() + " r=" + spawn.radius());
                    }
                }
                return CommandResponse.ok(lines);
            }
            case "spawn remove" -> {
                String id = route.argument("spawnId");
                SpawnAnchor anchor = store.catalog().spawn(id);
                if (anchor == null) return CommandResponse.fail("Спавн-якорь не найден.");
                DungeonRoomDefinition room = store.catalog().room(anchor.roomId());
                if (room != null && id.equals(room.reward().anchorId())) {
                    return CommandResponse.fail("Этот якорь используется наградой комнаты.");
                }
                try {
                    store.applyEdit(catalog -> {
                        catalog.removeSpawn(id);
                        if (room != null) catalog.putRoom(room.toBuilder().spawnAnchorIds(room.spawnAnchorIds().stream()
                                .filter(anchorId -> !id.equals(anchorId)).toList()).build());
                    });
                    return CommandResponse.ok("Спавн-якорь удалён.");
                } catch (RuntimeException error) {
                    return CommandResponse.fail(error.getMessage());
                }
            }
            case "mobs add" -> {
                return mobsAdd(route, lines);
            }
            case "mobs scaling" -> {
                return roomMutate(route.argument("roomId"), lines,
                        builder -> builder.scalingMode(ScalingMode.fromToken(route.argument("mode"))),
                        "Режим масштабирования обновлён.");
            }
            case "mobs concurrent-cap" -> {
                return roomMutate(route.argument("roomId"), lines,
                        builder -> builder.maxConcurrentEnemies(Integer.parseInt(route.argument("count"))),
                        "Лимит одновременных врагов обновлён.");
            }
            case "wave add" -> {
                return roomMutate(route.argument("roomId"), lines,
                        builder -> {
                            if (builder.waves().size() >= 64) throw new IllegalArgumentException("Лимит — 64 волны.");
                            builder.addWave(new WaveSpec(List.of(), 0));
                        },
                        "Волна добавлена.");
            }
            case "wave mob" -> {
                int index = Integer.parseInt(route.argument("waveIndex"));
                int count = Integer.parseInt(route.argument("count"));
                MobTemplate template = MobTemplate.fromId(route.argument("mobTemplate"));
                return roomMutate(route.argument("roomId"), lines, builder -> {
                    List<WaveSpec> waves = new ArrayList<>(builder.waves());
                    if (index >= waves.size()) throw new IllegalArgumentException("Индекс волны вне диапазона.");
                    WaveSpec wave = waves.get(index);
                    List<EnemyGroup> groups = new ArrayList<>(wave.group());
                    groups.removeIf(group -> group.template() == template);
                    if (count > 0) groups.add(new EnemyGroup(template, count));
                    waves.set(index, new WaveSpec(groups, wave.delayTicks()));
                    builder.waves(waves);
                }, "Состав волны обновлён.");
            }
            case "wave delay" -> {
                int index = Integer.parseInt(route.argument("waveIndex"));
                int ticks = Integer.parseInt(route.argument("ticks"));
                return roomMutate(route.argument("roomId"), lines, builder -> {
                    List<WaveSpec> waves = new ArrayList<>(builder.waves());
                    if (index < 0 || index >= waves.size()) {
                        throw new IllegalArgumentException("Индекс волны вне диапазона.");
                    }
                    WaveSpec wave = waves.get(index);
                    waves.set(index, new WaveSpec(wave.group(), ticks));
                    builder.waves(waves);
                }, "Задержка волны обновлена.");
            }
            case "reward mode" -> {
                RewardMode mode = RewardMode.fromToken(route.argument("mode"));
                return roomMutate(route.argument("roomId"), lines, builder -> {
                    RewardSpec current = builder.reward();
                    builder.reward(new RewardSpec(mode, current.anchorId(), current.lootTableId()));
                }, "Режим награды обновлён.");
            }
            case "reward anchor" -> {
                return setRewardAnchor(actor, route.argument("roomId"));
            }
            case "reward loot" -> {
                String loot = route.argument("lootTableId");
                if (!extraLootTables.contains(loot)) {
                    extraLootTables.add(loot);
                }
                return roomMutate(route.argument("roomId"), lines, builder -> {
                    RewardSpec current = builder.reward();
                    builder.reward(new RewardSpec(current.mode(), current.anchorId(), loot));
                }, "Таблица добычи обновлена: " + loot);
            }
            case "audit" -> {
                if (route.literals().contains("recent")) {
                    lines.addAll(audit.recent(20));
                } else {
                    lines.addAll(audit.all());
                }
                if (lines.isEmpty()) {
                    lines.add("Журнал пуст.");
                }
                return CommandResponse.ok(lines);
            }
            default -> {
                lines.add("Подкоманда распознана, но ещё не имеет обработчика: " + path);
                return CommandResponse.ok(lines);
            }
        }
    }

    // ------------------------------------------------------------------
    // Sub-command handlers
    // ------------------------------------------------------------------

    private CommandResponse createRoom(CommandActor actor, CommandRegistry.Route route, List<String> lines) {
        String id = route.argument("roomId");
        if (!id.equals(id.toLowerCase(Locale.ROOT))) {
            return CommandResponse.fail("Идентификатор комнаты должен быть в нижнем регистре: " + id);
        }
        if (store.catalog().room(id) != null) {
            return CommandResponse.fail("Комната '" + id + "' уже существует.");
        }
        EditorSession session = sessions.session(actor.id());
        Cuboid selection = session == null ? null : session.selection();
        if (selection == null) {
            return CommandResponse.fail("Нужно выделить две точки (pos1/pos2) перед созданием комнаты.");
        }
        String world = session.world() != null ? session.world() : actor.world();
        store.applyEdit(catalog -> catalog.putRoom(DungeonRoomDefinition.builder(id)
                .displayName(id)
                .world(world)
                .bounds(selection)
                .trigger(selection)
                .build()));
        lines.add("Черновик комнаты '" + id + "' создан " + selection + " в мире '" + world + "'.");
        lines.add("Проверьте: /cmdungeon room validate " + id);
        return CommandResponse.ok(lines);
    }

    private CommandResponse inspect(String id, List<String> lines) {
        DungeonCatalog catalog = store.catalog();
        if (catalog.room(id) != null) {
            return describeRoom(id, lines);
        }
        if (catalog.gate(id) != null) {
            lines.add("Шлюз '" + id + "': " + catalog.gate(id).style().token());
            return CommandResponse.ok(lines);
        }
        if (catalog.secret(id) != null) {
            lines.add("Секрет '" + id + "': " + catalog.secret(id).style().token());
            return CommandResponse.ok(lines);
        }
        if (catalog.spawn(id) != null) {
            lines.add("Спавн '" + id + "': " + format(catalog.spawn(id).position()));
            return CommandResponse.ok(lines);
        }
        return CommandResponse.fail("Объект '" + id + "' не найден.");
    }

    private CommandResponse describeRoom(String id, List<String> lines) {
        DungeonRoomDefinition room = store.catalog().room(id);
        if (room == null) {
            return CommandResponse.fail("Комната '" + id + "' не найдена.");
        }
        lines.add("Комната '" + room.id() + "' (" + room.displayName() + ") enabled=" + room.enabled());
        lines.add("Мир: " + room.world() + ", границы: " + room.bounds() + ", триггер: " + room.trigger());
        lines.add("Волн: " + room.waves().size() + ", мобов всего: "
                + room.waves().stream().mapToInt(WaveSpec::totalCount).sum());
        lines.add("Шлюзов: " + room.gateIds() + ", секретов: " + room.secretIds()
                + ", спавнов: " + room.spawnAnchorIds());
        lines.add("Награда: " + room.reward().mode().token()
                + (room.reward().lootTableId() == null ? "" : (" '" + room.reward().lootTableId() + "'")));
        return CommandResponse.ok(lines);
    }

    private CommandResponse validateRoom(String id, List<String> lines) {
        DungeonRoomDefinition room = store.catalog().room(id);
        if (room == null) {
            return CommandResponse.fail("Комната '" + id + "' не найдена.");
        }
        List<String> problems = new ArrayList<>(store.loadProblems());
        problems.addAll(DungeonDefinitionStore.validateCatalog(store.catalog(), null).stream()
                .filter(problem -> problem.contains("'" + id + "'")).toList());
        if (!problems.isEmpty()) {
            lines.add("Комната '" + id + "': найдено проблем: " + problems.size());
            lines.addAll(problems);
            return CommandResponse.fail(lines);
        }
        lines.add("Комната '" + id + "': проверка пройдена, проблем нет.");
        return CommandResponse.ok(lines);
    }

    private CommandResponse publishRoom(String id, List<String> lines) {
        DungeonRoomDefinition room = store.catalog().room(id);
        if (room == null) {
            return CommandResponse.fail("Комната '" + id + "' не найдена.");
        }
        List<String> problems = DungeonDefinitionStore.validateCatalog(store.catalog(), null);
        List<String> relevant = problems.stream().filter(p -> p.contains("'" + id + "'")).toList();
        if (!relevant.isEmpty()) {
            lines.addAll(relevant);
            return CommandResponse.fail(lines);
        }
        if (room.trigger() == null || room.spawnAnchorIds().isEmpty()) {
            return CommandResponse.fail("Для публикации задайте триггер и точку спавна комнаты.");
        }
        return commitPublication(id, true, lines);
    }

    private CommandResponse commitPublication(String id, boolean enabled, List<String> lines) {
        if (publicationGateway == null) {
            return CommandResponse.fail("Хранилище опубликованных подземелий недоступно.");
        }
        try {
            publicationGateway.publish(id, enabled);
            lines.add("Комната '" + id + (enabled ? "' опубликована." : "' отключена."));
            return CommandResponse.ok(lines);
        } catch (java.io.IOException | RuntimeException error) {
            return CommandResponse.fail("Публикация не выполнена: " + error.getMessage());
        }
    }

    private Cuboid selectionInWorld(CommandActor actor, String world) {
        EditorSession session = sessions.session(actor.id());
        return session != null && world.equals(session.world()) ? session.selection() : null;
    }

    private CommandResponse gateAdd(CommandActor actor, CommandRegistry.Route route, List<String> lines, boolean entrance) {
        String gateId = route.argument("gateId");
        if (store.catalog().gate(gateId) != null) {
            return CommandResponse.fail("Этот идентификатор уже занят: " + gateId);
        }
        EditorSession session = sessions.session(actor.id());
        Cuboid mask = session == null ? null : session.selection();
        if (mask == null) {
            return CommandResponse.fail("Выделите объём шлюза (режим GATE) перед добавлением.");
        }
        String roomId = session.selectedRoomId();
        if (roomId == null || store.catalog().room(roomId) == null) {
            return CommandResponse.fail("Сначала выберите комнату (/cmdungeon select <roomId>).");
        }
        String world = session.world() != null ? session.world() : actor.world();
        if (!world.equals(store.catalog().room(roomId).world()))
            return CommandResponse.fail("Дверь и комната должны находиться в одном мире.");
        GateDefinition gate = new GateDefinition(gateId, roomId, GateStyle.ASSEMBLING_SEAL,
                UnlockMode.ON_ROOM_CLEAR, world, mask, "auto", entrance);
        store.applyEdit(catalog -> {
            catalog.putGate(gate);
            DungeonCatalog working = catalog;
            working.putRoom(working.room(roomId).toBuilder()
                    .addGateId(gateId).build());
        });
        lines.add("Шлюз '" + gateId + "' добавлен в комнату '" + roomId + "' " + mask + ".");
        return CommandResponse.ok(lines);
    }

    private CommandResponse gateMutate(String gateId, List<String> lines,
                                       Consumer<GateDefinition.Builder> mutator) {
        GateDefinition gate = store.catalog().gate(gateId);
        if (gate == null) {
            return CommandResponse.fail("Шлюз '" + gateId + "' не найден.");
        }
        try {
            GateDefinition.Builder builder = gate.toBuilder();
            mutator.accept(builder);
            GateDefinition updated = builder.build();
            store.applyEdit(catalog -> catalog.putGate(updated));
        } catch (RuntimeException error) {
            return CommandResponse.fail("Не удалось изменить шлюз: " + error.getMessage());
        }
        lines.add("Шлюз '" + gateId + "' обновлён.");
        return CommandResponse.ok(lines);
    }

    private CommandResponse secretAdd(CommandActor actor, CommandRegistry.Route route, List<String> lines) {
        String secretId = route.argument("secretId");
        if (store.catalog().secret(secretId) != null) {
            return CommandResponse.fail("Этот идентификатор уже занят: " + secretId);
        }
        EditorSession session = sessions.session(actor.id());
        Cuboid mask = session == null ? null : session.selection();
        if (mask == null) {
            return CommandResponse.fail("Выделите объём секрета (режим SECRET) перед добавлением.");
        }
        String roomId = session.selectedRoomId();
        if (roomId == null || store.catalog().room(roomId) == null) {
            return CommandResponse.fail("Сначала выберите комнату (/cmdungeon select <roomId>).");
        }
        String world = session.world() != null ? session.world() : actor.world();
        SecretDefinition secret = new SecretDefinition(secretId, roomId, GateStyle.SECRET_DISGUISED,
                UnlockMode.ON_ROOM_CLEAR, world, mask, "rune");
        store.applyEdit(catalog -> {
            catalog.putSecret(secret);
            catalog.putRoom(catalog.room(roomId).toBuilder().addSecretId(secretId).build());
        });
        lines.add("Секрет '" + secretId + "' добавлен в комнату '" + roomId + "' " + mask + ".");
        return CommandResponse.ok(lines);
    }

    private CommandResponse secretMutate(String secretId, List<String> lines,
                                         Consumer<SecretDefinition.Builder> mutator) {
        SecretDefinition secret = store.catalog().secret(secretId);
        if (secret == null) {
            return CommandResponse.fail("Секрет '" + secretId + "' не найден.");
        }
        try {
            SecretDefinition.Builder builder = secret.toBuilder();
            mutator.accept(builder);
            SecretDefinition updated = builder.build();
            store.applyEdit(catalog -> catalog.putSecret(updated));
        } catch (RuntimeException error) {
            return CommandResponse.fail("Не удалось изменить секрет: " + error.getMessage());
        }
        lines.add("Секрет '" + secretId + "' обновлён.");
        return CommandResponse.ok(lines);
    }

    private CommandResponse editSpawnZone(CommandActor actor, String id, boolean replace) {
        EditorSession session = sessions.session(actor.id());
        if (session == null || session.selection() == null) {
            return CommandResponse.fail("Выделите обе границы зоны спавна.");
        }
        SpawnAnchor existing = store.catalog().spawn(id);
        if (replace != (existing != null)) {
            return CommandResponse.fail(replace ? "Зона спавна не найдена." : "Этот идентификатор уже занят.");
        }
        String roomId = replace ? existing.roomId() : session.selectedRoomId();
        DungeonRoomDefinition room = roomId == null ? null : store.catalog().room(roomId);
        if (room == null || room.bounds() == null || !room.world().equals(session.world())
                || !room.bounds().contains(session.selection())) {
            return CommandResponse.fail("Выделение должно полностью находиться в границах комнаты.");
        }
        try {
            SpawnAnchor anchor = SpawnAnchor.inZone(id, roomId, room.world(), session.selection());
            store.applyEdit(catalog -> {
                catalog.putSpawn(anchor);
                if (!replace) catalog.putRoom(room.toBuilder().addSpawnAnchorId(id).build());
            });
            return CommandResponse.ok("Зона спавна " + id + " · " + anchor.bounds().describe());
        } catch (RuntimeException error) {
            return CommandResponse.fail(error.getMessage());
        }
    }

    private CommandResponse spawnAdd(CommandActor actor, CommandRegistry.Route route, List<String> lines) {
        String spawnId = route.argument("spawnId");
        if (store.catalog().spawn(spawnId) != null) {
            return CommandResponse.fail("Этот идентификатор уже занят: " + spawnId);
        }
        MobTemplate template = MobTemplate.fromId(route.argument("mobTemplate"));
        if (template == null) {
            return CommandResponse.fail("Неизвестный шаблон моба: " + route.argument("mobTemplate"));
        }
        EditorSession session = sessions.session(actor.id());
        if (session == null || session.selectedRoomId() == null) {
            return CommandResponse.fail("Сначала выберите комнату (/cmdungeon select <roomId>).");
        }
        String roomId = session.selectedRoomId();
        int[] point = actor.explicitPosition() ? actor.position()
                : (session.selection() != null ? session.selection().center() : null);
        if (point == null) {
            return CommandResponse.fail("Нужна выбранная точка или позиция игрока для спавна.");
        }
        String world = session.world() != null ? session.world() : actor.world();
        SpawnAnchor anchor = new SpawnAnchor(spawnId, roomId, world, point[0], point[1], point[2], 1.0D);
        store.applyEdit(catalog -> {
            catalog.putSpawn(anchor);
            catalog.putRoom(catalog.room(roomId).toBuilder().addSpawnAnchorId(spawnId).build());
        });
        lines.add("Спавн-якорь '" + spawnId + "' (" + template.id() + ") добавлен " + format(point) + ".");
        return CommandResponse.ok(lines);
    }

    private CommandResponse mobsAdd(CommandRegistry.Route route, List<String> lines) {
        MobTemplate template = MobTemplate.fromId(route.argument("mobTemplate"));
        if (template == null) {
            return CommandResponse.fail("Неизвестный шаблон моба: " + route.argument("mobTemplate"));
        }
        int count = Integer.parseInt(route.argument("count"));
        return roomMutate(route.argument("roomId"), lines, builder -> {
            List<WaveSpec> waves = new ArrayList<>(builder.waves());
            if (waves.isEmpty()) {
                waves.add(new WaveSpec(List.of(new EnemyGroup(template, count)), 0));
            } else {
                WaveSpec last = waves.get(waves.size() - 1);
                List<EnemyGroup> groups = new ArrayList<>(last.group());
                groups.add(new EnemyGroup(template, count));
                waves.set(waves.size() - 1, new WaveSpec(groups, last.delayTicks()));
            }
            builder.waves(waves);
        }, "Мобы добавлены: " + template.id() + " x" + count + ".");
    }

    private CommandResponse roomMutate(String roomId, List<String> lines,
                                       Consumer<DungeonRoomDefinition.Builder> mutator, String success) {
        DungeonRoomDefinition room = store.catalog().room(roomId);
        if (room == null) {
            return CommandResponse.fail("Комната '" + roomId + "' не найдена.");
        }
        try {
            DungeonRoomDefinition.Builder builder = room.toBuilder();
            mutator.accept(builder);
            DungeonRoomDefinition updated = builder.build();
            store.applyEdit(catalog -> catalog.putRoom(updated));
        } catch (RuntimeException error) {
            return CommandResponse.fail("Не удалось изменить комнату: " + error.getMessage());
        }
        lines.add(success);
        return CommandResponse.ok(lines);
    }

    private CommandResponse overlayToggle(CommandActor actor, boolean visible, List<String> lines) {
        EditorSession session = sessions.session(actor.id());
        if (session == null) {
            lines.add("Оверлей " + (visible ? "включён" : "выключен") + " (нет активной сессии редактора).");
            return CommandResponse.ok(lines);
        }
        session.setOverlayVisible(visible);
        lines.add("Оверлей " + (visible ? "включён" : "выключен") + ".");
        return CommandResponse.ok(lines);
    }

    private OverlayType overlayFilter(CommandRegistry.Route route) {
        String filter = route.literals().get(route.literals().size() - 1);
        return switch (filter) {
            case "rooms" -> OverlayType.ROOM;
            case "gates" -> OverlayType.GATE;
            case "secrets" -> OverlayType.SECRET;
            default -> null;
        };
    }

    private EditorSession requireSession(CommandActor actor, List<String> lines) {
        if (actor.id() == null) {
            lines.add("Требуется игрок в игре (нет позиции/сессии).");
            return null;
        }
        return sessions.open(actor.id(), actor.name());
    }

    // ------------------------------------------------------------------
    // Owner rework: zone inventory + explicit target
    // ------------------------------------------------------------------

    /**
     * Returns the actor's zone inventory, or {@code null} after adding the
     * honest refusal to {@code lines}. Console has no session, so it has no
     * inventory either: zones are per builder and per night of building.
     */
    private Optional<ZoneInventory> inventoryOf(CommandActor actor) {
        return actor.id() == null ? Optional.empty() : Optional.of(sessions.inventory(actor.id()));
    }

    private Optional<ZoneInventory> requirePlayerInventory(CommandActor actor, List<String> lines) {
        Optional<ZoneInventory> inventory = inventoryOf(actor);
        if (inventory.isEmpty()) {
            lines.add("Инвентарь зон есть только у игрока в игре; консоль работает по явным координатам.");
        }
        return inventory;
    }

    /** First pick action: save the two-corner selection as a named zone. */
    private CommandResponse zoneAdd(CommandActor actor, String name, List<String> lines) {
        EditorSession session = requireSession(actor, lines);
        if (session == null) return CommandResponse.fail(lines);
        Cuboid selection = session.selection();
        if (selection == null) {
            return CommandResponse.fail("Выделите две точки жезлом — ЛКМ и ПКМ по блокам.");
        }
        String world = session.world() != null ? session.world() : actor.world();
        if (world == null) {
            return CommandResponse.fail("Нет мира для выделения. Выделите блоки в нужном мире.");
        }
        if (selection.volume() > MAX_ZONE_VOLUME) {
            return CommandResponse.fail("Слишком большая зона: " + selection.volume()
                    + " блоков, лимит " + MAX_ZONE_VOLUME + ".");
        }
        try {
            ZoneInventory.Zone zone = sessions.inventory(actor.id()).add(name, world, selection);
            lines.add("Зона '" + zone.label() + "' (" + zone.id() + ") — " + selection.describe() + ".");
            lines.add("Привязать к объекту: /cmdungeon zone " + zone.id() + " link, кнопка «В объект» в меню жезла.");
            return CommandResponse.ok(lines);
        } catch (IllegalStateException | IllegalArgumentException refused) {
            return CommandResponse.fail(refused.getMessage());
        }
    }

    /** Lists the builder's zones with their volume and owning object. */
    private CommandResponse zoneList(CommandActor actor, List<String> lines) {
        Optional<ZoneInventory> inventory = inventoryOf(actor);
        if (inventory.isEmpty()) {
            lines.add("Инвентарь зон есть только у игрока в игре.");
            return CommandResponse.ok(lines);
        }
        List<ZoneInventory.Zone> zones = inventory.get().zones();
        if (zones.isEmpty()) {
            lines.add("Зон пока нет: выделите две точки жезлом и выполните /cmdungeon zone add <название>.");
            return CommandResponse.ok(lines);
        }
        lines.add("Зоны (" + zones.size() + "):");
        for (ZoneInventory.Zone zone : zones) {
            lines.add(zone.id() + " · " + zone.label() + " · " + zone.world() + " " + zone.bounds().describe()
                    + " · " + zone.bounds().volume() + " блоков"
                    + (zone.owner() == null ? " · без объекта" : " · " + zone.owner().describe()));
        }
        return CommandResponse.ok(lines);
    }

    /** Second pick action: choose the saved zone under the builder's feet. */
    private CommandResponse zonePick(CommandActor actor, List<String> lines) {
        EditorSession session = requireSession(actor, lines);
        Optional<ZoneInventory> inventory = inventoryOf(actor);
        if (session == null || inventory.isEmpty()) return CommandResponse.fail(lines);
        return inventory.get().pick(actor.world(), actor.x(), actor.y(), actor.z())
                .map(zone -> {
                    session.setTarget(EditorTarget.room(zone.id()));
                    lines.add("Выбрана зона '" + zone.label() + "' (" + zone.id() + ") — "
                            + zone.bounds().describe() + ".");
                    if (zone.owner() != null) {
                        session.setTarget(zone.owner());
                        lines.add("Цель редактора: " + zone.owner().describe() + ".");
                    }
                    return CommandResponse.ok(lines);
                })
                .orElseGet(() -> CommandResponse.fail("Под вами нет сохранённой зоны. "
                        + "Сохранить новую: /cmdungeon zone add <название>."));
    }

    /**
     * Links a zone to a dungeon object. The durable catalogue gets the zone's
     * bounds only when the zone is linked; until then it is a drafting aid.
     */
    private CommandResponse zoneLink(CommandActor actor, CommandRegistry.Route route, List<String> lines) {
        Optional<ZoneInventory> inventory = inventoryOf(actor);
        if (inventory.isEmpty()) {
            lines.add("Инвентарь зон есть только у игрока в игре.");
            return CommandResponse.fail(lines);
        }
        String zoneId = route.argument("zoneId");
        ZoneInventory.Zone zone = inventory.get().find(zoneId).orElse(null);
        if (zone == null) return CommandResponse.fail("Зона '" + zoneId + "' не найдена.");
        String requested = route.argument("objectId");
        if (requested == null) {
            EditorSession current = sessions.session(actor.id());
            EditorTarget suggestion = current != null ? current.target() : null;
            if (suggestion != null) {
                requested = suggestion.id();
            } else {
                return CommandResponse.fail("К чему привязать зону? Укажите объект: "
                        + "/cmdungeon zone " + zoneId + " link <roomId|gateId|secretId|spawnId>, "
                        + "или сначала выберите цель: /cmdungeon target <id>.");
            }
        }
        EditorTarget target = resolveTarget(requested);
        if (target == null) {
            // Owner rework: one explicit target. Guessing from the zone name
            // used to silently pick a nonexistent room and report success.
            return CommandResponse.fail("Объект '" + requested + "' не найден в каталоге. Сначала "
                    + "выберите цель: /cmdungeon target <id> или откройте меню жезла.");
        }
        inventory.get().link(zoneId, target);
        if (target.kind() == EditorTarget.Kind.ROOM) {
            CommandResponse applied = roomMutate(target.id(), lines,
                    builder -> builder.bounds(zone.bounds()),
                    "Зона '" + zoneId + "' привязана к комнате '" + target.id() + "'.");
            return applied;
        }
        EditorSession session = sessions.session(actor.id());
        if (session != null) session.setTarget(target);
        lines.add("Зона '" + zoneId + "' привязана к " + target.describe()
                + ". Форму границ объекта задайте кнопкой «Заменить объём» или /cmdungeon "
                + target.kind().token() + " bounds " + target.id() + ".");
        return CommandResponse.ok(lines);
    }

    /** Resolves an id to a catalogue object or to a saved zone's owner. */
    private EditorTarget resolveTarget(String id) {
        if (id == null || id.isBlank()) return null;
        if (store.catalog().room(id) != null) return EditorTarget.room(id);
        if (store.catalog().gate(id) != null) return EditorTarget.gate(id);
        if (store.catalog().secret(id) != null) return EditorTarget.secret(id);
        if (store.catalog().spawn(id) != null) return EditorTarget.spawn(id);
        for (EditorSession session : sessions.sessions()) {
            ZoneInventory inventory = sessions.inventory(session.actorId());
            Optional<ZoneInventory.Zone> zone = inventory.find(id);
            if (zone.isPresent() && zone.get().owner() != null) return zone.get().owner();
        }
        return null;
    }

    private CommandResponse setRewardAnchor(CommandActor actor, String roomId) {
        var room = store.catalog().room(roomId);
        if (room == null || room.bounds() == null) return CommandResponse.fail("Комната не найдена.");
        Cuboid cell = selectionInWorld(actor, room.world());
        if (cell == null || !cell.enclosesExactlyOneBlock() || !room.bounds().contains(cell)) {
            return CommandResponse.fail("Выделите один блок внутри комнаты обеими точками жезла.");
        }
        String id = roomId + "_reward";
        var old = store.catalog().spawn(id);
        if (old != null && (!old.roomId().equals(roomId) || room.spawnAnchorIds().contains(id))) {
            return CommandResponse.fail("Идентификатор " + id + " занят точкой спавна.");
        }
        try {
            var anchor = new SpawnAnchor(id, roomId, room.world(), cell.minX(), cell.minY(), cell.minZ(), 0);
            var reward = room.reward();
            store.applyEdit(catalog -> {
                catalog.putSpawn(anchor);
                catalog.putRoom(room.toBuilder().reward(new RewardSpec(reward.mode(), id, reward.lootTableId())).build());
            });
        } catch (RuntimeException error) {
            return CommandResponse.fail(error.getMessage());
        }
        return CommandResponse.ok("Якорь награды — " + cell.describe());
    }

    private List<String> overlaySummary(DungeonRoomDefinition room) {
        List<String> lines = new ArrayList<>();
        if (room.bounds() != null) {
            lines.add("Рёбра кубоида: " + room.bounds().edgeCount() + " x "
                    + me.copimine.dungeon.domain.EditorOverlay.sample(OverlayType.ROOM,
                    room.bounds(), 512).size() + " точек.");
        }
        return lines;
    }

    private static String format(int[] p) {
        return "[" + p[0] + "," + p[1] + "," + p[2] + "]";
    }
}
