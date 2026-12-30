package me.copimine.fabric.anticheat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;

/**
 * R113 Pure Java 25 mod/resourcepack/shaderpack/JVM/thread cheat signature engine.
 * Covers global & CIS Fabric/Forge/ghost/injectable Minecraft cheats (1.20–26.4)
 * while maintaining zero false positives on legitimate optimization/QoL mods and CopiMine.
 *
 * Two-tier policy:
 *  - SEVERE_CHEAT: hacked clients, combat/movement cheats, ghost clients, injectors -> auto-ban
 *  - BLOCKED_MOD: unfair utility / X-Ray / automation mods -> kick with clear Russian message
 */
public final class BlacklistRules {
    public enum Severity {
        CLEAN,
        BLOCKED_MOD,
        SEVERE_CHEAT
    }

    public record Finding(Severity severity, String code, String target, String detail) {
        public String encode() {
            String tag = severity == Severity.SEVERE_CHEAT ? "SEVERE" : "BLOCKED";
            return sanitize(tag) + "|" + sanitize(code) + "|" + sanitize(target) + "|" + sanitize(detail);
        }

        public static Finding decode(String raw) {
            if (raw == null || raw.isBlank()) return null;
            String[] parts = raw.split("\\|", 4);
            if (parts.length < 4) return null;
            Severity sev = "SEVERE".equals(parts[0]) ? Severity.SEVERE_CHEAT
                : ("BLOCKED".equals(parts[0]) ? Severity.BLOCKED_MOD : Severity.CLEAN);
            if (sev == Severity.CLEAN) return null;
            return new Finding(sev, parts[1], parts[2], parts[3]);
        }

        private static String sanitize(String s) {
            if (s == null) return "";
            return s.replace('|', '/').replace('\n', ' ').replace('\r', ' ').trim();
        }
    }

    private static final String[] SEVERE_CHEAT_PATTERNS = {
        // Major global Fabric / Anarchy / Utility hacked clients
        "meteor-client", "meteorclient", "meteor-rejects", "meteorplus", "meteorist",
        "trouserstreak", "higtools", "numbyhack", "glazeclient", "blackoutclient",
        "wurst", "wurstclient", "liquidbounce", "aristois", "bleachhack",
        "thunderhack", "catlean", "combatant", "fdpclient", "boze",
        "rusherhack", "futureclient", "mio-client", "mioclient", "shoreline",
        "phobos", "earthhack", "impactclient", "inertiaclient", "kamiblue",
        "lambdaclient", "salhack", "aresclient", "jexclient", "mathax",
        "coffeeclient", "cornos", "bedtrap", "saturnclient", "phoenixclient",
        "donutclient", "kryptonclient", "grimclient", "augustusclient", "riseclient",
        // Major CIS / Russian hacked clients (1.16–26.4 Fabric/Forge/Loaders)
        "nursultan", "expensive", "celestial", "excellentclient",
        "deltax", "deltaclient", "nurik", "haruka", "akrien", "richclient",
        "deadcode", "wildclient", "cortexclient", "rockstarclient", "evaware",
        "zenithclient", "wexside", "dimasik", "venusclient", "brizeclient",
        "troxill", "mincedclient", "nightclient", "litkaclient", "verist",
        "flugerclient", "monotonclient", "avalonclient", "exosware", "eternityclient",
        "relake", "dettex", "catlavan", "dreamcore", "lonygrief",
        "funtimebypass", "holyworldbypass", "grim-bypass", "grimbypass",
        "liquidbouncenextgen", "thunderhackrecode", "bepmine", "meteorrejects",
        "grimdisabler", "intavebypass", "polarbypass", "vulcanbypass", "vulcanclient",
        "glazehack", "kryptonhack", "wurst7",
        // Ghost clients & Injectable cheats
        "doomsday", "vapeclient", "vapelite", "vapev4", "driplite", "dripclient",
        "slinky", "prestigeclient", "phantomclient", "dreamclient", "entropyclient",
        "whiteoutclient", "ravenb+", "ravenbs", "ravenxd",
        "cwhack", "argonclient", "francium", "cheatutils",
        "hackedclient", "ghostclient",
        // Standalone blatant combat/movement/exploit cheat modules
        "killaura", "crystalaura", "anchoraura", "autototem", "autocrystal",
        "autoanchor", "autotrap", "holefiller", "doublehand", "elytratarget",
        "elytraswap", "macekill", "macehack", "maceauto", "maceraura",
        "autospear", "spearkill", "spearhack", "windchargehack", "crystalbot",
        "triggerbot", "autoclicker",
        "aimassist", "aimbot", "silentaim", "reachhack", "hitboxexpander",
        "hitboxes", "velocityhack", "antiknockback", "antivelocity", "backtrack", "fakelag",
        "blinkhack", "flyhack", "packetfly", "airjump", "highjump",
        "speedhack", "scaffoldhack", "timerhack", "nofallhack", "noslowhack",
        "elytrafly", "boatfly", "spiderhack", "stephack", "vclip",
        "criticalshack", "nuker", "fastbreak", "fastplace", "fastbow", "fastuse",
        "phasehack", "jesushack", "cheststealer", "invwalk", "invmove", "guimove",
        "anchormacro", "crystalmacro"
    };

    private static final String[] BLOCKED_MOD_PATTERNS = {
        "baritone", "seedcracker", "seedcrackerx", "seedmapper", "seedray",
        "advancedxray", "xray", "x-ray", "oreesp", "chestesp", "chestfinder",
        "storageesp", "entityesp", "playeresp", "playerradar", "blockesp",
        "mobesp", "holeesp", "tracers", "freecam",
        "litematica-printer", "litematicaprinter", "forgematica-printer",
        "easyplace-printer", "worlddownloader", "worldtools", "basefinder",
        "stashfinder", "newchunks", "cavefinder", "autofish", "automine",
        "autoarmor", "autotool", "autoeat", "autobuy"
    };

    private static final String[] RP_XRAY_PATTERNS = {
        "xray", "x-ray", "orefinder", "ore_finder", "ore finder",
        "transparentstone", "transparent stone", "seethrough", "see through",
        "wallhack", "cavefinder", "cave finder", "fullbright-xray",
        "рентген", "просвет руд", "просветруд", "алмазы сквозь", "руды сквозь",
        "прозрачный камень", "чит текстур"
    };

    private static final String[][] CHEAT_CLASS_PREFIXES = {
        {"meteordevelopment/meteorclient", "S"},
        {"meteordevelopment/orbit", "S"},
        {"anticope/rejects", "S"},
        {"io/github/racoondog/meteor", "S"},
        {"com/kassuk/blackout", "S"},
        {"com/glaze/", "S"},
        {"net/wurstclient", "S"},
        {"net/ccbluex/liquidbounce", "S"},
        {"me/deftware/", "S"},
        {"org/bleachhack", "S"},
        {"thunder/hack/", "S"},
        {"dev/boze/", "S"},
        {"org/rusherhack/", "S"},
        {"net/futureclient", "S"},
        {"me/earth/earthhack", "S"},
        {"com/kisman/", "S"},
        {"ru/nursultan", "S"},
        {"im/expensive", "S"},
        {"wtf/expensive", "S"},
        {"ru/expensive", "S"},
        {"ru/celestial", "S"},
        {"org/celestial", "S"},
        {"im/excellent", "S"},
        {"ru/akrien", "S"},
        {"ru/rockstar", "S"},
        {"im/evaware", "S"},
        {"ru/wexside", "S"},
        {"ru/dimasik", "S"},
        {"ru/minced", "S"},
        {"ru/venus", "S"},
        {"ru/brize", "S"},
        {"ru/troxill", "S"},
        {"me/zenith", "S"},
        {"wtf/dettex", "S"},
        {"com/doomsday", "S"},
        {"dev/doomsday", "S"},
        {"com/phantomclient", "S"},
        {"skid/krypton", "S"},
        {"dev/lvstrng/", "S"},
        {"com/zergatul/cheatutils", "S"},
        {"net/cwhack", "S"},
        {"dev/argon", "S"},
        {"me/prestige", "S"},
        {"com/shoreline", "S"},
        {"me/mio", "S"},
        {"com/catlean", "S"},
        {"net/fdpclient", "S"},
        {"net/kami", "S"},
        {"com/lambda", "S"},
        {"me/zeroeix", "S"},
        {"org/cornos", "S"},
        {"me/x150/coffee", "S"},
        {"net/impactclient", "S"},
        {"com/aresclient", "S"},
        {"me/jex/", "S"},
        {"me/mathax/", "S"},
        {"me/bedtrap/", "S"},
        {"com/phoenixclient", "S"},
        {"me/saturn/", "S"},
        {"baritone/", "B"},
        {"kaptainwutax/seedcracker", "B"},
        {"com/seedcracker", "B"},
        {"dev/xpple/seedmapper", "B"},
        {"com/seedmapper", "B"},
        {"net/xolt/freecam", "B"},
        {"io/github/eatmyvenom/litematicin", "B"},
        {"fi/dy/masa/litematica/printer", "B"},
        {"com/advancedxray", "B"},
        {"com/provismet/xray", "B"}
    };

    private static final String[][] CHEAT_CLASS_FILENAMES = {
        {"/killaura.class", "S"},
        {"/crystalaura.class", "S"},
        {"/anchoraura.class", "S"},
        {"/autototem.class", "S"},
        {"/autocrystal.class", "S"},
        {"/autoanchor.class", "S"},
        {"/autotrap.class", "S"},
        {"/triggerbot.class", "S"},
        {"/aimassist.class", "S"},
        {"/silentaim.class", "S"},
        {"/hitboxexpander.class", "S"},
        {"/velocityhack.class", "S"},
        {"/scaffoldhack.class", "S"},
        {"/flyhack.class", "S"},
        {"/packetfly.class", "S"},
        {"/elytrafly.class", "S"},
        {"/boatfly.class", "S"},
        {"/airjump.class", "S"},
        {"/highjump.class", "S"},
        {"/speedhack.class", "S"},
        {"/nofallhack.class", "S"},
        {"/noslow.class", "S"},
        {"/jesushack.class", "S"},
        {"/waterwalk.class", "S"},
        {"/spiderhack.class", "S"},
        {"/phasehack.class", "S"},
        {"/vclip.class", "S"},
        {"/timerhack.class", "S"},
        {"/criticals.class", "S"},
        {"/macekill.class", "S"},
        {"/macehack.class", "S"},
        {"/autospear.class", "S"},
        {"/grimdisabler.class", "S"},
        {"/fastbow.class", "S"},
        {"/fastuse.class", "S"},
        {"/antivelocity.class", "S"},
        {"/guimove.class", "S"},
        {"/elytratarget.class", "S"},
        {"/backtrack.class", "S"},
        {"/fakelag.class", "S"},
        {"/cheststealer.class", "S"},
        {"/invwalk.class", "S"},
        {"/invmove.class", "S"},
        {"/nuker.class", "S"},
        {"/fastbreak.class", "S"},
        {"/fastplace.class", "S"},
        {"/chestesp.class", "B"},
        {"/storageesp.class", "B"},
        {"/playeresp.class", "B"},
        {"/entityesp.class", "B"},
        {"/oreesp.class", "B"},
        {"/xraymodule.class", "B"},
        {"/freecammodule.class", "B"},
        {"/litematicaprinter.class", "B"},
        {"/seedcracker.class", "B"}
    };

    private static final String[][] BYTECODE_MARKERS = {
        {"meteordevelopment", "S"},
        {"wurstclient", "S"},
        {"liquidbounce", "S"},
        {"thunderhack", "S"},
        {"rusherhack", "S"},
        {"bleachhack", "S"},
        {"doomsdayclient", "S"},
        {"nursultan", "S"},
        {"expensiveclient", "S"},
        {"celestialclient", "S"},
        {"rockstarclient", "S"},
        {"evaware", "S"},
        {"wexside", "S"},
        {"catlean", "S"},
        {"phantomclient", "S"},
        {"prestigeclient", "S"},
        {"killaura", "S"},
        {"crystalaura", "S"},
        {"anchoraura", "S"},
        {"autototem", "S"},
        {"elytratarget", "S"},
        {"packetfly", "S"},
        {"cheststealer", "S"},
        {"seedcracker", "B"},
        {"chestesp", "B"},
        {"litematica-printer", "B"}
    };

    private static final String[] CHEAT_THREAD_MARKERS = {
        "meteorclient", "wurstclient", "liquidbounce", "thunderhack", "catlean",
        "rusherhack", "doomsday", "nursultan", "expensiveclient", "celestialclient",
        "rockstarclient", "evaware", "wexside", "phantomclient", "prestigeclient",
        "killaura", "crystalaura", "autoclicker"
    };

    private static final Set<String> ALLOWLIST_MOD_IDS = Set.of(
        "copimine_rift", "voicechat", "fabric-api", "fabric",
        "sodium", "lithium", "iris", "ferritecore", "immediatelyfast",
        "entityculling", "moreculling", "krypton", "modmenu", "appleskin",
        "jade", "emi", "rei", "roughlyenoughitems", "jei",
        "xaerominimap", "xaeroworldmap", "journeymap", "litematica",
        "malilib", "cloth-config", "cloth-config2", "yet_another_config_lib_v3",
        "fabric-language-kotlin", "zoomify", "continuity",
        "entity_texture_features", "entity_model_features",
        "reeses-sodium-options", "sodium-extra", "indium", "plasmovoice",
        "emotecraft", "skinlayers3d", "notenoughanimations", "betterf3",
        "distanthorizons", "c2me", "noisium", "scalablelux", "replaymod",
        "flashback", "viafabricplus", "spark", "dynamiclights", "lambdynlights"
    );

    private static final String[] KNOWN_CHEAT_CLASSES = {
        "meteordevelopment.meteorclient.MeteorClient",
        "net.wurstclient.WurstClient",
        "net.wurstclient.WurstInitializer",
        "net.ccbluex.liquidbounce.LiquidBounce",
        "me.deftware.client.framework.FrameworkConstants",
        "org.bleachhack.BleachHack",
        "thunder.hack.ThunderHack",
        "dev.boze.api.BozeInstance",
        "org.rusherhack.client.api.RusherHackAPI",
        "net.futureclient.client.Future",
        "me.earth.earthhack.impl.Earthhack",
        "ru.nursultan.Nursultan",
        "im.expensive.Expensive",
        "wtf.expensive.Expensive",
        "ru.celestial.Celestial",
        "org.celestial.Celestial",
        "im.excellent.Excellent",
        "ru.akrien.Akrien",
        "ru.rockstar.Rockstar",
        "im.evaware.EvaWare",
        "ru.wexside.WexSide",
        "ru.dimasik.Dimasik",
        "ru.minced.Minced",
        "ru.venus.Venus",
        "ru.brize.Brize",
        "wtf.dettex.Dettex",
        "me.zenith.Zenith",
        "com.doomsday.Doomsday",
        "com.phantomclient.Phantom",
        "com.kassuk.blackout.BlackOut",
        "skid.krypton.Krypton",
        "dev.lvstrng.argon.Argon",
        "com.zergatul.cheatutils.CheatUtils",
        "net.cwhack.CwHack",
        "dev.argon.Argon",
        "me.prestige.Prestige",
        "com.shoreline.client.Shoreline",
        "me.mio.client.Mio",
        "com.catlean.CatLean",
        "net.fdpclient.FDPClient",
        "net.impactclient.Impact",
        "baritone.api.BaritoneAPI",
        "kaptainwutax.seedcrackerX.SeedCracker",
        "kaptainwutax.seedcracker.SeedCracker",
        "dev.xpple.seedmapper.SeedMapper",
        "net.xolt.freecam.Freecam",
        "com.advancedxray.XRayMod",
        "io.github.eatmyvenom.litematicin.LitematicaMixinMod"
    };

    private static final String[] FORBIDDEN_RP_EXTS = {".jar", ".dll", ".exe", ".class", ".so", ".dylib"};
    public static final String[] FORBIDDEN_MOD_EXEC_EXTS = {".dll", ".exe", ".class", ".so", ".dylib"};
    public static final String[] DANGEROUS_ENV_VARS = {
        "JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "IBM_JAVA_OPTIONS"
    };
    private static final String[] DANGEROUS_JVM_PREFIXES = {
        "-javaagent", "-agentlib", "-agentpath", "-xbootclasspath",
        "-xrunjdwp", "-djava.system.class.loader", "--patch-module"
    };
    private static final Set<String> XRAY_MODEL_FILES = Set.of(
        "assets/minecraft/models/block/stone.json",
        "assets/minecraft/models/block/deepslate.json",
        "assets/minecraft/models/block/netherrack.json",
        "assets/minecraft/models/block/dirt.json",
        "assets/minecraft/models/block/tuff.json",
        "assets/minecraft/models/block/andesite.json",
        "assets/minecraft/models/block/diorite.json",
        "assets/minecraft/models/block/granite.json",
        "assets/minecraft/models/block/end_stone.json",
        "assets/minecraft/models/block/blackstone.json",
        "assets/minecraft/models/block/basalt.json"
    );
    private static final Set<String> XRAY_BLOCKSTATE_FILES = Set.of(
        "assets/minecraft/blockstates/stone.json",
        "assets/minecraft/blockstates/deepslate.json",
        "assets/minecraft/blockstates/netherrack.json",
        "assets/minecraft/blockstates/end_stone.json"
    );
    private static final Set<String> XRAY_TEXTURE_FILES = Set.of(
        "assets/minecraft/textures/block/stone.png",
        "assets/minecraft/textures/block/deepslate.png",
        "assets/minecraft/textures/block/netherrack.png",
        "assets/minecraft/textures/block/end_stone.png",
        "assets/minecraft/textures/block/tuff.png"
    );

    private static final int MAX_ZIP_ENTRIES = 20_000;
    private static final int MAX_NESTED_BYTES = 32 * 1024 * 1024;
    private static final int MAX_NESTED_DEPTH = 2;
    private static final int MAX_MIXIN_FILES = 16;
    private static final int MAX_BYTECODE_CLASSES = 24;
    private static final int MAX_BYTECODE_BYTES = 64 * 1024;

    private BlacklistRules() {}

    public static List<String> knownCheatClassNames() {
        return List.of(KNOWN_CHEAT_CLASSES);
    }

    public static boolean isAllowlistedModId(String id) {
        return id != null && ALLOWLIST_MOD_IDS.contains(id.trim().toLowerCase(Locale.ROOT));
    }

    static String normalize(String s) {
        if (s == null || s.isEmpty()) return "";
        String lower = s.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (c == '-' || c == '_' || c == '.' || c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '/' || c == '\\') {
                continue;
            }
            sb.append(switch (c) {
                case '0' -> 'o';
                case '1' -> 'i';
                case '3' -> 'e';
                case '4' -> 'a';
                case '5' -> 's';
                case '7' -> 't';
                default -> c;
            });
        }
        return sb.toString();
    }

    public static Finding matchText(String raw, String code, String target) {
        if (raw == null || raw.isBlank()) return null;
        String low = raw.toLowerCase(Locale.ROOT);
        String norm = normalize(raw);
        for (String pat : SEVERE_CHEAT_PATTERNS) {
            String pn = normalize(pat);
            if (low.contains(pat) || (!pn.isEmpty() && norm.contains(pn))) {
                return new Finding(Severity.SEVERE_CHEAT, code, target, pat);
            }
        }
        for (String pat : BLOCKED_MOD_PATTERNS) {
            String pn = normalize(pat);
            String checkLow = low;
            String checkNorm = norm;
            if ("xray".equals(pn)) {
                checkLow = low.replace("antixray", "").replace("anti-xray", "").replace("anti_xray", "");
                checkNorm = norm.replace("antixray", "");
            }
            if (checkLow.contains(pat) || (!pn.isEmpty() && checkNorm.contains(pn))) {
                return new Finding(Severity.BLOCKED_MOD, code, target, pat);
            }
        }
        return null;
    }

    public static Finding matchThreadName(String threadName) {
        if (threadName == null || threadName.isBlank()) return null;
        String norm = normalize(threadName);
        for (String pat : CHEAT_THREAD_MARKERS) {
            if (norm.contains(pat)) {
                return new Finding(Severity.SEVERE_CHEAT, "CHEAT_THREAD", threadName, pat);
            }
        }
        return null;
    }

    public static String matchRpXrayText(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String low = raw.toLowerCase(Locale.ROOT);
        String norm = normalize(raw);
        for (String pat : RP_XRAY_PATTERNS) {
            String pn = normalize(pat);
            if (low.contains(pat) || (!pn.isEmpty() && norm.contains(pn))) {
                return pat;
            }
        }
        return null;
    }

    public static List<Finding> inspectJvmArgs(List<String> args) {
        if (args == null || args.isEmpty()) return List.of();
        List<Finding> out = new ArrayList<>();
        for (String arg : args) {
            if (arg == null) continue;
            String low = arg.trim().toLowerCase(Locale.ROOT);
            for (String pfx : DANGEROUS_JVM_PREFIXES) {
                if (low.startsWith(pfx)) {
                    out.add(new Finding(Severity.SEVERE_CHEAT, "JVM_AGENT", "jvm", pfx));
                    break;
                }
            }
        }
        return out;
    }

    public static List<Finding> inspectJar(Path jarPath) {
        if (jarPath == null || !Files.isRegularFile(jarPath)) return List.of();
        List<Finding> out = new ArrayList<>();
        String fname = jarPath.getFileName() == null ? jarPath.toString() : jarPath.getFileName().toString();
        Finding fnHit = matchText(fname, "MOD_FILENAME", fname);
        if (fnHit != null) {
            out.add(fnHit);
            return out;
        }
        try (InputStream in = Files.newInputStream(jarPath)) {
            inspectJarStream(in, fname, 0, out);
        } catch (IOException ignored) {
        }
        return out;
    }

    private static void inspectJarStream(InputStream in, String label, int depth, List<Finding> out) throws IOException {
        boolean allowlistedId = false;
        boolean hasFmj = false;
        boolean hasMixins = false;
        List<String> entrypointClasses = new ArrayList<>();
        List<byte[]> candidateBytes = new ArrayList<>();
        List<String> candidateNames = new ArrayList<>();
        List<String> mixinJsonContents = new ArrayList<>();
        List<String> mixinJsonNames = new ArrayList<>();

        int entries = 0;
        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null && entries < MAX_ZIP_ENTRIES) {
                entries++;
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                String low = name.toLowerCase(Locale.ROOT);

                if (low.equals("fabric.mod.json")) {
                    hasFmj = true;
                    String txt = new String(readCapped(zis, 256 * 1024), StandardCharsets.UTF_8);
                    try {
                        JsonElement el = JsonParser.parseString(txt);
                        if (el.isJsonObject()) {
                            JsonObject obj = el.getAsJsonObject();
                            String id = obj.has("id") && obj.get("id").isJsonPrimitive() ? obj.get("id").getAsString() : "";
                            allowlistedId = isAllowlistedModId(id);
                            Finding f = matchText(id, "MOD_ID", label);
                            if (f != null) out.add(f);
                            checkJsonFieldStrings(obj, "name", "MOD_NAME", label, out);
                            checkJsonFieldStrings(obj, "provides", "MOD_PROVIDES", label, out);
                            checkJsonFieldStrings(obj, "accessWidener", "MOD_AW", label, out);
                            if (obj.has("entrypoints")) {
                                List<String> eps = new ArrayList<>();
                                collectJsonStrings(obj.get("entrypoints"), eps);
                                for (String ep : eps) {
                                    Finding ef = matchText(ep, "MOD_ENTRYPOINT", label);
                                    if (ef != null) out.add(ef);
                                    String cls = ep.split("::")[0].trim().replace('.', '/').toLowerCase(Locale.ROOT);
                                    if (!cls.isEmpty()) entrypointClasses.add(cls + ".class");
                                }
                            }
                            if (obj.has("mixins")) {
                                hasMixins = true;
                                List<String> mxs = new ArrayList<>();
                                collectJsonStrings(obj.get("mixins"), mxs);
                                for (String mx : mxs) {
                                    Finding mf = mx.equals("copimine.guardian-giant-impact.client.mixins.json")
                                            ? null : matchText(mx, "MOD_MIXIN_NAME", label);
                                    if (mf != null) out.add(mf);
                                }
                            }
                            if (!allowlistedId) {
                                checkJsonFieldStrings(obj, "description", "MOD_DESC", label, out);
                                checkJsonFieldStrings(obj, "authors", "MOD_AUTHOR", label, out);
                                checkJsonFieldStrings(obj, "contact", "MOD_CONTACT", label, out);
                            }
                        }
                    } catch (RuntimeException ignored) {
                    }
                    continue;
                }

                if (low.equals("quilt.mod.json") || low.equals("meta-inf/mods.toml")
                        || low.equals("meta-inf/neoforge.mods.toml") || low.equals("mcmod.info")) {
                    if (!allowlistedId) {
                        String txt = new String(readCapped(zis, 128 * 1024), StandardCharsets.UTF_8);
                        Finding f = matchText(txt, "MOD_META", label);
                        if (f != null) out.add(f);
                    }
                    continue;
                }

                if (low.endsWith(".mixins.json") || (low.contains("mixins.") && low.endsWith(".json"))) {
                    hasMixins = true;
                    if (mixinJsonNames.size() < MAX_MIXIN_FILES) {
                        mixinJsonNames.add(name);
                        mixinJsonContents.add(new String(readCapped(zis, 64 * 1024), StandardCharsets.UTF_8));
                    }
                    continue;
                }

                if (depth < MAX_NESTED_DEPTH && low.endsWith(".jar")) {
                    Finding nf = matchText(name, "NESTED_JAR_NAME", label + "!" + name);
                    if (nf != null) out.add(nf);
                    byte[] nested = readCapped(zis, MAX_NESTED_BYTES);
                    if (nested.length > 0 && nested.length <= MAX_NESTED_BYTES) {
                        try {
                            inspectJarStream(new ByteArrayInputStream(nested), label + "!" + name, depth + 1, out);
                        } catch (IOException ignored) {
                        }
                    }
                    continue;
                }

                if (!low.endsWith(".class")) continue;

                for (String[] sig : CHEAT_CLASS_PREFIXES) {
                    if (low.contains(sig[0])) {
                        out.add(new Finding(sig[1].equals("S") ? Severity.SEVERE_CHEAT : Severity.BLOCKED_MOD,
                            "CLASS_PKG", label, sig[0]));
                        break;
                    }
                }
                String withSlash = low.startsWith("/") ? low : "/" + low;
                for (String[] sig : CHEAT_CLASS_FILENAMES) {
                    if (withSlash.endsWith(sig[0])) {
                        out.add(new Finding(sig[1].equals("S") ? Severity.SEVERE_CHEAT : Severity.BLOCKED_MOD,
                            "CLASS_MODULE", label, sig[0].substring(1)));
                        break;
                    }
                }

                if (!allowlistedId && candidateBytes.size() < MAX_BYTECODE_CLASSES) {
                    if (!hasFmj || low.contains("mixin") || entrypointClasses.contains(low)) {
                        candidateNames.add(name);
                        candidateBytes.add(readCapped(zis, MAX_BYTECODE_BYTES));
                    }
                }
            }
        }

        // Inspect collected mixin JSON files
        for (int i = 0; i < mixinJsonNames.size(); i++) {
            String mp = mixinJsonNames.get(i);
            String txt = mixinJsonContents.get(i);
            try {
                JsonElement el = JsonParser.parseString(txt);
                if (!el.isJsonObject()) continue;
                JsonObject obj = el.getAsJsonObject();
                if (obj.has("package") && obj.get("package").isJsonPrimitive()) {
                    String pkg = obj.get("package").getAsString();
                    String pkgPath = pkg.replace('.', '/').toLowerCase(Locale.ROOT);
                    for (String[] sig : CHEAT_CLASS_PREFIXES) {
                        String trimmed = sig[0].endsWith("/") ? sig[0].substring(0, sig[0].length() - 1) : sig[0];
                        if (pkgPath.contains(trimmed)) {
                            out.add(new Finding(sig[1].equals("S") ? Severity.SEVERE_CHEAT : Severity.BLOCKED_MOD,
                                "MIXIN_PKG", label + ":" + mp, sig[0]));
                        }
                    }
                    Finding pf = matchText(pkg, "MIXIN_PKG", label + ":" + mp);
                    if (pf != null) out.add(pf);
                }
                for (String key : new String[]{"mixins", "client", "server"}) {
                    if (obj.has(key) && obj.get(key).isJsonArray()) {
                        for (JsonElement item : obj.getAsJsonArray(key)) {
                            if (item.isJsonPrimitive()) {
                                Finding mf = matchText(item.getAsString(), "MIXIN_ENTRY", label + ":" + mp);
                                if (mf != null) out.add(mf);
                            }
                        }
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }

        // Bytecode ASCII marker scan on non-allowlisted mixin/entrypoint/headerless JARs
        if (!allowlistedId && (hasMixins || !hasFmj || !entrypointClasses.isEmpty())) {
            for (int i = 0; i < candidateBytes.size(); i++) {
                byte[] raw = candidateBytes.get(i);
                String cn = candidateNames.get(i);
                for (String[] marker : BYTECODE_MARKERS) {
                    if (containsAsciiCi(raw, marker[0].getBytes(StandardCharsets.US_ASCII))) {
                        out.add(new Finding(marker[1].equals("S") ? Severity.SEVERE_CHEAT : Severity.BLOCKED_MOD,
                            "BYTECODE_SIG", label + ":" + cn, marker[0]));
                        break;
                    }
                }
            }
        }
    }

    public static List<Finding> inspectResourcePack(Path path) {
        if (path == null || !Files.exists(path)) return List.of();
        List<Finding> out = new ArrayList<>();
        String fname = path.getFileName() == null ? path.toString() : path.getFileName().toString();
        String low = fname.toLowerCase(Locale.ROOT);

        if (Files.isRegularFile(path)) {
            for (String ext : FORBIDDEN_RP_EXTS) {
                if (low.endsWith(ext)) {
                    out.add(new Finding(Severity.SEVERE_CHEAT, "RP_EXEC", fname, ext));
                    return out;
                }
            }
            String xHit = matchRpXrayText(fname);
            if (xHit != null) {
                out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_NAME", fname, xHit));
            }
            try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(path))) {
                ZipEntry entry;
                int count = 0;
                while ((entry = zis.getNextEntry()) != null && count < MAX_ZIP_ENTRIES) {
                    count++;
                    if (entry.isDirectory()) continue;
                    String ename = entry.getName().replace('\\', '/');
                    String elow = ename.toLowerCase(Locale.ROOT);
                    for (String ext : FORBIDDEN_RP_EXTS) {
                        if (elow.endsWith(ext)) {
                            out.add(new Finding(Severity.SEVERE_CHEAT, "RP_INNER_EXEC", fname, ename));
                            break;
                        }
                    }
                    if (elow.equals("pack.mcmeta")) {
                        String raw = new String(readCapped(zis, 64 * 1024), StandardCharsets.UTF_8);
                        inspectPackMcmeta(raw, fname, out);
                    } else if (XRAY_MODEL_FILES.contains(elow)) {
                        String raw = new String(readCapped(zis, 64 * 1024), StandardCharsets.UTF_8);
                        if (isXrayModelJson(raw)) {
                            out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_MODEL", fname, elow));
                        }
                    } else if (XRAY_BLOCKSTATE_FILES.contains(elow)) {
                        String raw = new String(readCapped(zis, 64 * 1024), StandardCharsets.UTF_8);
                        if (isXrayBlockstateJson(raw)) {
                            out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_STATE", fname, elow));
                        }
                    } else if (XRAY_TEXTURE_FILES.contains(elow)) {
                        byte[] imgBytes = readCapped(zis, 256 * 1024);
                        if (isMostlyTransparentPng(imgBytes)) {
                            out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_TEXTURE", fname, elow));
                        }
                    }
                }
            } catch (IOException ignored) {
            }
            return out;
        }

        if (Files.isDirectory(path)) {
            String xHit = matchRpXrayText(fname);
            if (xHit != null) {
                out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_NAME", fname, xHit));
            }
            Path mcmeta = path.resolve("pack.mcmeta");
            if (Files.isRegularFile(mcmeta)) {
                try {
                    inspectPackMcmeta(Files.readString(mcmeta, StandardCharsets.UTF_8), fname, out);
                } catch (IOException ignored) {
                }
            }
            for (String m : XRAY_MODEL_FILES) {
                Path mp = path.resolve(m);
                if (Files.isRegularFile(mp)) {
                    try {
                        if (isXrayModelJson(Files.readString(mp, StandardCharsets.UTF_8))) {
                            out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_MODEL", fname, m));
                        }
                    } catch (IOException ignored) {
                    }
                }
            }
            for (String bs : XRAY_BLOCKSTATE_FILES) {
                Path bp = path.resolve(bs);
                if (Files.isRegularFile(bp)) {
                    try {
                        if (isXrayBlockstateJson(Files.readString(bp, StandardCharsets.UTF_8))) {
                            out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_STATE", fname, bs));
                        }
                    } catch (IOException ignored) {
                    }
                }
            }
            for (String t : XRAY_TEXTURE_FILES) {
                Path tp = path.resolve(t);
                if (Files.isRegularFile(tp)) {
                    try {
                        if (isMostlyTransparentPng(Files.readAllBytes(tp))) {
                            out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_TEXTURE", fname, t));
                        }
                    } catch (IOException ignored) {
                    }
                }
            }
            try (Stream<Path> walk = Files.walk(path, 3)) {
                walk.filter(Files::isRegularFile).forEach(f -> {
                    String fl = f.getFileName().toString().toLowerCase(Locale.ROOT);
                    for (String ext : FORBIDDEN_RP_EXTS) {
                        if (fl.endsWith(ext)) {
                            out.add(new Finding(Severity.SEVERE_CHEAT, "RP_INNER_EXEC", fname, fl));
                            break;
                        }
                    }
                });
            } catch (IOException ignored) {
            }
        }
        return out;
    }

    public static List<Finding> inspectShaderPack(Path path) {
        if (path == null || !Files.exists(path)) return List.of();
        List<Finding> out = new ArrayList<>();
        String fname = path.getFileName() == null ? path.toString() : path.getFileName().toString();
        String low = fname.toLowerCase(Locale.ROOT);
        for (String ext : FORBIDDEN_RP_EXTS) {
            if (low.endsWith(ext)) {
                out.add(new Finding(Severity.SEVERE_CHEAT, "SHADER_EXEC", fname, ext));
                return out;
            }
        }
        String xHit = matchRpXrayText(fname);
        if (xHit != null) {
            out.add(new Finding(Severity.BLOCKED_MOD, "SHADER_XRAY", fname, xHit));
        }
        return out;
    }

    private static void inspectPackMcmeta(String raw, String packName, List<Finding> out) {
        try {
            JsonElement el = JsonParser.parseString(raw);
            if (!el.isJsonObject()) return;
            JsonObject pack = el.getAsJsonObject().getAsJsonObject("pack");
            if (pack == null || !pack.has("description")) return;
            List<String> strs = new ArrayList<>();
            collectJsonStrings(pack.get("description"), strs);
            for (String s : strs) {
                String hit = matchRpXrayText(s);
                if (hit != null) {
                    out.add(new Finding(Severity.BLOCKED_MOD, "RP_XRAY_META", packName, hit));
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    static boolean isXrayModelJson(String raw) {
        try {
            JsonElement el = JsonParser.parseString(raw);
            if (!el.isJsonObject()) return false;
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("elements") && obj.get("elements").isJsonArray()) {
                return obj.getAsJsonArray("elements").isEmpty();
            }
            return !obj.has("parent");
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean isXrayBlockstateJson(String raw) {
        try {
            JsonElement el = JsonParser.parseString(raw);
            if (!el.isJsonObject()) return false;
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("variants") && obj.get("variants").isJsonObject()) {
                JsonObject vars = obj.getAsJsonObject("variants");
                if (vars.size() == 0) return true;
                List<String> strs = new ArrayList<>();
                collectJsonStrings(vars, strs);
                for (String s : strs) {
                    String l = s.toLowerCase(Locale.ROOT);
                    if (l.contains("empty") || l.contains("air") || l.contains("xray") || l.contains("invisible")) {
                        return true;
                    }
                }
            }
            return false;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean isMostlyTransparentPng(byte[] bytes) {
        if (bytes == null || bytes.length < 33) return false;
        try {
            var img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null || !img.getColorModel().hasAlpha()) return false;
            int w = img.getWidth();
            int h = img.getHeight();
            long total = (long) w * h;
            if (total <= 0 || total > 1_048_576) return false;
            long transparent = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int alpha = (img.getRGB(x, y) >>> 24) & 0xFF;
                    if (alpha < 32) transparent++;
                }
            }
            return transparent * 2 >= total;
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    private static void checkJsonFieldStrings(JsonObject obj, String field, String code, String label, List<Finding> out) {
        if (!obj.has(field)) return;
        List<String> strs = new ArrayList<>();
        collectJsonStrings(obj.get(field), strs);
        for (String s : strs) {
            Finding f = matchText(s, code, label);
            if (f != null) out.add(f);
        }
    }

    private static void collectJsonStrings(JsonElement el, List<String> out) {
        if (el == null || el.isJsonNull()) return;
        if (el.isJsonPrimitive()) {
            if (el.getAsJsonPrimitive().isString()) out.add(el.getAsString());
        } else if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            for (JsonElement item : arr) collectJsonStrings(item, out);
        } else if (el.isJsonObject()) {
            for (var e : el.getAsJsonObject().entrySet()) collectJsonStrings(e.getValue(), out);
        }
    }

    private static byte[] readCapped(InputStream in, int maxBytes) throws IOException {
        byte[] buf = new byte[Math.min(8192, maxBytes)];
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int remaining = maxBytes;
        while (remaining > 0) {
            int n = in.read(buf, 0, Math.min(buf.length, remaining));
            if (n < 0) break;
            out.write(buf, 0, n);
            remaining -= n;
        }
        return out.toByteArray();
    }

    private static boolean containsAsciiCi(byte[] haystack, byte[] needleLower) {
        if (needleLower.length == 0 || haystack.length < needleLower.length) return false;
        int last = haystack.length - needleLower.length;
        for (int i = 0; i <= last; i++) {
            boolean ok = true;
            for (int j = 0; j < needleLower.length; j++) {
                byte b = haystack[i + j];
                if (b >= 'A' && b <= 'Z') b = (byte) (b + 32);
                if (b != needleLower[j]) {
                    ok = false;
                    break;
                }
            }
            if (ok) return true;
        }
        return false;
    }

    public static String sha256Hex(Path path) {
        if (path == null || !Files.isRegularFile(path)) return "";
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(path)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    md.update(buf, 0, n);
                }
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception ex) {
            return "";
        }
    }

    public static List<Finding> deduplicate(List<Finding> findings) {
        if (findings.isEmpty()) return Collections.emptyList();
        var seen = new java.util.LinkedHashSet<String>();
        List<Finding> out = new ArrayList<>();
        for (Finding f : findings) {
            String key = f.encode();
            if (seen.add(key)) {
                out.add(f);
                if (out.size() >= 64) break;
            }
        }
        return out;
    }
}
