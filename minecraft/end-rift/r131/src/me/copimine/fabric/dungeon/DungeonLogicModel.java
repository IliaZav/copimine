package me.copimine.fabric.dungeon;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.*;

/**
 * R131 Pure-Java Data Model, Presets, Labels, and Validator for the CopiMine Visual Dungeon Logic Editor.
 * Supports standalone (unlinked) triggers as well as rich multi-condition logical wiring:
 *  - 6 Logic Combinators: ALL (AND), ANY (OR), NOT_ALL (NAND), NONE (NOR), AT_LEAST_N, SEQUENCE (ordered)
 *  - 14 Condition Types with per-condition NOT negation
 *  - 16 Action Types (including deactivation actions for HOLD/TOGGLE modes)
 *  - Persistent/Runtime Dungeon Flags (integer counters & boolean switches)
 *  - Live runtime evaluation states and graph validation (broken targets, unlinked notices, cycle checks)
 */
public final class DungeonLogicModel {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();

    private DungeonLogicModel() {}

    public static final String[] TARGET_KINDS = {
        "NONE", "GATE", "ROOM", "WAVE", "SPAWN", "SECRET", "TRIGGER", "CHECKPOINT", "EXIT", "MUSIC", "EVENT"
    };
    public static final String[] TARGET_KIND_LABELS = {
        "Свободный (подключить позже)", "Ворота (GATE)", "Комната (ROOM)", "Волна (WAVE)",
        "Спавн (SPAWN)", "Тайник (SECRET)", "Другой триггер (цепочка)", "Чекпоинт (CHECKPOINT)",
        "Выход (EXIT)", "Музыка (MUSIC)", "Ивент Разлома"
    };

    public static final String[] MODES = {"ONCE", "REPEAT", "TOGGLE", "HOLD", "RESET_ON_EMPTY"};
    public static final String[] MODE_LABELS = {
        "Одноразовый (1 раз)", "Многоразовый (с откатом)", "Переключатель (Вкл/Выкл)",
        "Удержание (пока условия верны)", "Сброс когда зона пуста"
    };

    public static final String[] LOGIC_OPS = {"ALL", "ANY", "AT_LEAST_N", "SEQUENCE", "NOT_ALL", "NONE"};
    public static final String[] LOGIC_OP_LABELS = {
        "И — все условия", "ИЛИ — хотя бы одно", "Минимум N условий",
        "Порядок (1 → 2 → 3)", "И-НЕ (не все сразу)", "НИ ОДНОГО (инверсия)"
    };

    public static final String[] COND_TYPES = {
        "PLAYER_ENTER", "PLAYER_STAY", "PLAYER_LEAVE", "PLAYER_COUNT",
        "HAS_ITEM", "BLOCK_INTERACT", "REDSTONE_POWER", "MOBS_CLEARED",
        "TRIGGER_ACTIVE", "FLAG_EQUALS", "GATE_STATE", "BOSS_PHASE",
        "TIME_OF_DAY", "PLAYER_STATE"
    };
    public static final String[] COND_LABELS = {
        "Игрок в области (вход)", "Удержание области (сек)", "Все вышли из области", "Число игроков в области",
        "Есть предмет / ключ", "ПКМ по блоку в области", "Редстоун-сигнал", "Мобы в зоне зачищены",
        "Другой триггер активен", "Логический флаг данжа", "Состояние ворот", "Этап ивента Разлома",
        "Время суток", "Состояние игрока (присед/HP)"
    };
    public static final String[] COND_HINTS = {
        "Срабатывает, когда в области находится хотя бы N игроков.",
        "Игроки должны непрерывно находиться в области N секунд.",
        "Срабатывает, когда внутри области не остаётся игроков.",
        "Проверяет количество игроков в зоне от N до M.",
        "Игрок в зоне имеет указанный предмет/артефакт (можно забрать).",
        "Игрок нажал ПКМ по блоку внутри зоны (рычаг, кнопка, алтарь).",
        "Внутри области есть редстоун-сигнал силой не ниже N.",
        "В выбранной комнате/волне осталось <= N живых враждебных мобов.",
        "Выбранный другой триггер сейчас активен или уже сработал.",
        "Сравнивает логический флаг данжа (==, !=, >=, <=, >, <).",
        "Проверяет, открыты или закрыты выбранные ворота.",
        "Проверяет текущую волну или фазу босса ивента Разлома.",
        "Проверяет время суток: день, ночь, рассвет или закат.",
        "Игрок в зоне присел (sneaking), ниже N HP или имеет эффект."
    };

    public static final String[] ACTION_TYPES = {
        "GATE_OPEN", "GATE_CLOSE", "GATE_TOGGLE",
        "ZONE_ENABLE", "ZONE_DISABLE",
        "TRIGGER_FIRE", "TRIGGER_RESET",
        "FLAG_SET", "FLAG_ADD",
        "MESSAGE_TITLE", "PLAY_SOUND", "PARTICLES",
        "TELEPORT_ZONE", "SPAWN_MOBS", "GIVE_EFFECT", "EVENT_COMMAND"
    };
    public static final String[] ACTION_LABELS = {
        "Открыть ворота", "Закрыть ворота", "Переключить ворота",
        "Включить зону", "Выключить зону",
        "Запустить триггер (цепочка)", "Сбросить триггер",
        "Задать флаг (= N)", "Изменить флаг (+/- N)",
        "Сообщение / Заголовок", "Проиграть звук", "Вспышка частиц",
        "Телепортировать в зону", "Заспавнить мобов", "Выдать эффект игрокам", "Команда Разлома / маршрута"
    };

    public static final String[] SOUND_PRESETS = {
        "gate_open", "gate_close", "bell", "warden_pulse", "portal", "anvil", "levelup", "amethyst", "alarm", "thunder"
    };
    public static final String[] SOUND_LABELS = {
        "Скрежет открытия ворот", "Удар закрытия ворот", "Колокол тревоги", "Пульс Разлома",
        "Шёпот портала", "Тяжёлый лязг", "Успех / Разгадка", "Звон аметиста", "Сирена Хранителя", "Гром вдалеке"
    };

    public static final String[] PARTICLE_PRESETS = {"portal", "flame", "soul_flame", "redstone", "enchant", "smoke", "flash"};
    public static final String[] PARTICLE_LABELS = {"Портал (фиол.)", "Пламя", "Пламя душ", "Искры редстоуна", "Руны", "Тёмный дым", "Вспышка света"};

    public static final String[] MOB_PRESETS = {
        "minecraft:zombie", "minecraft:skeleton", "minecraft:wither_skeleton",
        "minecraft:vindicator", "minecraft:pillager", "minecraft:blaze",
        "minecraft:spider", "minecraft:enderman", "minecraft:breeze", "minecraft:bogged"
    };
    public static final String[] MOB_LABELS = {
        "Зомби", "Скелет", "Визер-скелет", "Поборник", "Разбойник", "Ифрит", "Паук", "Эндермен", "Вихрь", "Болотник"
    };

    public static final String[] EFFECT_PRESETS = {
        "speed", "strength", "regeneration", "resistance", "night_vision", "darkness", "slowness", "glowing", "levitation"
    };
    public static final String[] EFFECT_LABELS = {
        "Скорость", "Сила", "Регенерация", "Сопротивление", "Ночное зрение", "Тьма", "Замедление", "Свечение", "Левитация"
    };

    public static final String[] PRESET_IDS = {
        "entry_close_gate", "clear_open_gate", "puzzle_and_gate",
        "key_open_gate", "redstone_toggle", "hold_plate_party", "standalone_sensor"
    };
    public static final String[] PRESET_LABELS = {
        "Вход игрока → Закрыть ворота",
        "Зачистка комнаты → Открыть ворота",
        "Головоломка (И + флаг/триггеры) → Открыть",
        "Ключ-предмет + ПКМ → Открыть проход",
        "Редстоун / Рычаг → Переключить ворота",
        "Удержание зоны (3с, 2+ игр.) → Открыть",
        "Свободный датчик (подключу позже)"
    };

    public static final class ConditionSpec {
        public String type = "PLAYER_ENTER";
        public boolean negated = false;
        public String targetKey = "";
        public String paramText = "";
        public int paramInt = 1;
        public int paramInt2 = 0;
        public boolean consume = false;

        public ConditionSpec() {}

        public ConditionSpec(String type, boolean negated, String targetKey, String paramText, int paramInt, int paramInt2, boolean consume) {
            this.type = safe(type, "PLAYER_ENTER");
            this.negated = negated;
            this.targetKey = safe(targetKey, "");
            this.paramText = safe(paramText, "");
            this.paramInt = paramInt;
            this.paramInt2 = paramInt2;
            this.consume = consume;
        }

        public ConditionSpec copy() {
            return new ConditionSpec(type, negated, targetKey, paramText, paramInt, paramInt2, consume);
        }

        public String summary() {
            String prefix = negated ? "НЕ (" : "";
            String suffix = negated ? ")" : "";
            String core = switch (safe(type, "PLAYER_ENTER")) {
                case "PLAYER_ENTER" -> "Игрок в зоне (≥ " + Math.max(1, paramInt) + ")";
                case "PLAYER_STAY" -> "Удержание " + Math.max(1, paramInt) + " с (≥ " + Math.max(1, paramInt2 == 0 ? 1 : paramInt2) + " игр.)";
                case "PLAYER_LEAVE" -> "Зона пуста (все вышли)";
                case "PLAYER_COUNT" -> "Игроков: " + Math.max(1, paramInt) + (paramInt2 > 0 ? "–" + paramInt2 : "+");
                case "HAS_ITEM" -> "Предмет: " + (paramText.isEmpty() ? "не выбран" : shortId(paramText)) + " ×" + Math.max(1, paramInt) + (consume ? " [забрать]" : "");
                case "BLOCK_INTERACT" -> "ПКМ по блоку" + (paramText.isEmpty() ? " (любой)" : " (" + shortId(paramText) + ")");
                case "REDSTONE_POWER" -> "Редстоун ≥ " + Math.clamp(paramInt, 1, 15);
                case "MOBS_CLEARED" -> "Зачистка " + (targetKey.isEmpty() ? "этой зоны" : targetKey) + " (живых ≤ " + Math.max(0, paramInt) + ")";
                case "TRIGGER_ACTIVE" -> "Триггер " + (targetKey.isEmpty() ? "не выбран" : targetKey) + " активен";
                case "FLAG_EQUALS" -> "Флаг «" + (paramText.isEmpty() ? "?" : paramText) + "» " + (targetKey.isEmpty() ? "==" : targetKey) + " " + paramInt;
                case "GATE_STATE" -> "Ворота " + (targetKey.isEmpty() ? "?" : targetKey) + (paramInt == 0 ? " открыты" : " закрыты");
                case "BOSS_PHASE" -> "Разлом: " + (paramText.isEmpty() ? "активен" : paramText);
                case "TIME_OF_DAY" -> "Время суток: " + (paramText.isEmpty() ? "night" : paramText);
                case "PLAYER_STATE" -> "Игрок: " + (paramText.isEmpty() ? "sneaking" : paramText) + (paramInt > 0 ? " (" + paramInt + ")" : "");
                default -> type;
            };
            return prefix + core + suffix;
        }
    }

    public static final class ActionSpec {
        public String type = "GATE_OPEN";
        public String targetKey = "";
        public String paramText = "";
        public int paramInt = 0;
        public int paramInt2 = 0;

        public ActionSpec() {}

        public ActionSpec(String type, String targetKey, String paramText, int paramInt, int paramInt2) {
            this.type = safe(type, "GATE_OPEN");
            this.targetKey = safe(targetKey, "");
            this.paramText = safe(paramText, "");
            this.paramInt = paramInt;
            this.paramInt2 = paramInt2;
        }

        public ActionSpec copy() {
            return new ActionSpec(type, targetKey, paramText, paramInt, paramInt2);
        }

        public String summary() {
            return switch (safe(type, "GATE_OPEN")) {
                case "GATE_OPEN" -> "Открыть ворота: " + (targetKey.isEmpty() ? "не выбраны" : targetKey);
                case "GATE_CLOSE" -> "Закрыть ворота: " + (targetKey.isEmpty() ? "не выбраны" : targetKey);
                case "GATE_TOGGLE" -> "Перекл. ворота: " + (targetKey.isEmpty() ? "не выбраны" : targetKey);
                case "ZONE_ENABLE" -> "Включить зону: " + (targetKey.isEmpty() ? "?" : targetKey);
                case "ZONE_DISABLE" -> "Выключить зону: " + (targetKey.isEmpty() ? "?" : targetKey);
                case "TRIGGER_FIRE" -> "Запустить триггер: " + (targetKey.isEmpty() ? "?" : targetKey);
                case "TRIGGER_RESET" -> "Сбросить триггер: " + (targetKey.isEmpty() ? "?" : targetKey);
                case "FLAG_SET" -> "Флаг «" + (paramText.isEmpty() ? "?" : paramText) + "» = " + paramInt;
                case "FLAG_ADD" -> "Флаг «" + (paramText.isEmpty() ? "?" : paramText) + "» " + (paramInt >= 0 ? "+" : "") + paramInt;
                case "MESSAGE_TITLE" -> (targetKey.isEmpty() ? "title" : targetKey) + ": «" + clip(paramText, 24) + "»";
                case "PLAY_SOUND" -> "Звук: " + labelOf(SOUND_PRESETS, SOUND_LABELS, paramText);
                case "PARTICLES" -> "Частицы: " + labelOf(PARTICLE_PRESETS, PARTICLE_LABELS, paramText);
                case "TELEPORT_ZONE" -> "Телепорт в: " + (targetKey.isEmpty() ? "?" : targetKey);
                case "SPAWN_MOBS" -> "Спавн " + labelOf(MOB_PRESETS, MOB_LABELS, paramText) + " ×" + Math.max(1, paramInt) + " → " + (targetKey.isEmpty() ? "здесь" : targetKey);
                case "GIVE_EFFECT" -> "Эффект " + labelOf(EFFECT_PRESETS, EFFECT_LABELS, paramText) + " (" + Math.max(1, paramInt) + "с)";
                case "EVENT_COMMAND" -> "Разлом: " + (paramText.isEmpty() ? "?" : paramText);
                default -> type;
            };
        }
    }

    public static final class TriggerSpec {
        public String areaKey = "";
        public String label = "";
        public String targetKind = "NONE";
        public String targetAreaKey = "";
        public String mode = "ONCE";
        public String logicOp = "ALL";
        public int minCount = 2;
        public boolean resetOnWrongOrder = false;
        public int delayTicks = 0;
        public int cooldownTicks = 20;
        public boolean enabled = true;
        public List<ConditionSpec> conditions = new ArrayList<>();
        public List<ActionSpec> actions = new ArrayList<>();
        public List<ActionSpec> deactivateActions = new ArrayList<>();

        public TriggerSpec() {}

        public TriggerSpec(String areaKey) {
            this.areaKey = safe(areaKey, "");
        }

        public TriggerSpec copy() {
            TriggerSpec c = new TriggerSpec(areaKey);
            c.label = label;
            c.targetKind = targetKind;
            c.targetAreaKey = targetAreaKey;
            c.mode = mode;
            c.logicOp = logicOp;
            c.minCount = minCount;
            c.resetOnWrongOrder = resetOnWrongOrder;
            c.delayTicks = delayTicks;
            c.cooldownTicks = cooldownTicks;
            c.enabled = enabled;
            for (var cond : conditions) c.conditions.add(cond.copy());
            for (var act : actions) c.actions.add(act.copy());
            for (var dact : deactivateActions) c.deactivateActions.add(dact.copy());
            return c;
        }

        public boolean isStandalone() {
            return ("NONE".equalsIgnoreCase(targetKind) || targetAreaKey == null || targetAreaKey.isEmpty())
                && actions.isEmpty();
        }

        public void sanitize() {
            areaKey = safe(areaKey, "").toUpperCase(Locale.ROOT);
            label = clip(safe(label, ""), 64);
            targetKind = safe(targetKind, "NONE").toUpperCase(Locale.ROOT);
            targetAreaKey = safe(targetAreaKey, "").toUpperCase(Locale.ROOT);
            if ("NONE".equals(targetKind)) targetAreaKey = "";
            mode = safe(mode, "ONCE").toUpperCase(Locale.ROOT);
            logicOp = safe(logicOp, "ALL").toUpperCase(Locale.ROOT);
            minCount = Math.clamp(minCount, 1, 16);
            delayTicks = Math.clamp(delayTicks, 0, 2400);
            cooldownTicks = Math.clamp(cooldownTicks, 0, 12000);
            if (conditions == null) conditions = new ArrayList<>();
            if (actions == null) actions = new ArrayList<>();
            if (deactivateActions == null) deactivateActions = new ArrayList<>();
            if (conditions.size() > 16) conditions = new ArrayList<>(conditions.subList(0, 16));
            if (actions.size() > 16) actions = new ArrayList<>(actions.subList(0, 16));
            if (deactivateActions.size() > 8) deactivateActions = new ArrayList<>(deactivateActions.subList(0, 8));
        }
    }

    public static final class ZoneMeta {
        public String areaKey = "";
        public String title = "";
        public String tag = "";
        public String notes = "";
        public String musicTrack = "";

        public ZoneMeta() {}
        public ZoneMeta(String areaKey) { this.areaKey = safe(areaKey, ""); }
        public ZoneMeta copy() {
            ZoneMeta m = new ZoneMeta(areaKey);
            m.title = title; m.tag = tag; m.notes = notes; m.musicTrack = musicTrack;
            return m;
        }
    }

    public static final class RuntimeTriggerState {
        public String areaKey = "";
        public String status = "IDLE"; // IDLE, ARMED, DELAY, ACTIVE, FIRED, COOLDOWN, DISABLED
        public boolean activeNow = false;
        public int firedCount = 0;
        public int delayRemainTicks = 0;
        public int cooldownRemainTicks = 0;
        public int sequenceStep = 0;
        public int conditionMask = 0;
        public String detail = "";

        public RuntimeTriggerState() {}
        public RuntimeTriggerState(String areaKey) { this.areaKey = areaKey; }
    }

    public static final class ValidationIssue {
        public String severity = "INFO"; // ERROR, WARN, INFO
        public String areaKey = "";
        public String message = "";

        public ValidationIssue() {}
        public ValidationIssue(String severity, String areaKey, String message) {
            this.severity = severity;
            this.areaKey = areaKey;
            this.message = message;
        }
    }

    /** Persistent file schema: config/copimine/dungeon_logic.json */
    public static final class StoreData {
        public int schema = 1;
        public Map<String, TriggerSpec> triggers = new LinkedHashMap<>();
        public Map<String, ZoneMeta> meta = new LinkedHashMap<>();
        public Map<String, Integer> defaultFlags = new LinkedHashMap<>();
    }

    /** Live S2C sync snapshot sent to BuilderScreen. */
    public static final class SyncPayload {
        public Map<String, TriggerSpec> triggers = new LinkedHashMap<>();
        public Map<String, ZoneMeta> meta = new LinkedHashMap<>();
        public Map<String, RuntimeTriggerState> runtime = new LinkedHashMap<>();
        public Map<String, Integer> flags = new LinkedHashMap<>();
        public Map<String, Integer> defaultFlags = new LinkedHashMap<>();
        public List<ValidationIssue> issues = new ArrayList<>();
        public Map<String, String> areaCenters = new LinkedHashMap<>(); // "KIND.name" -> "x,y,z"
    }

    /** Applies one of the built-in quick templates to a TriggerSpec without losing its areaKey. */
    public static TriggerSpec buildPreset(String areaKey, String presetId, String targetGateOrRoom) {
        TriggerSpec spec = new TriggerSpec(areaKey);
        String tgt = safe(targetGateOrRoom, "").toUpperCase(Locale.ROOT);
        switch (safe(presetId, "standalone_sensor")) {
            case "entry_close_gate" -> {
                spec.label = "Захлопнуть ворота при входе";
                spec.targetKind = tgt.startsWith("GATE.") ? "GATE" : "NONE";
                spec.targetAreaKey = tgt.startsWith("GATE.") ? tgt : "";
                spec.mode = "ONCE";
                spec.logicOp = "ALL";
                spec.conditions.add(new ConditionSpec("PLAYER_ENTER", false, "", "", 1, 0, false));
                if (!spec.targetAreaKey.isEmpty()) spec.actions.add(new ActionSpec("GATE_CLOSE", spec.targetAreaKey, "", 0, 0));
                spec.actions.add(new ActionSpec("PLAY_SOUND", "", "gate_close", 0, 0));
                spec.actions.add(new ActionSpec("MESSAGE_TITLE", "actionbar", "Путь назад закрыт!", 64, 0));
            }
            case "clear_open_gate" -> {
                spec.label = "Открыть после зачистки комнаты";
                spec.targetKind = tgt.startsWith("GATE.") ? "GATE" : tgt.startsWith("ROOM.") ? "ROOM" : "NONE";
                spec.targetAreaKey = tgt;
                spec.mode = "ONCE";
                spec.logicOp = "ALL";
                spec.conditions.add(new ConditionSpec("MOBS_CLEARED", false, tgt.startsWith("ROOM.") ? tgt : "", "", 0, 0, false));
                if (tgt.startsWith("GATE.")) spec.actions.add(new ActionSpec("GATE_OPEN", tgt, "", 0, 0));
                spec.actions.add(new ActionSpec("PLAY_SOUND", "", "gate_open", 0, 0));
                spec.actions.add(new ActionSpec("MESSAGE_TITLE", "title", "Путь открыт!", 64, 0));
            }
            case "puzzle_and_gate" -> {
                spec.label = "Головоломка (все условия И)";
                spec.targetKind = tgt.startsWith("GATE.") ? "GATE" : "NONE";
                spec.targetAreaKey = tgt.startsWith("GATE.") ? tgt : "";
                spec.mode = "ONCE";
                spec.logicOp = "ALL";
                spec.conditions.add(new ConditionSpec("FLAG_EQUALS", false, ">=", "puzzle_seals", 3, 0, false));
                if (!spec.targetAreaKey.isEmpty()) spec.actions.add(new ActionSpec("GATE_OPEN", spec.targetAreaKey, "", 0, 0));
                spec.actions.add(new ActionSpec("PLAY_SOUND", "", "levelup", 0, 0));
                spec.actions.add(new ActionSpec("PARTICLES", "", "enchant", 0, 0));
            }
            case "key_open_gate" -> {
                spec.label = "Ключ-предмет открывает проход";
                spec.targetKind = tgt.startsWith("GATE.") ? "GATE" : "NONE";
                spec.targetAreaKey = tgt.startsWith("GATE.") ? tgt : "";
                spec.mode = "ONCE";
                spec.logicOp = "ALL";
                spec.conditions.add(new ConditionSpec("BLOCK_INTERACT", false, "", "", 1, 0, false));
                spec.conditions.add(new ConditionSpec("HAS_ITEM", false, "", "minecraft:tripwire_hook", 1, 0, true));
                if (!spec.targetAreaKey.isEmpty()) spec.actions.add(new ActionSpec("GATE_OPEN", spec.targetAreaKey, "", 0, 0));
                spec.actions.add(new ActionSpec("PLAY_SOUND", "", "gate_open", 0, 0));
                spec.actions.add(new ActionSpec("MESSAGE_TITLE", "actionbar", "Замок открыт ключом", 32, 0));
            }
            case "redstone_toggle" -> {
                spec.label = "Редстоун переключает ворота";
                spec.targetKind = tgt.startsWith("GATE.") ? "GATE" : "NONE";
                spec.targetAreaKey = tgt.startsWith("GATE.") ? tgt : "";
                spec.mode = "HOLD";
                spec.logicOp = "ALL";
                spec.conditions.add(new ConditionSpec("REDSTONE_POWER", false, "", "", 1, 0, false));
                if (!spec.targetAreaKey.isEmpty()) {
                    spec.actions.add(new ActionSpec("GATE_OPEN", spec.targetAreaKey, "", 0, 0));
                    spec.deactivateActions.add(new ActionSpec("GATE_CLOSE", spec.targetAreaKey, "", 0, 0));
                }
                spec.actions.add(new ActionSpec("PLAY_SOUND", "", "gate_open", 0, 0));
            }
            case "hold_plate_party" -> {
                spec.label = "Удержание группой (3с, 2+ игр.)";
                spec.targetKind = tgt.startsWith("GATE.") ? "GATE" : "NONE";
                spec.targetAreaKey = tgt.startsWith("GATE.") ? tgt : "";
                spec.mode = "ONCE";
                spec.logicOp = "ALL";
                spec.conditions.add(new ConditionSpec("PLAYER_STAY", false, "", "", 3, 2, false));
                if (!spec.targetAreaKey.isEmpty()) spec.actions.add(new ActionSpec("GATE_OPEN", spec.targetAreaKey, "", 0, 0));
                spec.actions.add(new ActionSpec("PLAY_SOUND", "", "amethyst", 0, 0));
                spec.actions.add(new ActionSpec("PARTICLES", "", "portal", 0, 0));
            }
            default -> {
                spec.label = "Свободный триггер";
                spec.targetKind = "NONE";
                spec.targetAreaKey = "";
                spec.mode = "REPEAT";
                spec.logicOp = "ALL";
                spec.conditions.add(new ConditionSpec("PLAYER_ENTER", false, "", "", 1, 0, false));
            }
        }
        spec.sanitize();
        return spec;
    }

    /** Validates all trigger rules against the live list of existing area keys (e.g. "GATE.boss_gate"). */
    public static List<ValidationIssue> validate(Set<String> existingAreaKeys, StoreData data) {
        List<ValidationIssue> out = new ArrayList<>();
        if (data == null || data.triggers == null) return out;
        Set<String> keys = new HashSet<>();
        for (String k : existingAreaKeys) keys.add(k.toUpperCase(Locale.ROOT));

        // 1. Standalone trigger reminders + broken target/condition/action references
        for (var entry : data.triggers.entrySet()) {
            String ak = entry.getKey().toUpperCase(Locale.ROOT);
            TriggerSpec spec = entry.getValue();
            if (spec == null) continue;
            if (!keys.contains(ak)) {
                out.add(new ValidationIssue("WARN", ak, "Логика привязана к удалённой области " + ak));
                continue;
            }
            if (!spec.targetAreaKey.isEmpty() && !keys.contains(spec.targetAreaKey.toUpperCase(Locale.ROOT))) {
                out.add(new ValidationIssue("ERROR", ak, "Целевая зона «" + spec.targetAreaKey + "» не существует"));
            }
            if (spec.isStandalone()) {
                out.add(new ValidationIssue("INFO", ak, "Свободный триггер — пока ни к чему не подключён"));
            }
            if (spec.conditions.isEmpty()) {
                out.add(new ValidationIssue("WARN", ak, "У триггера нет условий — сработает только по цепочке или ручному тесту"));
            }
            if ("AT_LEAST_N".equals(spec.logicOp) && spec.minCount > Math.max(1, spec.conditions.size())) {
                out.add(new ValidationIssue("WARN", ak, "Минимум N (" + spec.minCount + ") больше числа условий (" + spec.conditions.size() + ")"));
            }
            for (ConditionSpec c : spec.conditions) {
                if (("TRIGGER_ACTIVE".equals(c.type) || "GATE_STATE".equals(c.type) || "MOBS_CLEARED".equals(c.type))
                    && !c.targetKey.isEmpty() && !keys.contains(c.targetKey.toUpperCase(Locale.ROOT))) {
                    out.add(new ValidationIssue("ERROR", ak, "В условии указана несуществующая зона «" + c.targetKey + "»"));
                }
            }
            for (ActionSpec a : spec.actions) {
                if (("GATE_OPEN".equals(a.type) || "GATE_CLOSE".equals(a.type) || "GATE_TOGGLE".equals(a.type)
                    || "ZONE_ENABLE".equals(a.type) || "ZONE_DISABLE".equals(a.type)
                    || "TRIGGER_FIRE".equals(a.type) || "TRIGGER_RESET".equals(a.type) || "TELEPORT_ZONE".equals(a.type))
                    && !a.targetKey.isEmpty() && !keys.contains(a.targetKey.toUpperCase(Locale.ROOT))) {
                    out.add(new ValidationIssue("ERROR", ak, "В действии указана несуществующая зона «" + a.targetKey + "»"));
                }
                if ("TRIGGER_FIRE".equals(a.type) && ak.equalsIgnoreCase(a.targetKey)) {
                    out.add(new ValidationIssue("ERROR", ak, "Триггер запускает сам себя (бесконечный цикл)"));
                }
            }
        }

        // 2. Also surface TRIGGER areas in layout that don't have a TriggerSpec yet as friendly INFO
        for (String k : keys) {
            if (k.startsWith("TRIGGER.") && !data.triggers.containsKey(k)) {
                out.add(new ValidationIssue("INFO", k, "Новый триггер без логики — открой «Настройка ⚙» чтобы задать условия"));
            }
        }
        return out;
    }

    public static String labelOf(String[] keys, String[] labels, String key) {
        if (key == null) return labels.length > 0 ? labels[0] : "";
        for (int i = 0; i < keys.length && i < labels.length; i++) {
            if (keys[i].equalsIgnoreCase(key)) return labels[i];
        }
        return key.isEmpty() && labels.length > 0 ? labels[0] : key;
    }

    public static String shortId(String s) {
        if (s == null) return "";
        return s.startsWith("minecraft:") ? s.substring("minecraft:".length()) : s;
    }

    public static String safe(String s, String def) {
        return s == null ? def : s.trim();
    }

    public static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, Math.max(0, max - 1)) + "…";
    }
}
