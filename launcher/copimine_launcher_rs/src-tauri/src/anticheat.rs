use crate::console::DevConsole;
use notify::{Event, EventKind, RecommendedWatcher, RecursiveMode, Watcher};
use serde::Serialize;
use sha2::{Digest, Sha256, Sha512};
use std::collections::{HashMap, HashSet};
use std::fs::{self, File};
use std::io::{Cursor, Read, Seek};
use std::path::{Path, PathBuf};
use std::sync::mpsc::channel;
use std::sync::{Arc, Mutex};
use std::thread;
use zip::ZipArchive;

/// Severe hacked clients, combat/movement cheats, injectors (trigger auto-ban server-side).
pub const SEVERE_CHEAT_PATTERNS: &[&str] = &[
    "meteor-client",
    "meteorclient",
    "meteor-rejects",
    "meteorplus",
    "meteorist",
    "trouserstreak",
    "higtools",
    "numbyhack",
    "glazeclient",
    "blackoutclient",
    "wurst",
    "wurstclient",
    "liquidbounce",
    "aristois",
    "bleachhack",
    "thunderhack",
    "catlean",
    "combatant",
    "fdpclient",
    "boze",
    "rusherhack",
    "futureclient",
    "mio-client",
    "mioclient",
    "shoreline",
    "phobos",
    "earthhack",
    "impactclient",
    "inertiaclient",
    "kamiblue",
    "lambdaclient",
    "salhack",
    "aresclient",
    "jexclient",
    "mathax",
    "coffeeclient",
    "cornos",
    "bedtrap",
    "saturnclient",
    "phoenixclient",
    "donutclient",
    "kryptonclient",
    "grimclient",
    "augustusclient",
    "riseclient",
    "nursultan",
    "expensive",
    "celestial",
    "excellentclient",
    "deltax",
    "deltaclient",
    "nurik",
    "haruka",
    "akrien",
    "richclient",
    "deadcode",
    "wildclient",
    "cortexclient",
    "rockstarclient",
    "evaware",
    "zenithclient",
    "wexside",
    "dimasik",
    "venusclient",
    "brizeclient",
    "troxill",
    "mincedclient",
    "nightclient",
    "litkaclient",
    "verist",
    "flugerclient",
    "monotonclient",
    "avalonclient",
    "exosware",
    "eternityclient",
    "relake",
    "dettex",
    "catlavan",
    "dreamcore",
    "lonygrief",
    "funtimebypass",
    "holyworldbypass",
    "doomsday",
    "vapeclient",
    "vapelite",
    "vapev4",
    "driplite",
    "dripclient",
    "slinky",
    "prestigeclient",
    "phantomclient",
    "dreamclient",
    "entropyclient",
    "whiteoutclient",
    "ravenb+",
    "ravenbs",
    "ravenxd",
    "cwhack",
    "argonclient",
    "francium",
    "cheatutils",
    "hackedclient",
    "ghostclient",
    "grim-bypass",
    "grimbypass",
    "killaura",
    "crystalaura",
    "anchoraura",
    "autototem",
    "autocrystal",
    "autoanchor",
    "autotrap",
    "holefiller",
    "doublehand",
    "elytratarget",
    "elytraswap",
    "macekill",
    "macehack",
    "triggerbot",
    "autoclicker",
    "aimassist",
    "aimbot",
    "silentaim",
    "reachhack",
    "hitboxexpander",
    "hitboxes",
    "velocityhack",
    "antiknockback",
    "backtrack",
    "fakelag",
    "blinkhack",
    "flyhack",
    "packetfly",
    "airjump",
    "highjump",
    "speedhack",
    "scaffoldhack",
    "timerhack",
    "nofallhack",
    "noslowhack",
    "elytrafly",
    "boatfly",
    "spiderhack",
    "stephack",
    "vclip",
    "criticalshack",
    "nuker",
    "fastbreak",
    "fastplace",
    "phasehack",
    "jesushack",
    "cheststealer",
    "invwalk",
    "invmove",
    "guimove",
    "anchormacro",
    "crystalmacro",
];

/// Unfair utility / X-Ray / automation mods (block entry with clear Russian message).
pub const BLOCKED_MOD_PATTERNS: &[&str] = &[
    "baritone",
    "seedcracker",
    "seedcrackerx",
    "seedmapper",
    "seedray",
    "advancedxray",
    "xray",
    "x-ray",
    "oreesp",
    "chestesp",
    "chestfinder",
    "storageesp",
    "entityesp",
    "playeresp",
    "playerradar",
    "blockesp",
    "mobesp",
    "holeesp",
    "tracers",
    "freecam",
    "litematica-printer",
    "litematicaprinter",
    "forgematica-printer",
    "easyplace-printer",
    "worlddownloader",
    "worldtools",
    "basefinder",
    "stashfinder",
    "newchunks",
    "cavefinder",
    "autofish",
    "automine",
    "autoarmor",
    "autotool",
];

/// Resource pack X-Ray / Wallhack phrases checked in filename and pack.mcmeta description.
const RP_XRAY_PATTERNS: &[&str] = &[
    "xray",
    "x-ray",
    "orefinder",
    "ore_finder",
    "ore finder",
    "transparentstone",
    "transparent stone",
    "seethrough",
    "see through",
    "wallhack",
    "cavefinder",
    "cave finder",
    "рентген",
    "просвет руд",
    "просветруд",
    "алмазы сквозь",
    "руды сквозь",
];

/// Internal .class package path signatures -> (prefix, severity).
const CHEAT_CLASS_PREFIXES: &[(&str, &str)] = &[
    ("meteordevelopment/meteorclient", "severe"),
    ("meteordevelopment/orbit", "severe"),
    ("anticope/rejects", "severe"),
    ("net/wurstclient", "severe"),
    ("net/ccbluex/liquidbounce", "severe"),
    ("me/deftware/", "severe"),
    ("org/bleachhack", "severe"),
    ("thunder/hack/", "severe"),
    ("dev/boze/", "severe"),
    ("org/rusherhack/", "severe"),
    ("net/futureclient", "severe"),
    ("me/earth/earthhack", "severe"),
    ("com/kisman/", "severe"),
    ("ru/nursultan", "severe"),
    ("im/expensive", "severe"),
    ("wtf/expensive", "severe"),
    ("ru/expensive", "severe"),
    ("ru/celestial", "severe"),
    ("org/celestial", "severe"),
    ("im/excellent", "severe"),
    ("ru/akrien", "severe"),
    ("ru/rockstar", "severe"),
    ("im/evaware", "severe"),
    ("ru/wexside", "severe"),
    ("ru/dimasik", "severe"),
    ("ru/minced", "severe"),
    ("ru/venus", "severe"),
    ("ru/brize", "severe"),
    ("ru/troxill", "severe"),
    ("me/zenith", "severe"),
    ("wtf/dettex", "severe"),
    ("com/doomsday", "severe"),
    ("dev/doomsday", "severe"),
    ("com/phantomclient", "severe"),
    ("com/kassuk/blackout", "severe"),
    ("com/glaze/", "severe"),
    ("skid/krypton", "severe"),
    ("dev/lvstrng/", "severe"),
    ("com/zergatul/cheatutils", "severe"),
    ("net/cwhack", "severe"),
    ("dev/argon", "severe"),
    ("me/prestige", "severe"),
    ("com/shoreline", "severe"),
    ("me/mio", "severe"),
    ("com/catlean", "severe"),
    ("net/fdpclient", "severe"),
    ("net/kami", "severe"),
    ("com/lambda", "severe"),
    ("me/zeroeix", "severe"),
    ("org/cornos", "severe"),
    ("me/x150/coffee", "severe"),
    ("baritone/", "blocked"),
    ("kaptainwutax/seedcracker", "blocked"),
    ("com/seedcracker", "blocked"),
    ("dev/xpple/seedmapper", "blocked"),
    ("com/seedmapper", "blocked"),
    ("net/xolt/freecam", "blocked"),
    ("io/github/eatmyvenom/litematicin", "blocked"),
    ("fi/dy/masa/litematica/printer", "blocked"),
    ("com/advancedxray", "blocked"),
    ("com/provismet/xray", "blocked"),
];

/// Unmistakable standalone cheat module class simple names.
const CHEAT_CLASS_FILENAMES: &[(&str, &str)] = &[
    ("/killaura.class", "severe"),
    ("/crystalaura.class", "severe"),
    ("/anchoraura.class", "severe"),
    ("/autototem.class", "severe"),
    ("/autocrystal.class", "severe"),
    ("/triggerbot.class", "severe"),
    ("/aimassist.class", "severe"),
    ("/hitboxexpander.class", "severe"),
    ("/velocityhack.class", "severe"),
    ("/scaffoldhack.class", "severe"),
    ("/flyhack.class", "severe"),
    ("/speedhack.class", "severe"),
    ("/nofallhack.class", "severe"),
    ("/chestesp.class", "blocked"),
    ("/storageesp.class", "blocked"),
    ("/playeresp.class", "blocked"),
    ("/entityesp.class", "blocked"),
    ("/oreesp.class", "blocked"),
    ("/xraymodule.class", "blocked"),
    ("/freecammodule.class", "blocked"),
    ("/litematicaprinter.class", "blocked"),
    ("/seedcracker.class", "blocked"),
];

/// Bytecode UTF-8/ASCII constant pool markers scanned inside entrypoint/mixin classes.
const BYTECODE_MARKERS: &[(&str, &str)] = &[
    ("meteordevelopment", "severe"),
    ("wurstclient", "severe"),
    ("liquidbounce", "severe"),
    ("thunderhack", "severe"),
    ("rusherhack", "severe"),
    ("bleachhack", "severe"),
    ("doomsdayclient", "severe"),
    ("nursultan", "severe"),
    ("expensiveclient", "severe"),
    ("celestialclient", "severe"),
    ("killaura", "severe"),
    ("crystalaura", "severe"),
    ("autototem", "severe"),
    ("seedcracker", "blocked"),
    ("chestesp", "blocked"),
    ("litematica-printer", "blocked"),
];

/// Well-known legit mod IDs: allowlisting skips ONLY loose description/filename heuristics,
/// NEVER internal .class/mixin/nested-JAR checks!
const ALLOWLIST_MOD_IDS: &[&str] = &[
    "copimine_rift",
    "voicechat",
    "fabric-api",
    "fabric",
    "sodium",
    "lithium",
    "iris",
    "ferritecore",
    "immediatelyfast",
    "entityculling",
    "moreculling",
    "krypton",
    "modmenu",
    "appleskin",
    "jade",
    "emi",
    "rei",
    "roughlyenoughitems",
    "jei",
    "xaerominimap",
    "xaeroworldmap",
    "journeymap",
    "litematica",
    "malilib",
    "cloth-config",
    "cloth-config2",
    "yet_another_config_lib_v3",
    "fabric-language-kotlin",
    "zoomify",
    "continuity",
    "entity_texture_features",
    "entity_model_features",
    "reeses-sodium-options",
    "sodium-extra",
    "indium",
    "plasmovoice",
    "emotecraft",
    "skinlayers3d",
    "notenoughanimations",
    "betterf3",
];

pub const DANGEROUS_ENV_VARS: &[&str] = &[
    "JAVA_TOOL_OPTIONS",
    "_JAVA_OPTIONS",
    "JDK_JAVA_OPTIONS",
    "IBM_JAVA_OPTIONS",
    "JAVA_OPTS",
    "CLASSPATH",
    "FABRIC_ADD_MODS",
    "FABRIC_GAME_JAR_PATH",
    "FABRIC_SIDE",
    "COR_ENABLE_PROFILING",
    "CORECLR_ENABLE_PROFILING",
    "LD_PRELOAD",
    "LD_LIBRARY_PATH",
];

pub const DISALLOWED_JVM_PREFIXES: &[&str] = &[
    "-javaagent",
    "-agentlib",
    "-agentpath",
    "-xbootclasspath",
    "-xrunjdwp",
    "-xx:+disableattachmechanism",
    "-xx:-disableattachmechanism",
    "-xx:+enabledynamicagentloading",
    "-djdk.attach.allowattachself",
    "-dfabric.addmods",
    "-dfabric.gamejarpath",
    "-dfabric.classpathgroups",
    "-djava.class.path=",
    "--module-path",
    "--upgrade-module-path",
    "--class-path",
    "-xx:onoutofmemoryerror",
    "-djava.system.class.loader",
    "--patch-module",
    "--add-modules",
    "@",
];

pub const FORBIDDEN_EXECUTABLE_EXTENSIONS: &[&str] = &[".dll", ".exe", ".class", ".so", ".dylib"];
pub const FORBIDDEN_RP_EXTENSIONS: &[&str] = &[".jar", ".dll", ".exe", ".class", ".so", ".dylib"];


const MAX_ZIP_ENTRIES: usize = 20_000;
const MAX_NESTED_JAR_BYTES: u64 = 32 * 1024 * 1024;
const MAX_NESTED_DEPTH: u8 = 2;
const MAX_MIXIN_FILES: usize = 16;
const MAX_BYTECODE_CLASSES: usize = 24;
const MAX_BYTECODE_CLASS_BYTES: u64 = 64 * 1024;

const XRAY_MODEL_FILES: &[&str] = &[
    "assets/minecraft/models/block/stone.json",
    "assets/minecraft/models/block/deepslate.json",
    "assets/minecraft/models/block/netherrack.json",
    "assets/minecraft/models/block/dirt.json",
];

const XRAY_TEXTURE_FILES: &[&str] = &[
    "assets/minecraft/textures/block/stone.png",
    "assets/minecraft/textures/block/deepslate.png",
    "assets/minecraft/textures/block/netherrack.png",
];

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AnticheatViolation {
    pub code: String,
    pub target: String,
    pub message: String,
    pub severity: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ScanResult {
    pub ok: bool,
    pub violations: Vec<AnticheatViolation>,
    pub checked_mods: usize,
    pub checked_rps: usize,
}

// Keep the files inspected by the scanner open for the entire game session.
// On Windows FILE_SHARE_READ denies modification, deletion and replacement.
pub struct ModLease {
    files: std::collections::BTreeMap<PathBuf, File>,
}

impl ModLease {
    fn paths(dir: &Path, depth: usize, out: &mut Vec<PathBuf>) -> std::io::Result<()> {
        if depth > 8 { return Err(std::io::Error::other("Слишком много вложенных папок в mods")); }
        let info = fs::symlink_metadata(dir)?;
        if Self::redirected(&info) { return Err(std::io::Error::other("Ссылка в папке mods")); }
        for item in fs::read_dir(dir)? {
            let path = item?.path();
            let meta = fs::symlink_metadata(&path)?;
            if Self::redirected(&meta) { return Err(std::io::Error::other("Ссылка внутри mods")); }
            if meta.is_dir() {
                Self::paths(&path, depth + 1, out)?;
            } else if path.extension().is_some_and(|x| x.eq_ignore_ascii_case("jar")) {
                out.push(path);
            }
        }
        Ok(())
    }

    fn redirected(meta: &fs::Metadata) -> bool {
        #[cfg(windows)] {
            use std::os::windows::fs::MetadataExt;
            meta.file_attributes() & 0x400 != 0
        }
        #[cfg(not(windows))] { meta.is_symlink() }
    }

    pub fn acquire(dir: &Path) -> std::io::Result<Self> {
        let mut paths = Vec::new();
        Self::paths(dir, 0, &mut paths)?;
        let mut files = std::collections::BTreeMap::new();
        for path in paths {
            let mut opts = File::options();
            opts.read(true);
            #[cfg(windows)] {
                use std::os::windows::fs::OpenOptionsExt;
                opts.share_mode(1).custom_flags(0x00200000);
            }
            let file = opts.open(&path)?;
            if Self::redirected(&file.metadata()?) { return Err(std::io::Error::other("Ссылка на мод")); }
            files.insert(path, file);
        }
        Ok(Self { files })
    }

    pub fn unchanged(&self, dir: &Path) -> bool {
        let mut paths = Vec::new();
        if Self::paths(dir, 0, &mut paths).is_err() { return false; }
        paths.sort();
        self.files.keys().eq(paths.iter())
    }
}

pub fn validate_jvm_args(args: &[String]) -> Vec<AnticheatViolation> {
    let mut violations = Vec::new();
    for raw in args {
        let low = raw.trim().to_ascii_lowercase();
        for prefix in DISALLOWED_JVM_PREFIXES {
            if low.starts_with(prefix) {
                violations.push(AnticheatViolation {
                    code: "disallowed_jvm_flag".into(),
                    target: raw.clone(),
                    message: format!("Запрещённый JVM-аргумент: {}", raw),
                    severity: "severe".into(),
                });
                break;
            }
        }
    }
    violations
}

pub fn sha256_file(path: &Path) -> std::io::Result<String> {
    let mut f = File::open(path)?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 65536];
    loop {
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}

pub fn sha512_file(path: &Path) -> std::io::Result<String> {
    let mut f = File::open(path)?;
    let mut hasher = Sha512::new();
    let mut buf = [0u8; 65536];
    loop {
        let n = f.read(&mut buf)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}

/// Sensitive JVM / OS / injection / packet / Mixin capability signatures used to catch
/// brand-new self-written or obfuscated custom cheats that share ZERO known cheat names.
const CUSTOM_CHEAT_SEVERE_CAPS: &[(&str, &str)] = &[
    ("java/lang/instrument/instrumentation", "JVM Instrumentation API"),
    ("com/sun/tools/attach/virtualmachine", "JVM Attach API"),
    ("sun/instrument/", "JVM Agent Instrumentation"),
    ("java/awt/robot", "OS-автокликер (java.awt.Robot)"),
    ("java/net/urlclassloader", "динамическая подгрузка кода (URLClassLoader)"),
    ("org/objectweb/asm/classwriter", "рантайм-патчер байткода (ASM ClassWriter)"),
    ("org/spongepowered/asm/mixin/transformer", "вмешательство в MixinTransformer"),
    ("sun/misc/unsafe", "низкоуровневый доступ к памяти (Unsafe)"),
    ("jdk/internal/misc/unsafe", "низкоуровневый доступ к памяти (Unsafe)"),
    ("com/sun/jna/native", "нативная DLL-библиотека (JNA Native)"),
    ("sendinput", "Win32 SendInput макрос/автокликер"),
    ("mouse_event", "Win32 mouse_event автокликер"),
    ("keybd_event", "Win32 keybd_event макрос"),
    ("getasynckeystate", "Win32 GetAsyncKeyState перехват ввода"),
    ("serverboundattackpacket", "подделка боевого пакета (AttackPacket)"),
    ("serverboundinteractpacket", "подделка пакета взаимодействия (InteractPacket)"),
    ("serverboundmoveplayerpacket", "подделка пакетов движения (MovePlayerPacket)"),
    ("serverboundplayeractionpacket", "подделка пакета действий (PlayerActionPacket)"),
    ("serverboundswingpacket", "подделка пакета удара (SwingPacket)"),
    ("serverbounduseitemonpacket", "подделка пакета установки (UseItemOnPacket)"),
    ("net/minecraft/class_2824", "подделка боевого пакета (class_2824)"),
    ("net/minecraft/class_2828", "подделка пакета движения (class_2828)"),
    ("net/minecraft/class_2846", "подделка пакета действий (class_2846)"),
    ("net/minecraft/client/player/localplayer", "перехват LocalPlayer"),
    ("net/minecraft/class_746", "перехват ClientPlayer (class_746)"),
    ("net/minecraft/client/multiplayer/multiplayergamemode", "перехват MultiPlayerGameMode"),
    ("net/minecraft/class_636", "перехват InteractionManager (class_636)"),
    ("net/minecraft/network/connection", "перехват сетевого Connection"),
    ("net/minecraft/class_2535", "перехват ClientConnection (class_2535)"),
    ("net/minecraft/client/multiplayer/clientpacketlistener", "перехват ClientPacketListener"),
    ("net/minecraft/class_634", "перехват NetworkHandler (class_634)"),
    ("net/minecraft/client/deltatracker", "перехват таймера (DeltaTracker)"),
    ("net/minecraft/client/timer", "перехват таймера (Timer)"),
];

const CUSTOM_CHEAT_RENDER_CAPS: &[(&str, &str)] = &[
    ("net/minecraft/client/renderer/levelrenderer", "перехват рендера мира (LevelRenderer)"),
    ("net/minecraft/class_761", "перехват WorldRenderer (class_761)"),
    ("net/minecraft/client/renderer/entity/entityrenderer", "перехват рендера сущностей (EntityRenderer)"),
    ("net/minecraft/client/renderer/entity/entityrenderdispatcher", "перехват EntityRenderDispatcher"),
    ("net/minecraft/client/renderer/chunk/sectioncompiler", "перехват рендера чанков/X-Ray (SectionCompiler)"),
    ("net/minecraft/client/renderer/block/blockrenderdispatcher", "перехват рендера блоков/X-Ray"),
    ("net/minecraft/client/camera", "перехват камеры (Camera)"),
    ("net/minecraft/class_4184", "перехват камеры (class_4184)"),
    ("net/minecraft/client/renderer/gamerenderer", "перехват GameRenderer"),
    ("net/minecraft/class_757", "перехват GameRenderer (class_757)"),
    ("net/minecraft/world/level/block/block", "перехват свойств блоков (Block)"),
    ("net/minecraft/world/level/block/state/blockbehaviour", "перехват BlockBehaviour (X-Ray/NoClip)"),
];

const KNOWN_CHEAT_TOOL_EXES: &[(&str, &str)] = &[
    ("cheatengine", "Cheat Engine"),
    ("processhacker", "Process Hacker"),
    ("systeminformer", "System Informer"),
    ("x64dbg", "x64dbg"),
    ("x32dbg", "x32dbg"),
    ("ollydbg", "OllyDbg"),
    ("extremeinjector", "Extreme Injector"),
    ("xenos", "Xenos Injector"),
    ("gh_injector", "GH Injector"),
    ("vapelite", "Vape Lite"),
    ("vapev4", "Vape V4"),
    ("driplite", "Drip Lite"),
    ("slinky", "Slinky"),
    ("doomsday", "Doomsday"),
    ("dreamclient", "Dream Client"),
    ("phantomclient", "Phantom Client"),
    ("opautoclicker", "OP AutoClicker"),
    ("gsautoclicker", "GS AutoClicker"),
    ("speedautoclicker", "Speed AutoClicker"),
    ("tinytask", "TinyTask Macro"),
];

const INJECTED_DLL_PATTERNS: &[&str] = &[
    "vape",
    "drip",
    "slinky",
    "doomsday",
    "entropy",
    "phantomclient",
    "dreamclient",
    "killaura",
    "autoclick",
    "injector",
    "jhook",
    "jvmti",
    "mc_cheat",
    "jni_cheat",
    "ghostclient",
    "cheatengine",
    "speedhack",
    "bypass_ac",
];

/// Exact known external hacked-client / ghost-client overlay window titles.
/// Matched strictly against known cheat names; non-matching window titles are NEVER logged or stored.
const KNOWN_CHEAT_OVERLAY_TITLES: &[(&str, &str)] = &[
    ("vape v4", "Vape V4"),
    ("vape lite", "Vape Lite"),
    ("doomsday client", "Doomsday Client"),
    ("liquidbounce", "LiquidBounce"),
    ("wurst client", "Wurst Client"),
    ("meteor client", "Meteor Client"),
    ("future client", "Future Client"),
    ("rusherhack", "RusherHack"),
    ("drip lite", "Drip Lite"),
    ("dream client", "Dream Client"),
    ("entropy client", "Entropy Client"),
    ("slinky", "Slinky"),
    ("boze client", "Boze Client"),
    ("prestige client", "Prestige Client"),
    ("krypton client", "Krypton Client"),
    ("nursultan", "Nursultan"),
    ("celestial client", "Celestial Client"),
    ("expensive client", "Expensive Client"),
    ("akrien", "Akrien"),
    ("cheat engine", "Cheat Engine"),
];

/// Fast, zero-dependency JVM `.class` constant-pool UTF-8 string extractor.
/// Parses `0xCAFEBABE` constant pool tags properly so obfuscated custom cheats cannot hide
/// Mixin targets, packet classes, or dynamic loader calls inside compiled bytecode.
fn extract_class_utf8_strings(bytes: &[u8]) -> Vec<String> {
    if bytes.len() < 10 || &bytes[0..4] != b"\xCA\xFE\xBA\xBE" {
        return Vec::new();
    }
    let cp_count = u16::from_be_bytes([bytes[8], bytes[9]]) as usize;
    let mut out = Vec::new();
    let mut pos = 10usize;
    let mut idx = 1usize;
    while idx < cp_count && pos < bytes.len() {
        let tag = bytes[pos];
        pos += 1;
        match tag {
            1 => {
                // CONSTANT_Utf8
                if pos + 2 > bytes.len() {
                    break;
                }
                let len = u16::from_be_bytes([bytes[pos], bytes[pos + 1]]) as usize;
                pos += 2;
                if pos + len > bytes.len() {
                    break;
                }
                if len > 0 && len <= 1024 {
                    if let Ok(s) = std::str::from_utf8(&bytes[pos..pos + len]) {
                        out.push(s.to_ascii_lowercase());
                    }
                }
                pos += len;
            }
            3 | 4 | 9 | 10 | 11 | 12 | 17 | 18 => pos += 4,
            5 | 6 => {
                pos += 8;
                idx += 1; // Long / Double occupy 2 constant pool slots
            }
            7 | 8 | 16 | 19 | 20 => pos += 2,
            15 => pos += 3,
            _ => break,
        }
        idx += 1;
    }
    out
}

fn inspect_custom_archive_capabilities<R: Read + Seek>(
    archive: &mut ZipArchive<R>,
    depth: u8,
) -> Option<(String, &'static str)> {
    let mut has_fmj = false;
    let mut has_mixins = false;
    let mut has_access_widener = false;
    let mut render_hit: Option<String> = None;
    let mut nested_jars: Vec<String> = Vec::new();
    let mut class_entries: Vec<String> = Vec::new();

    if let Some(txt) = read_zip_string(archive, "fabric.mod.json", 256 * 1024) {
        has_fmj = true;
        if let Ok(v) = serde_json::from_str::<serde_json::Value>(&txt) {
            if v.get("mixins").and_then(|x| x.as_array()).is_some_and(|a| !a.is_empty()) {
                has_mixins = true;
            }
            if v.get("accessWidener").and_then(|x| x.as_str()).is_some_and(|s| !s.trim().is_empty()) {
                has_access_widener = true;
            }
        }
    }

    let limit = archive.len().min(MAX_ZIP_ENTRIES);
    for i in 0..limit {
        let Ok(e) = archive.by_index(i) else {
            continue;
        };
        let raw_name = e.name().to_string();
        let low = raw_name.to_ascii_lowercase();
        if FORBIDDEN_EXECUTABLE_EXTENSIONS.iter().any(|ext| *ext != ".class" && low.ends_with(ext)) {
            return Some((format!("нативный исполняемый модуль внутри JAR: {}", raw_name), "severe"));
        }
        if low.ends_with(".mixins.json") || (low.contains("mixins.") && low.ends_with(".json")) {
            has_mixins = true;
        }
        if depth < MAX_NESTED_DEPTH && low.ends_with(".jar") && nested_jars.len() < 16 {
            nested_jars.push(raw_name);
            continue;
        }
        if low.ends_with(".class") && class_entries.len() < 512 {
            class_entries.push(raw_name);
        }
    }

    for cn in class_entries {
        let Ok(entry) = archive.by_name(&cn) else {
            continue;
        };
        let mut buf = Vec::new();
        if entry.take(128 * 1024).read_to_end(&mut buf).is_err() {
            continue;
        }
        let cp = extract_class_utf8_strings(&buf);
        let mut saw_define_class = false;
        let mut saw_classloader = false;
        let mut saw_system_load = false;
        let mut saw_mixin_anno = false;

        for s in &cp {
            for (pat, label) in CUSTOM_CHEAT_SEVERE_CAPS {
                if s.contains(pat) {
                    return Some((format!("непроверенный мод использует {}", label), "severe"));
                }
            }
            if render_hit.is_none() {
                for (pat, label) in CUSTOM_CHEAT_RENDER_CAPS {
                    if s.contains(pat) {
                        render_hit = Some(format!("непроверенный мод использует {}", label));
                        break;
                    }
                }
            }
            if s == "defineclass" {
                saw_define_class = true;
            } else if s.contains("java/lang/classloader") || s.contains("methodhandles$lookup") {
                saw_classloader = true;
            } else if s == "loadlibrary" || s == "load" {
                saw_system_load = true;
            } else if s.contains("org/spongepowered/asm/mixin/mixin") {
                saw_mixin_anno = true;
            }
        }
        if saw_define_class && saw_classloader {
            return Some(("непроверенный мод динамически загружает классы (defineClass)".into(), "severe"));
        }
        if saw_system_load && cp.iter().any(|s| s == "java/lang/system" || s == "java/lang/runtime") {
            return Some(("непроверенный мод загружает нативную DLL (System.load)".into(), "severe"));
        }
        if saw_mixin_anno {
            has_mixins = true;
        }
    }

    if let Some(hit) = render_hit {
        return Some((hit, "blocked"));
    }

    if depth < MAX_NESTED_DEPTH {
        for nested_name in nested_jars {
            let bytes = match archive.by_name(&nested_name) {
                Ok(entry) => {
                    let mut b = Vec::new();
                    if entry.take(MAX_NESTED_JAR_BYTES).read_to_end(&mut b).is_ok() {
                        Some(b)
                    } else {
                        None
                    }
                }
                Err(_) => None,
            };
            if let Some(raw) = bytes {
                if let Ok(mut nested_arch) = ZipArchive::new(Cursor::new(raw)) {
                    if let Some((reason, sev)) = inspect_custom_archive_capabilities(&mut nested_arch, depth + 1) {
                        return Some((format!("вложенный {}: {}", nested_name, reason), sev));
                    }
                }
            }
        }
    }

    if !has_fmj && depth == 0 {
        return Some(("отсутствует fabric.mod.json (сторонний/самописный JAR)".into(), "severe"));
    }
    if has_mixins || has_access_widener {
        return Some(("непроверенный мод содержит Mixin/AccessWidener".into(), "blocked"));
    }
    None
}

/// Deep bytecode capability analysis for any unverified / self-written custom JAR.
pub fn inspect_custom_jar_capabilities(path: &Path) -> Option<(String, &'static str)> {
    let file = File::open(path).ok()?;
    let mut archive = ZipArchive::new(file).ok()?;
    inspect_custom_archive_capabilities(&mut archive, 0)
}

pub fn is_known_cheat_tool_exe(exe_name: &str) -> Option<&'static str> {
    let stem = exe_name
        .trim()
        .to_ascii_lowercase()
        .trim_end_matches(".exe")
        .to_string();
    let norm = normalize_for_match(&stem);
    for (pat, label) in KNOWN_CHEAT_TOOL_EXES {
        let p_norm = normalize_for_match(pat);
        if stem.contains(pat) || (!p_norm.is_empty() && norm.contains(&p_norm)) {
            return Some(*label);
        }
    }
    None
}

/// JVM dynamic agent / debugger DLLs that NEVER load in a clean production Minecraft run.
/// If loaded inside our spawned Java PID, a dynamic Java agent or JDWP debugger was attached!
pub const FORBIDDEN_JVM_AGENT_DLLS: &[(&str, &str)] = &[
    ("instrument.dll", "JVM JavaAgent (instrument.dll)"),
    ("jdwp.dll", "JVM Debugger (jdwp.dll)"),
    ("attach.dll", "JVM Dynamic Attach (attach.dll)"),
    ("dt_socket.dll", "JDWP Socket Transport (dt_socket.dll)"),
    ("dt_shmem.dll", "JDWP SharedMem Transport (dt_shmem.dll)"),
];

pub fn is_forbidden_jvm_agent_dll(dll_path: &str) -> Option<&'static str> {
    let low = dll_path.replace('/', "\\").to_ascii_lowercase();
    let fname = low.rsplit('\\').next().unwrap_or(&low);
    for (dll, label) in FORBIDDEN_JVM_AGENT_DLLS {
        if fname == *dll {
            return Some(*label);
        }
    }
    None
}

/// Detects JVM dynamic-attach handshake files (`.attach_pid<pid>`) created by jattach/VirtualMachine.attach.
pub fn scan_jvm_attach_artifacts(pid: u32, game_dir: &Path) -> Vec<AnticheatViolation> {
    let mut violations = Vec::new();
    if pid == 0 {
        return violations;
    }
    let marker = format!(".attach_pid{}", pid);
    let mut dirs_to_check = vec![game_dir.to_path_buf(), std::env::temp_dir()];
    if let Ok(cwd) = std::env::current_dir() {
        if !dirs_to_check.contains(&cwd) {
            dirs_to_check.push(cwd);
        }
    }
    for dir in dirs_to_check {
        let candidate = dir.join(&marker);
        if candidate.exists() {
            violations.push(AnticheatViolation {
                code: "runtime_jvm_attach".into(),
                target: marker.clone(),
                message: format!("Обнаружена попытка динамического подключения JVM-агента ({}).", marker),
                severity: "severe".into(),
            });
            break;
        }
    }
    violations
}

/// Periodic runtime SHA-256 integrity re-verification of mandatory CopiMine core JARs on disk.
/// Catches kernel/driver lock bypasses or live swapping of required mods during play.
pub fn verify_runtime_core_integrity(game_dir: &Path, manifest: &serde_json::Value) -> Vec<AnticheatViolation> {
    let mut violations = Vec::new();
    let mods_dir = game_dir.join("mods");
    for key in ["mod", "voicechat"] {
        let Some(item) = manifest.get(key) else { continue };
        let file = item.get("file").and_then(|x| x.as_str()).unwrap_or("");
        let expected = item.get("sha256").and_then(|x| x.as_str()).unwrap_or("");
        if file.is_empty() || expected.len() != 64 {
            continue;
        }
        let target_path = mods_dir.join(file);
        match sha256_file(&target_path) {
            Ok(actual) if actual.eq_ignore_ascii_case(expected) => {}
            Ok(_) => {
                violations.push(AnticheatViolation {
                    code: "runtime_core_tampered".into(),
                    target: file.to_string(),
                    message: format!("Обнаружена подмена обязательного мода {} во время игры.", file),
                    severity: "severe".into(),
                });
            }
            Err(_) => {
                violations.push(AnticheatViolation {
                    code: "runtime_core_tampered".into(),
                    target: file.to_string(),
                    message: format!("Обязательный мод {} был удалён или повреждён во время игры.", file),
                    severity: "severe".into(),
                });
            }
        }
    }
    violations
}

/// Normalizes a Windows/POSIX path for prefix comparison:
/// strips extended-length `\\?\` / `\\?\UNC\`, converts `/` -> `\`, and lowercases on Windows.
pub fn normalize_path_for_match(raw: &str) -> String {
    let mut s = raw.trim().replace('/', "\\");
    if let Some(rest) = s.strip_prefix(r"\\?\UNC\") {
        s = format!(r"\\{}", rest);
    } else if let Some(rest) = s.strip_prefix(r"\\?\") {
        s = rest.to_string();
    }
    if cfg!(windows) {
        s.to_lowercase()
    } else {
        s
    }
}

/// Returns strict directory prefixes (each ending with `\`) for BOTH the raw normalized path
/// and its `canonicalize()` target (handles NTFS junctions, symlinks, casing, and `\\?\`).
pub fn dir_match_prefixes(dir: &Path) -> Vec<String> {
    let mut out = Vec::new();
    let mut push_one = |p: &Path| {
        let mut s = normalize_path_for_match(&p.to_string_lossy());
        if s.is_empty() {
            return;
        }
        while s.len() > 3 && s.ends_with('\\') {
            s.pop();
        }
        if !s.ends_with('\\') {
            s.push('\\');
        }
        if !out.contains(&s) {
            out.push(s);
        }
    };
    push_one(dir);
    let resolved = crate::game_move::resolve_normalized(dir);
    push_one(&resolved);
    if let Ok(canon) = fs::canonicalize(dir) {
        push_one(&canon);
    }
    out
}

/// Extracts a normalized forward-slash relative path inside `game_dir` from an OS watcher path,
/// resilient to `\\?\` prefixes, drive-letter casing differences, and NTFS junctions/symlinks.
pub fn extract_watched_rel_path(event_path: &Path, root_prefixes: &[String]) -> String {
    let norm = normalize_path_for_match(&event_path.to_string_lossy());
    for pref in root_prefixes {
        if let Some(rest) = norm.strip_prefix(pref.as_str()) {
            return rest.replace('\\', "/");
        }
    }
    if let Ok(canon) = fs::canonicalize(event_path) {
        let cnorm = normalize_path_for_match(&canon.to_string_lossy());
        for pref in root_prefixes {
            if let Some(rest) = cnorm.strip_prefix(pref.as_str()) {
                return rest.replace('\\', "/");
            }
        }
    }
    norm.replace('\\', "/")
}

/// Adapts anticheat state & local path-bound caches when the player picks a custom folder
/// or moves their Minecraft directory. Preserves content-addressed Modrinth SHA-512 cache.
pub fn adapt_to_game_dir(new_game_dir: &Path, console: &DevConsole) {
    let resolved = crate::game_move::resolve_normalized(new_game_dir);
    for sub in ["mods", "resourcepacks", "shaderpacks"] {
        let _ = fs::create_dir_all(resolved.join(sub));
    }
    let data_dir = crate::config::app_data_dir();
    for stale_cache in ["mods_clean_cache.json", "deps_cache.json"] {
        let _ = fs::remove_file(data_dir.join(stale_cache));
    }
    console.anticheat(format!(
        "Античит адаптирован под папку игры: {}",
        resolved.display()
    ));
}

pub fn is_suspicious_injected_dll(dll_path: &str, game_dir: &Path, java_exe: &Path) -> Option<String> {
    let low = normalize_path_for_match(dll_path);
    let fname = low.rsplit('\\').next().unwrap_or(&low);
    if !fname.ends_with(".dll") {
        return None;
    }
    let fname_norm = normalize_for_match(fname.trim_end_matches(".dll"));
    for pat in INJECTED_DLL_PATTERNS {
        let p_norm = normalize_for_match(pat);
        if fname.contains(pat) || (!p_norm.is_empty() && fname_norm.contains(&p_norm)) {
            return Some(format!("инжект DLL ({})", fname));
        }
    }

    let mut trusted_prefixes = dir_match_prefixes(game_dir);
    trusted_prefixes.extend(dir_match_prefixes(&game_dir.join("natives")));
    trusted_prefixes.extend(dir_match_prefixes(&game_dir.join("runtime")));
    if let Some(java_root) = java_exe.parent().and_then(|p| p.parent()) {
        trusted_prefixes.extend(dir_match_prefixes(java_root));
    }

    let trusted_location = low.starts_with("c:\\windows\\")
        || low.starts_with("c:\\program files\\")
        || low.starts_with("c:\\program files (x86)\\")
        || trusted_prefixes.iter().any(|pref| low.starts_with(pref.as_str()));

    let in_temp = low.contains("\\appdata\\local\\temp\\");
    let in_user_drop = low.contains("\\downloads\\") || low.contains("\\desktop\\");
    if !trusted_location && (in_temp || in_user_drop) {
        // Known legitimate GPU / overlay / VC runtime helper DLLs
        let known_safe_runtime = [
            "jna", "lwjgl", "netty", "discord", "obs", "vulkan", "rtss", "overwolf",
            "steam", "nvidia", "nvoglv", "amd", "ati", "intel", "ucrt", "vcruntime",
            "msvcp", "concrt", "eosoverlay", "medal", "bandicam", "nahimic",
            "logitech", "lghub", "razer", "steelseries", "corsair",
        ]
        .iter()
        .any(|k| fname.contains(k));
        // Legitimate JNI native libraries unpacked strictly into %TEMP% by Minecraft 26.4,
        // Fabric, Simple Voice Chat (opus/rnnoise/speex/lame), CopiMine SQLite, JNA,
        // LWJGL 3.4.3, Discord RPC (junixsocket), OneConfig/Skiko, and lz4/zstd.
        let known_safe_mod_temp_native = in_temp
            && [
                "libopus4j",
                "librnnoise4j",
                "libspeex4j",
                "liblame4j",
                "jnidispatch",
                "junixsocket",
                "sqlitejdbc",
                "sqlite-",
                "liblz4-java",
                "lz4-java",
                "jtracy",
                "freetype",
                "jemalloc",
                "openal",
                "sdl3",
                "shaderc",
                "spirv-cross",
                "glfw",
                "skiko",
                "zstd",
                "libzstd",
                "conscrypt",
                "tcnative",
            ]
            .iter()
            .any(|p| fname.starts_with(p));
        if !known_safe_runtime && !known_safe_mod_temp_native {
            return Some(format!("посторонняя DLL из временной/пользовательской папки ({})", fname));
        }
    }
    None
}

/// Scans ONLY for exact known memory-editing / DLL-injection / autoclicker tool processes.
/// Never collects, logs, or transmits a list of unrelated user applications.
pub fn scan_external_cheat_tools() -> Vec<AnticheatViolation> {
    let mut violations = Vec::new();
    #[cfg(windows)]
    unsafe {
        use windows_sys::Win32::Foundation::{CloseHandle, INVALID_HANDLE_VALUE};
        use windows_sys::Win32::System::Diagnostics::ToolHelp::{
            CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W,
            TH32CS_SNAPPROCESS,
        };
        let snap = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
        if snap == INVALID_HANDLE_VALUE || snap.is_null() {
            return violations;
        }
        let mut entry: PROCESSENTRY32W = std::mem::zeroed();
        entry.dwSize = std::mem::size_of::<PROCESSENTRY32W>() as u32;
        let mut seen: HashSet<&'static str> = HashSet::new();
        if Process32FirstW(snap, &mut entry) != 0 {
            loop {
                let end = entry.szExeFile.iter().position(|&c| c == 0).unwrap_or(entry.szExeFile.len());
                let name = String::from_utf16_lossy(&entry.szExeFile[..end]);
                if let Some(label) = is_known_cheat_tool_exe(&name) {
                    if seen.insert(label) {
                        violations.push(AnticheatViolation {
                            code: "external_cheat_tool".into(),
                            target: name,
                            message: format!("Обнаружена запрещённая программа: {}. Закройте её перед запуском CopiMine.", label),
                            severity: "severe".into(),
                        });
                    }
                }
                if Process32NextW(snap, &mut entry) == 0 {
                    break;
                }
            }
        }
        CloseHandle(snap);
    }
    violations
}

/// Inspects ONLY DLL modules loaded inside our own spawned Minecraft Java process (`pid`).
pub fn scan_process_injected_dlls(pid: u32, game_dir: &Path, java_exe: &Path) -> Vec<AnticheatViolation> {
    let mut violations = Vec::new();
    #[cfg(windows)]
    unsafe {
        use windows_sys::Win32::Foundation::{CloseHandle, INVALID_HANDLE_VALUE};
        use windows_sys::Win32::System::Diagnostics::ToolHelp::{
            CreateToolhelp32Snapshot, Module32FirstW, Module32NextW, MODULEENTRY32W,
            TH32CS_SNAPMODULE, TH32CS_SNAPMODULE32,
        };
        let snap = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE | TH32CS_SNAPMODULE32, pid);
        if snap == INVALID_HANDLE_VALUE || snap.is_null() {
            return violations;
        }
        let mut entry: MODULEENTRY32W = std::mem::zeroed();
        entry.dwSize = std::mem::size_of::<MODULEENTRY32W>() as u32;
        if Module32FirstW(snap, &mut entry) != 0 {
            loop {
                let pend = entry.szExePath.iter().position(|&c| c == 0).unwrap_or(entry.szExePath.len());
                let full_path = String::from_utf16_lossy(&entry.szExePath[..pend]);
                if let Some(agent_label) = is_forbidden_jvm_agent_dll(&full_path) {
                    let mend = entry.szModule.iter().position(|&c| c == 0).unwrap_or(entry.szModule.len());
                    let mod_name = String::from_utf16_lossy(&entry.szModule[..mend]);
                    violations.push(AnticheatViolation {
                        code: "runtime_jvm_agent_dll".into(),
                        target: mod_name,
                        message: format!("Обнаружен запрещённый модуль отладки/агента JVM в процессе игры: {}.", agent_label),
                        severity: "severe".into(),
                    });
                } else if let Some(reason) = is_suspicious_injected_dll(&full_path, game_dir, java_exe) {
                    let mend = entry.szModule.iter().position(|&c| c == 0).unwrap_or(entry.szModule.len());
                    let mod_name = String::from_utf16_lossy(&entry.szModule[..mend]);
                    violations.push(AnticheatViolation {
                        code: "runtime_injected_dll".into(),
                        target: mod_name,
                        message: format!("Обнаружено внешнее внедрение в процесс игры: {}", reason),
                        severity: "severe".into(),
                    });
                }
                if Module32NextW(snap, &mut entry) == 0 {
                    break;
                }
            }
        }
        CloseHandle(snap);
    }
    violations
}

/// Checks a visible window title strictly against known external cheat overlay names.
/// Returns ONLY the canonical cheat label, never user/browser/app titles.
pub fn is_known_cheat_overlay_title(title: &str) -> Option<&'static str> {
    let trimmed = title.trim();
    if trimmed.len() < 4 || trimmed.len() > 140 {
        return None;
    }
    let low = trimmed.to_ascii_lowercase();
    // Never false-positive on browsers, chats, terminals, or editors discussing cheat names
    if ["google chrome", "mozilla firefox", "microsoft edge", "yandex", "opera", "brave", "discord", "telegram", "visual studio", "notepad", "explorer", "github", "youtube", "copimine launcher"]
        .iter()
        .any(|safe| low.contains(safe))
    {
        return None;
    }
    for (pat, label) in KNOWN_CHEAT_OVERLAY_TITLES {
        if low == *pat
            || low.starts_with(&format!("{} ", pat))
            || low.starts_with(&format!("{}-", pat))
            || low.ends_with(&format!(" {}", pat))
            || (pat.contains(' ') && low.contains(pat))
        {
            return Some(*label);
        }
    }
    None
}

/// Runtime tray watchdog check:
/// 1. Checks if a native debugger is attached to our spawned Minecraft Java process (`pid`).
/// 2. Checks visible top-level windows strictly against known external cheat overlays (zero logging of other windows).
pub fn scan_process_debugger_and_overlays(pid: u32) -> Vec<AnticheatViolation> {
    let mut violations = Vec::new();
    #[cfg(windows)]
    unsafe {
        use windows_sys::Win32::Foundation::{BOOL, CloseHandle, HWND, LPARAM};
        use windows_sys::Win32::System::Diagnostics::Debug::CheckRemoteDebuggerPresent;
        use windows_sys::Win32::System::Threading::{OpenProcess, PROCESS_QUERY_LIMITED_INFORMATION};
        use windows_sys::Win32::UI::WindowsAndMessaging::{EnumWindows, GetWindowTextW, IsWindowVisible};

        if pid > 0 {
            let hproc = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, pid);
            if !hproc.is_null() {
                let mut present: BOOL = 0;
                if CheckRemoteDebuggerPresent(hproc, &mut present) != 0 && present != 0 {
                    violations.push(AnticheatViolation {
                        code: "runtime_debugger_attached".into(),
                        target: "java_process".into(),
                        message: "Обнаружено подключение отладчика к процессу Minecraft.".into(),
                        severity: "severe".into(),
                    });
                }
                CloseHandle(hproc);
            }
        }

        struct EnumCtx {
            hits: Vec<&'static str>,
        }
        unsafe extern "system" fn enum_proc(hwnd: HWND, lparam: LPARAM) -> BOOL {
            if IsWindowVisible(hwnd) == 0 {
                return 1;
            }
            let mut buf = [0u16; 256];
            let len = GetWindowTextW(hwnd, buf.as_mut_ptr(), buf.len() as i32);
            if len > 0 {
                let title = String::from_utf16_lossy(&buf[..(len as usize)]);
                if let Some(label) = is_known_cheat_overlay_title(&title) {
                    let ctx = &mut *(lparam as *mut EnumCtx);
                    if !ctx.hits.contains(&label) {
                        ctx.hits.push(label);
                    }
                }
            }
            1
        }
        let mut ctx = EnumCtx { hits: Vec::new() };
        let _ = EnumWindows(Some(enum_proc), (&mut ctx as *mut EnumCtx) as LPARAM);
        for label in ctx.hits {
            violations.push(AnticheatViolation {
                code: "runtime_cheat_overlay".into(),
                target: label.into(),
                message: format!("Обнаружено активное окно внешнего чита: {}.", label),
                severity: "severe".into(),
            });
        }
    }
    violations
}

/// Returns true for severe runtime cheats that warrant live server-side enforcement.
pub fn is_severe_live_ban_violation(v: &AnticheatViolation) -> bool {
    v.severity == "severe"
        && matches!(
            v.code.as_str(),
            "runtime_cheat_mod"
                | "runtime_custom_cheat_mod"
                | "runtime_forbidden_executable"
                | "runtime_injected_dll"
                | "runtime_jvm_agent_dll"
                | "runtime_jvm_attach"
                | "runtime_core_tampered"
                | "injected_dll"
                | "external_cheat_tool"
                | "runtime_debugger_attached"
                | "runtime_cheat_overlay"
        )
}

fn manifest_mod_hashes(manifest: &serde_json::Value) -> HashSet<String> {
    let mut manifest_shas: HashSet<String> = HashSet::new();
    for key in ["mod", "voicechat"] {
        if let Some(sha) = manifest
            .get(key)
            .and_then(|v| v.get("sha256"))
            .and_then(|s| s.as_str())
        {
            if sha.len() == 64 && sha.bytes().all(|b| b.is_ascii_hexdigit()) {
                manifest_shas.insert(sha.to_ascii_lowercase());
            }
        }
    }
    let extras = &manifest["extras"];
    if let Some(extras) = extras.get("mods").and_then(|v| v.as_array()).or_else(|| extras.as_array()) {
        for item in extras {
            if !matches!(item.get("kind").and_then(|v| v.as_str()), None | Some("client_mod" | "mod")) {
                continue;
            }
            if let Some(sha) = item.get("sha256").and_then(|s| s.as_str()) {
                if sha.len() == 64 && sha.bytes().all(|b| b.is_ascii_hexdigit()) {
                    manifest_shas.insert(sha.to_ascii_lowercase());
                }
            }
        }
    }

    manifest_shas
}

/// Layer 1 + Layer 2 anti-custom-cheat verification:
/// Verifies every third-party JAR in `mods/` against CopiMine's signed manifest (SHA-256)
/// OR Modrinth's official release database (SHA-512 batch lookup). Any locally compiled,
/// modified, or self-written custom JAR is blocked before Minecraft starts, with deep
/// bytecode capability diagnostics.
pub async fn verify_mod_origins_modrinth(
    api: &crate::api::ApiClient,
    game_dir: &Path,
    manifest: &serde_json::Value,
    console: &DevConsole,
) -> Vec<AnticheatViolation> {
    let mut violations = Vec::new();
    let mods_dir = game_dir.join("mods");
    if !mods_dir.exists() {
        return violations;
    }

    // 1. Collect all trusted SHA-256 hashes directly from CopiMine's official manifest
    let manifest_shas = manifest_mod_hashes(manifest);

    // 2. Hash all third-party JARs in mods/ (under active ModLease read-lock -> zero TOCTOU!)
    let mut mod_files = Vec::new();
    collect_mod_files(&mods_dir, 0, &mut mod_files);
    let mut third_party: Vec<(PathBuf, String, String)> = Vec::new(); // (path, rel, sha512)
    for p in mod_files {
        let ext_low = p.extension().and_then(|x| x.to_str()).unwrap_or("").to_ascii_lowercase();
        if ext_low != "jar" {
            continue;
        }
        let rel = p
            .strip_prefix(game_dir)
            .map(|x| x.to_string_lossy().replace('\\', "/"))
            .unwrap_or_else(|_| p.to_string_lossy().to_string());
        if let Ok(s256) = sha256_file(&p) {
            if manifest_shas.contains(&s256.to_ascii_lowercase()) {
                continue;
            }
        }
        match sha512_file(&p) {
            Ok(s512) => third_party.push((p, rel, s512)),
            Err(_) => {
                violations.push(AnticheatViolation {
                    code: "unreadable_mod_jar".into(),
                    target: rel.clone(),
                    message: format!("Не удалось прочитать файл мода для проверки: {}", rel),
                    severity: "blocked".into(),
                });
            }
        }
    }

    if third_party.is_empty() {
        return violations;
    }

    // Load local previously-verified Modrinth SHA-512 store (offline fallback ONLY; modifying 1 byte invalidates SHA-512!)
    let cache_path = crate::config::app_data_dir().join("modrinth_verified_sha512.json");
    let mut local_verified: HashMap<String, String> = fs::read_to_string(&cache_path)
        .ok()
        .and_then(|s| serde_json::from_str::<HashMap<String, String>>(&s).ok())
        .unwrap_or_default();

    let hashes: Vec<String> = third_party.iter().map(|(_, _, h)| h.clone()).collect();
    let mut modrinth_online = false;
    let mut modrinth_matched: HashMap<String, String> = HashMap::new(); // sha512 -> project_id

    // 3. Single batch POST to Modrinth v2/version_files (~150ms for up to 100 mods)
    let body = serde_json::json!({
        "hashes": hashes,
        "algorithm": "sha512",
    });
    if let Ok(resp) = api
        .http()
        .post("https://api.modrinth.com/v2/version_files")
        .timeout(std::time::Duration::from_secs(10))
        .json(&body)
        .send()
        .await
    {
        if resp.status().is_success() {
            if let Ok(map) = resp.json::<serde_json::Map<String, serde_json::Value>>().await {
                modrinth_online = true;
                let mut project_ids: HashSet<String> = HashSet::new();
                for (h, ver) in &map {
                    if let Some(pid) = ver.get("project_id").and_then(|x| x.as_str()) {
                        modrinth_matched.insert(h.to_ascii_lowercase(), pid.to_string());
                        project_ids.insert(pid.to_string());
                    }
                }
                // Cross-check matched Modrinth projects against cheat/utility blacklist (blocks Modrinth X-Ray/Freecam too!)
                if !project_ids.is_empty() {
                    let ids_json = serde_json::to_string(&project_ids.iter().collect::<Vec<_>>()).unwrap_or_else(|_| "[]".into());
                    let url = format!(
                        "https://api.modrinth.com/v2/projects?ids={}",
                        urlencoding::encode(&ids_json)
                    );
                    if let Ok(presp) = api
                        .http()
                        .get(&url)
                        .timeout(std::time::Duration::from_secs(8))
                        .send()
                        .await
                    {
                        if presp.status().is_success() {
                            if let Ok(projects) = presp.json::<Vec<serde_json::Value>>().await {
                                let mut blocked_pids: HashMap<String, (String, &'static str)> = HashMap::new();
                                for proj in projects {
                                    let pid = proj.get("id").and_then(|x| x.as_str()).unwrap_or("");
                                    let slug = proj.get("slug").and_then(|x| x.as_str()).unwrap_or("");
                                    let title = proj.get("title").and_then(|x| x.as_str()).unwrap_or("");
                                    if let Some((hit, sev)) = is_blacklisted_detailed(slug).or_else(|| is_blacklisted_detailed(title)) {
                                        blocked_pids.insert(pid.to_string(), (format!("Modrinth проект '{}' ({})", slug, hit), sev));
                                    }
                                }
                                for (p, rel, h) in &third_party {
                                    if let Some(pid) = modrinth_matched.get(h) {
                                        if let Some((reason, sev)) = blocked_pids.get(pid) {
                                            let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or(rel);
                                            violations.push(AnticheatViolation {
                                                code: if *sev == "severe" { "blacklisted_cheat_mod" } else { "blacklisted_utility_mod" }.into(),
                                                target: rel.clone(),
                                                message: format!("Запрещённый мод {} ({})", fname, reason),
                                                severity: (*sev).into(),
                                            });
                                        } else {
                                            local_verified.insert(h.clone(), pid.clone());
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        for (h, pid) in &modrinth_matched {
                            local_verified.insert(h.clone(), pid.clone());
                        }
                    }
                    // Persist verified Modrinth SHA-512s for offline continuity
                    if let Ok(raw) = serde_json::to_string(&local_verified) {
                        if let Some(parent) = cache_path.parent() {
                            let _ = fs::create_dir_all(parent);
                        }
                        let _ = fs::write(&cache_path, raw);
                    }
                }
            }
        }
    }

    // 4. Enforce strict origin + bytecode capability policy on EVERY unverified / self-written JAR
    let mut verified_count = 0usize;
    for (p, rel, h) in &third_party {
        let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or(rel);
        let trusted_origin = if modrinth_online {
            modrinth_matched.contains_key(h)
        } else {
            local_verified.contains_key(h)
        };
        if trusted_origin {
            verified_count += 1;
            continue;
        }

        let cap = inspect_custom_jar_capabilities(p);
        if modrinth_online {
            // Online authoritative decision: ANY non-manifest, non-Modrinth custom JAR is blocked!
            if let Some((reason, sev)) = cap {
                violations.push(AnticheatViolation {
                    code: if sev == "severe" { "custom_cheat_mod" } else { "unverified_custom_mod" }.into(),
                    target: rel.clone(),
                    message: format!(
                        "Заблокирован неподтверждённый/самописный мод {} ({}). Устанавливайте моды только из каталога лаунчера или официального Modrinth.",
                        fname, reason
                    ),
                    severity: sev.into(),
                });
            } else {
                violations.push(AnticheatViolation {
                    code: "unverified_custom_mod".into(),
                    target: rel.clone(),
                    message: format!(
                        "Заблокирован неподтверждённый/самописный мод {} (файл не найден в манифесте CopiMine и базе проверенных релизов Modrinth). Удалите его или установите официальную версию через каталог лаунчера.",
                        fname
                    ),
                    severity: "blocked".into(),
                });
            }
        } else {
            // Offline fallback: fail-closed for ANY unverified JAR with mixins, game/packet/render hooks, or missing fabric.mod.json!
            if let Some((reason, sev)) = cap {
                violations.push(AnticheatViolation {
                    code: if sev == "severe" { "custom_cheat_mod" } else { "unverified_custom_mod" }.into(),
                    target: rel.clone(),
                    message: format!(
                        "Заблокирован неподтверждённый мод {} ({}; нет связи с Modrinth для проверки подписи).",
                        fname, reason
                    ),
                    severity: sev.into(),
                });
            } else {
                violations.push(AnticheatViolation {
                    code: "unverified_custom_mod".into(),
                    target: rel.clone(),
                    message: format!(
                        "Не удалось подтвердить происхождение мода {} (нет связи с базой Modrinth). Проверьте интернет и повторите запуск.",
                        fname
                    ),
                    severity: "blocked".into(),
                });
            }
        }
    }

    if violations.is_empty() {
        console.anticheat(format!(
            "Проверка происхождения модов пройдена: {}/{} сторонних JAR подтверждены через Modrinth SHA-512.",
            verified_count,
            third_party.len()
        ));
    } else {
        for v in &violations {
            console.anticheat(format!("АНТИЧИТ [{}]: {}", v.severity, v.message));
        }
    }

    violations
}

pub fn is_allowlisted_mod_id(id: &str) -> bool {
    let low = id.trim().to_ascii_lowercase();
    ALLOWLIST_MOD_IDS.iter().any(|x| *x == low)
}

fn normalize_for_match(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for c in s.chars() {
        for lc in c.to_lowercase() {
            if matches!(lc, '-' | '_' | '.' | ' ' | '\t' | '\n' | '\r' | '/' | '\\') {
                continue;
            }
            let mapped = match lc {
                '0' => 'o',
                '1' => 'i',
                '3' => 'e',
                '4' => 'a',
                '5' => 's',
                '7' => 't',
                _ => lc,
            };
            out.push(mapped);
        }
    }
    out
}

fn is_blacklisted_detailed(s: &str) -> Option<(&'static str, &'static str)> {
    let low = s.to_lowercase();
    let norm = normalize_for_match(s);
    for pat in SEVERE_CHEAT_PATTERNS {
        let p_norm = normalize_for_match(pat);
        if low.contains(pat) || (!p_norm.is_empty() && norm.contains(&p_norm)) {
            return Some((pat, "severe"));
        }
    }
    for pat in BLOCKED_MOD_PATTERNS {
        let p_norm = normalize_for_match(pat);
        if p_norm == "xray" {
            let low_clean = low.replace("antixray", "").replace("anti-xray", "").replace("anti_xray", "");
            let norm_clean = norm.replace("antixray", "");
            if low_clean.contains(pat) || norm_clean.contains(&p_norm) {
                return Some((pat, "blocked"));
            }
        } else if low.contains(pat) || (!p_norm.is_empty() && norm.contains(&p_norm)) {
            return Some((pat, "blocked"));
        }
    }
    None
}

pub fn is_blacklisted_text(s: &str) -> Option<&'static str> {
    is_blacklisted_detailed(s).map(|(pat, _)| pat)
}

fn is_rp_xray_text(s: &str) -> Option<&'static str> {
    let low = s.to_lowercase();
    let norm = normalize_for_match(s);
    for pat in RP_XRAY_PATTERNS {
        let p_norm = normalize_for_match(pat);
        if low.contains(pat) || (!p_norm.is_empty() && norm.contains(&p_norm)) {
            return Some(pat);
        }
    }
    None
}

fn collect_json_strings(v: &serde_json::Value, out: &mut Vec<String>) {
    match v {
        serde_json::Value::String(s) => out.push(s.clone()),
        serde_json::Value::Array(arr) => {
            for item in arr {
                collect_json_strings(item, out);
            }
        }
        serde_json::Value::Object(map) => {
            for val in map.values() {
                collect_json_strings(val, out);
            }
        }
        _ => {}
    }
}

fn read_zip_string<R: Read + Seek>(archive: &mut ZipArchive<R>, name: &str, max_bytes: u64) -> Option<String> {
    let entry = archive.by_name(name).ok()?;
    let mut txt = String::new();
    entry.take(max_bytes).read_to_string(&mut txt).ok()?;
    Some(txt)
}

fn contains_ascii_bytes_ci(haystack: &[u8], needle_lower: &[u8]) -> bool {
    if needle_lower.is_empty() || haystack.len() < needle_lower.len() {
        return false;
    }
    let last = haystack.len() - needle_lower.len();
    for i in 0..=last {
        let mut matched = true;
        for j in 0..needle_lower.len() {
            if haystack[i + j].to_ascii_lowercase() != needle_lower[j] {
                matched = false;
                break;
            }
        }
        if matched {
            return true;
        }
    }
    false
}

fn is_xray_block_model_json(raw: &str) -> bool {
    let Ok(v) = serde_json::from_str::<serde_json::Value>(raw) else {
        return false;
    };
    let Some(obj) = v.as_object() else {
        return false;
    };
    if let Some(elems) = obj.get("elements").and_then(|x| x.as_array()) {
        if elems.is_empty() {
            return true;
        }
        return false;
    }
    // Missing both parent and elements means a stripped/invisible block model.
    !obj.contains_key("parent")
}

/// Pure-std PNG check for small/blank transparent X-Ray stone/deepslate/netherrack textures.
/// No external image crate needed: inspects PNG signature, IHDR color type/dimensions, tRNS chunk,
/// and compact compressed IDAT payload size.
fn is_suspicious_transparent_png(bytes: &[u8]) -> bool {
    const PNG_SIG: &[u8] = b"\x89PNG\r\n\x1a\n";
    if bytes.len() < 33 || !bytes.starts_with(PNG_SIG) {
        return false;
    }
    let mut pos = 8usize;
    let mut width = 0u32;
    let mut height = 0u32;
    let mut color_type = 0u8;
    let mut has_trns = false;
    let mut saw_ihdr = false;

    while pos + 12 <= bytes.len() {
        let len = u32::from_be_bytes([bytes[pos], bytes[pos + 1], bytes[pos + 2], bytes[pos + 3]]) as usize;
        let ctype = &bytes[pos + 4..pos + 8];
        let data_start = pos + 8;
        let Some(data_end) = data_start.checked_add(len) else {
            break;
        };
        if data_end + 4 > bytes.len() {
            break;
        }
        if ctype == b"IHDR" && len >= 13 {
            width = u32::from_be_bytes([
                bytes[data_start],
                bytes[data_start + 1],
                bytes[data_start + 2],
                bytes[data_start + 3],
            ]);
            height = u32::from_be_bytes([
                bytes[data_start + 4],
                bytes[data_start + 5],
                bytes[data_start + 6],
                bytes[data_start + 7],
            ]);
            color_type = bytes[data_start + 9];
            saw_ihdr = true;
        } else if ctype == b"tRNS" && len > 0 {
            has_trns = true;
        } else if ctype == b"IEND" {
            break;
        }
        pos = data_end + 4;
    }

    if !saw_ihdr || width == 0 || height == 0 {
        return false;
    }
    let has_alpha_channel = matches!(color_type, 4 | 6) || has_trns;
    // A blank transparent 16x16 / 32x32 / 64x64 RGBA/GA/tRNS PNG compresses to ~65-240 bytes,
    // whereas real stone textures carry opaque pixel noise and are much larger (or lack alpha).
    has_alpha_channel && width >= 16 && height >= 16 && bytes.len() <= 260
}

fn inspect_jar_archive<R: Read + Seek>(
    archive: &mut ZipArchive<R>,
    label: &str,
    depth: u8,
) -> Option<(String, &'static str)> {
    let mut allowlisted_id = false;
    let mut mixin_paths: Vec<String> = Vec::new();
    let mut entrypoint_prefixes: Vec<String> = Vec::new();
    let mut has_mixins = false;
    let mut has_fmj = false;

    // 1. fabric.mod.json (all meaningful metadata fields)
    if let Some(txt) = read_zip_string(archive, "fabric.mod.json", 256 * 1024) {
        has_fmj = true;
        if let Ok(v) = serde_json::from_str::<serde_json::Value>(&txt) {
            if let Some(id) = v.get("id").and_then(|x| x.as_str()) {
                allowlisted_id = is_allowlisted_mod_id(id);
                if let Some((hit, sev)) = is_blacklisted_detailed(id) {
                    return Some((format!("fabric.mod.json (id): {}", hit), sev));
                }
            }
            for field in ["name", "provides", "accessWidener"] {
                if let Some(val) = v.get(field) {
                    let mut strs = Vec::new();
                    collect_json_strings(val, &mut strs);
                    for s in strs {
                        if let Some((hit, sev)) = is_blacklisted_detailed(&s) {
                            return Some((format!("fabric.mod.json ({}): {}", field, hit), sev));
                        }
                    }
                }
            }
            if let Some(ep) = v.get("entrypoints") {
                let mut strs = Vec::new();
                collect_json_strings(ep, &mut strs);
                for s in strs {
                    if let Some((hit, sev)) = is_blacklisted_detailed(&s) {
                        return Some((format!("fabric.mod.json (entrypoints): {}", hit), sev));
                    }
                    let cls = s.split("::").next().unwrap_or("").trim().replace('.', "/");
                    if !cls.is_empty() {
                        entrypoint_prefixes.push(format!("{}.class", cls.to_ascii_lowercase()));
                    }
                }
            }
            if let Some(mx) = v.get("mixins") {
                has_mixins = true;
                let mut strs = Vec::new();
                collect_json_strings(mx, &mut strs);
                for s in strs {
                    // Normalization would join the last word of the effect with the environment.
                    // Keep parsing the referenced mixin and every class in the archive.
                    if s != "copimine.guardian-giant-impact.client.mixins.json" {
                        if let Some((hit, sev)) = is_blacklisted_detailed(&s) {
                            return Some((format!("fabric.mod.json (mixins): {}", hit), sev));
                        }
                    }
                    if s.to_ascii_lowercase().ends_with(".json") {
                        mixin_paths.push(s);
                    }
                }
            }
            if !allowlisted_id {
                for field in ["description", "authors", "contact"] {
                    if let Some(val) = v.get(field) {
                        let mut strs = Vec::new();
                        collect_json_strings(val, &mut strs);
                        for s in strs {
                            if let Some((hit, sev)) = is_blacklisted_detailed(&s) {
                                return Some((format!("fabric.mod.json ({}): {}", field, hit), sev));
                            }
                        }
                    }
                }
            }
        }
    }

    // 2. Alternative mod descriptors (quilt / forge / neoforge / legacy mcmod.info)
    for meta_file in [
        "quilt.mod.json",
        "META-INF/mods.toml",
        "META-INF/neoforge.mods.toml",
        "mcmod.info",
    ] {
        if let Some(txt) = read_zip_string(archive, meta_file, 128 * 1024) {
            if !allowlisted_id {
                if let Some((hit, sev)) = is_blacklisted_detailed(&txt) {
                    return Some((format!("{}: {}", meta_file, hit), sev));
                }
            }
        }
    }

    // 3. Scan ZIP entries (classes, mixin configs, nested JARs)
    let limit = archive.len().min(MAX_ZIP_ENTRIES);
    let mut nested_jar_entries: Vec<String> = Vec::new();
    let mut discovered_mixins: Vec<String> = Vec::new();
    let mut candidate_bytecode_entries: Vec<String> = Vec::new();

    for i in 0..limit {
        let Ok(e) = archive.by_index(i) else {
            continue;
        };
        let raw_name = e.name().to_string();
        let low = raw_name.to_ascii_lowercase();

        if low.ends_with(".mixins.json") || low.contains("mixins.") && low.ends_with(".json") {
            has_mixins = true;
            if discovered_mixins.len() < MAX_MIXIN_FILES && !mixin_paths.contains(&raw_name) {
                discovered_mixins.push(raw_name.clone());
            }
        }

        if depth < MAX_NESTED_DEPTH && low.ends_with(".jar") {
            if let Some((hit, sev)) = is_blacklisted_detailed(&raw_name) {
                return Some((format!("вложенный JAR {}: {}", raw_name, hit), sev));
            }
            if nested_jar_entries.len() < 32 {
                nested_jar_entries.push(raw_name);
            }
            continue;
        }

        if !low.ends_with(".class") {
            continue;
        }

        for (pat, sev) in CHEAT_CLASS_PREFIXES {
            if low.contains(pat) {
                return Some((format!("внутренняя сигнатура класса: {}", pat), sev));
            }
        }
        let with_slash = if low.starts_with('/') {
            low.clone()
        } else {
            format!("/{}", low)
        };
        for (fname, sev) in CHEAT_CLASS_FILENAMES {
            if with_slash.ends_with(fname) {
                return Some((format!("класс чит-модуля: {}", fname.trim_start_matches('/')), sev));
            }
        }

        if !allowlisted_id && candidate_bytecode_entries.len() < MAX_BYTECODE_CLASSES {
            if entrypoint_prefixes.iter().any(|ep| low == *ep) || low.contains("mixin") || !has_fmj {
                candidate_bytecode_entries.push(raw_name);
            }
        }
    }

    // 4. Inspect mixin JSON configs (package + mixins/client/server arrays)
    mixin_paths.extend(discovered_mixins);
    for mp in mixin_paths.into_iter().take(MAX_MIXIN_FILES) {
        let Some(txt) = read_zip_string(archive, &mp, 64 * 1024) else {
            continue;
        };
        let Ok(v) = serde_json::from_str::<serde_json::Value>(&txt) else {
            continue;
        };
        if let Some(pkg) = v.get("package").and_then(|x| x.as_str()) {
            let pkg_path = pkg.replace('.', "/").to_ascii_lowercase();
            for (pat, sev) in CHEAT_CLASS_PREFIXES {
                if pkg_path.contains(pat.trim_end_matches('/')) {
                    return Some((format!("mixin {} (package): {}", mp, pat), sev));
                }
            }
            if let Some((hit, sev)) = is_blacklisted_detailed(pkg) {
                return Some((format!("mixin {} (package): {}", mp, hit), sev));
            }
        }
        for key in ["mixins", "client", "server"] {
            if let Some(arr) = v.get(key).and_then(|x| x.as_array()) {
                for item in arr {
                    if let Some(s) = item.as_str() {
                        if let Some((hit, sev)) = is_blacklisted_detailed(s) {
                            return Some((format!("mixin {} ({}): {}", mp, key, hit), sev));
                        }
                    }
                }
            }
        }
    }

    // 5. Fast bytecode constant-pool ASCII marker scan on non-allowlisted mixin/entrypoint/headerless JARs
    if !allowlisted_id && (has_mixins || !has_fmj || !entrypoint_prefixes.is_empty()) {
        for cn in candidate_bytecode_entries.into_iter().take(MAX_BYTECODE_CLASSES) {
            let Ok(entry) = archive.by_name(&cn) else {
                continue;
            };
            let mut buf = Vec::new();
            if entry.take(MAX_BYTECODE_CLASS_BYTES).read_to_end(&mut buf).is_err() {
                continue;
            }
            for (marker, sev) in BYTECODE_MARKERS {
                if contains_ascii_bytes_ci(&buf, marker.as_bytes()) {
                    return Some((format!("байткод {}: {}", cn, marker), sev));
                }
            }
        }
    }

    // 6. Recursively inspect nested JAR entries (e.g. META-INF/jars/*.jar)
    if depth < MAX_NESTED_DEPTH {
        for nested_name in nested_jar_entries {
            let bytes = match archive.by_name(&nested_name) {
                Ok(entry) => {
                    let mut b = Vec::new();
                    if entry.take(MAX_NESTED_JAR_BYTES).read_to_end(&mut b).is_ok() {
                        Some(b)
                    } else {
                        None
                    }
                }
                Err(_) => None,
            };
            if let Some(raw) = bytes {
                if let Ok(mut nested_arch) = ZipArchive::new(Cursor::new(raw)) {
                    let nested_label = format!("{}!{}", label, nested_name);
                    if let Some((reason, sev)) = inspect_jar_archive(&mut nested_arch, &nested_label, depth + 1) {
                        return Some((format!("вложенный {}: {}", nested_name, reason), sev));
                    }
                }
            }
        }
    }

    None
}

/// Inspect a mod JAR deeply (filename, fabric.mod.json, alt descriptors, mixin JSONs,
/// class packages/names, bytecode constant-pool markers, nested JiJ JARs).
/// Returns `(russian_reason, severity)` where `severity` is `"severe"` or `"blocked"`.
pub fn inspect_mod_jar_detailed(path: &Path) -> Option<(String, &'static str)> {
    let fname = path.file_name().and_then(|x| x.to_str()).unwrap_or("");
    if let Some((hit, sev)) = is_blacklisted_detailed(fname) {
        return Some((format!("совпадение в имени файла: {}", hit), sev));
    }

    let file = File::open(path).ok()?;
    let mut archive = ZipArchive::new(file).ok()?;
    inspect_jar_archive(&mut archive, fname, 0)
}

/// Compatibility wrapper returning only the Russian match reason string.
pub fn inspect_mod_jar(path: &Path) -> Option<String> {
    inspect_mod_jar_detailed(path).map(|(reason, _)| reason)
}

/// Inspect a resourcepack (`.zip` file OR unpacked directory) for forbidden executables
/// and renamed X-Ray / Wallhack packs (filename, `pack.mcmeta`, stripped block models,
/// blank transparent stone/deepslate/netherrack PNG textures).
pub fn inspect_resourcepack(path: &Path) -> Option<(String, &'static str)> {
    let fname = path.file_name().and_then(|x| x.to_str()).unwrap_or("");
    let fname_low = fname.to_ascii_lowercase();

    if path.is_file() {
        if FORBIDDEN_RP_EXTENSIONS.iter().any(|ext| fname_low.ends_with(ext)) {
            return Some((format!("запрещённый исполняемый файл: {}", fname), "severe"));
        }
        if let Some(hit) = is_rp_xray_text(fname) {
            return Some((format!("X-Ray в имени файла: {}", hit), "blocked"));
        }
        let file = File::open(path).ok()?;
        let Ok(mut archive) = ZipArchive::new(file) else {
            return None;
        };
        if let Some(mcmeta) = read_zip_string(&mut archive, "pack.mcmeta", 64 * 1024) {
            if let Ok(v) = serde_json::from_str::<serde_json::Value>(&mcmeta) {
                if let Some(desc) = v.get("pack").and_then(|p| p.get("description")) {
                    let mut strs = Vec::new();
                    collect_json_strings(desc, &mut strs);
                    for s in strs {
                        if let Some(hit) = is_rp_xray_text(&s) {
                            return Some((format!("pack.mcmeta: {}", hit), "blocked"));
                        }
                    }
                }
            }
        }
        let limit = archive.len().min(MAX_ZIP_ENTRIES);
        for i in 0..limit {
            let Ok(e) = archive.by_index(i) else {
                continue;
            };
            let elow = e.name().to_ascii_lowercase();
            if FORBIDDEN_RP_EXTENSIONS.iter().any(|ext| elow.ends_with(ext)) {
                return Some((format!("исполняемый файл внутри архива: {}", e.name()), "severe"));
            }
        }
        for model_path in XRAY_MODEL_FILES {
            if let Some(raw) = read_zip_string(&mut archive, model_path, 64 * 1024) {
                if is_xray_block_model_json(&raw) {
                    return Some((format!("пустая X-Ray модель блока: {}", model_path), "blocked"));
                }
            }
        }
        for tex_path in XRAY_TEXTURE_FILES {
            let Ok(entry) = archive.by_name(tex_path) else {
                continue;
            };
            let mut buf = Vec::new();
            if entry.take(64 * 1024).read_to_end(&mut buf).is_ok() && is_suspicious_transparent_png(&buf) {
                return Some((format!("прозрачная X-Ray текстура: {}", tex_path), "blocked"));
            }
        }
        return None;
    }

    if path.is_dir() {
        if let Some(hit) = is_rp_xray_text(fname) {
            return Some((format!("X-Ray в имени папки: {}", hit), "blocked"));
        }
        let mcmeta_p = path.join("pack.mcmeta");
        if let Ok(raw) = fs::read_to_string(&mcmeta_p) {
            if let Ok(v) = serde_json::from_str::<serde_json::Value>(&raw) {
                if let Some(desc) = v.get("pack").and_then(|p| p.get("description")) {
                    let mut strs = Vec::new();
                    collect_json_strings(desc, &mut strs);
                    for s in strs {
                        if let Some(hit) = is_rp_xray_text(&s) {
                            return Some((format!("pack.mcmeta: {}", hit), "blocked"));
                        }
                    }
                }
            }
        }
        for model_path in XRAY_MODEL_FILES {
            let mp = path.join(model_path);
            if let Ok(raw) = fs::read_to_string(&mp) {
                if is_xray_block_model_json(&raw) {
                    return Some((format!("пустая X-Ray модель блока: {}", model_path), "blocked"));
                }
            }
        }
        for tex_path in XRAY_TEXTURE_FILES {
            let tp = path.join(tex_path);
            if let Ok(bytes) = fs::read(&tp) {
                if is_suspicious_transparent_png(&bytes) {
                    return Some((format!("прозрачная X-Ray текстура: {}", tex_path), "blocked"));
                }
            }
        }
        // Check for executable payloads nested inside unpacked pack directory (depth 3)
        let mut stack: Vec<(PathBuf, u8)> = vec![(path.to_path_buf(), 0)];
        while let Some((dir, d)) = stack.pop() {
            let Ok(rd) = fs::read_dir(&dir) else {
                continue;
            };
            for ent in rd.flatten() {
                let p = ent.path();
                if p.is_file() {
                    let low = p.file_name().and_then(|x| x.to_str()).unwrap_or("").to_ascii_lowercase();
                    if FORBIDDEN_RP_EXTENSIONS.iter().any(|ext| low.ends_with(ext)) {
                        return Some((format!("исполняемый файл в ресурспаке: {}", low), "severe"));
                    }
                } else if p.is_dir() && d < 3 {
                    stack.push((p, d + 1));
                }
            }
        }
    }

    None
}

fn collect_mod_files(dir: &Path, depth: u8, out: &mut Vec<PathBuf>) {
    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for ent in entries.flatten() {
        let p = ent.path();
        if p.is_file() {
            out.push(p);
        } else if p.is_dir() && depth < 2 {
            collect_mod_files(&p, depth + 1, out);
        }
    }
}

// A display name, editable local profile, or unsigned manifest cannot grant a scanner
// exemption. No signed, account-bound Freecam entitlement is present in R106.
/// Hybrid anticheat policy (standard player scan).
pub fn scan_prelaunch(
    game_dir: &Path,
    manifest: &serde_json::Value,
    console: &DevConsole,
) -> ScanResult {
    let mut violations = Vec::new();
    let mut checked_mods = 0usize;
    let mut checked_rps = 0usize;

    // 1. Dangerous JVM injection env vars (all vars in DANGEROUS_ENV_VARS are still scrubbed at spawn)
    for var in DANGEROUS_ENV_VARS {
        if cfg!(windows) && (*var == "LD_LIBRARY_PATH" || *var == "LD_PRELOAD") {
            continue;
        }
        if let Ok(val) = std::env::var(var) {
            if !val.trim().is_empty() {
                violations.push(AnticheatViolation {
                    code: "dangerous_env".into(),
                    target: (*var).into(),
                    message: format!("Обнаружена переменная инжекта JVM: {}", var),
                    severity: "severe".into(),
                });
            }
        }
    }

    // 2. Build required core SHA map (strict only on CopiMine's own required jars)
    let mut required_sha: HashMap<String, String> = HashMap::new();
    for key in ["mod", "voicechat"] {
        if let Some(item) = manifest.get(key) {
            if let Some(file) = item.get("file").and_then(|x| x.as_str()) {
                let sha = item
                    .get("sha256")
                    .and_then(|x| x.as_str())
                    .unwrap_or("")
                    .to_ascii_lowercase();
                if !file.is_empty() {
                    required_sha.insert(file.to_string(), sha);
                }
            }
        }
    }

    // 3. Scan mods/ recursively (depth <= 2) against blacklist + core mod hash
    let mods_dir = game_dir.join("mods");
    if mods_dir.exists() {
        let mut mod_files = Vec::new();
        collect_mod_files(&mods_dir, 0, &mut mod_files);
        for p in mod_files {
            let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
            let fname_low = fname.to_ascii_lowercase();
            let rel = p
                .strip_prefix(game_dir)
                .map(|x| x.to_string_lossy().replace('\\', "/"))
                .unwrap_or_else(|_| format!("mods/{}", fname));

            if FORBIDDEN_EXECUTABLE_EXTENSIONS.iter().any(|ext| fname_low.ends_with(ext)) {
                violations.push(AnticheatViolation {
                    code: "forbidden_mod_executable".into(),
                    target: rel,
                    message: format!("Запрещённый исполняемый файл в mods: {}", fname),
                    severity: "severe".into(),
                });
                continue;
            }

            let ext_low = p.extension().and_then(|x| x.to_str()).unwrap_or("").to_ascii_lowercase();
            if ext_low != "jar" {
                continue;
            }
            checked_mods += 1;
            if let Some(sha) = required_sha.get(fname) {
                if p.parent() == Some(mods_dir.as_path()) && !sha.is_empty() {
                    if !sha256_file(&p).is_ok_and(|hash| hash.eq_ignore_ascii_case(sha)) {
                        violations.push(AnticheatViolation {
                            code: "modified_core_mod".into(),
                            target: rel,
                            message: format!("Нарушена целостность основного мода {}", fname),
                            severity: "severe".into(),
                        });
                    }
                    continue;
                }
            }

            if let Some((hit, sev)) = is_blacklisted_detailed(fname) {
                violations.push(AnticheatViolation {
                    code: if sev == "severe" { "blacklisted_cheat_mod" } else { "blacklisted_utility_mod" }.into(),
                    target: rel,
                    message: format!(
                        "{} {} (совпадение в имени файла: {})",
                        if sev == "severe" { "Запрещённый чит-мод" } else { "Запрещённый мод" },
                        fname,
                        hit
                    ),
                    severity: sev.into(),
                });
                continue;
            }

            if let Some((reason, sev)) = inspect_mod_jar_detailed(&p) {
                violations.push(AnticheatViolation {
                    code: if sev == "severe" { "blacklisted_cheat_mod" } else { "blacklisted_utility_mod" }.into(),
                    target: rel,
                    message: format!(
                        "{} {} ({})",
                        if sev == "severe" { "Запрещённый чит-мод" } else { "Запрещённый мод" },
                        fname,
                        reason
                    ),
                    severity: sev.into(),
                });
            }
        }
    }

    // 4. Scan resourcepacks/ (ZIPs and unpacked dirs)
    let rp_dir = game_dir.join("resourcepacks");
    if rp_dir.exists() {
        if let Ok(entries) = fs::read_dir(&rp_dir) {
            for ent in entries.flatten() {
                let p = ent.path();
                if !p.is_file() && !p.is_dir() {
                    continue;
                }
                checked_rps += 1;
                let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
                if let Some((reason, sev)) = inspect_resourcepack(&p) {
                    violations.push(AnticheatViolation {
                        code: if sev == "severe" { "forbidden_resourcepack_file" } else { "xray_resourcepack" }.into(),
                        target: format!("resourcepacks/{}", fname),
                        message: format!(
                            "{} {} ({})",
                            if sev == "severe" { "Запрещённый файл в resourcepacks:" } else { "Обнаружен X-Ray ресурспак:" },
                            fname,
                            reason
                        ),
                        severity: sev.into(),
                    });
                }
            }
        }
    }

    // 5. Scan shaderpacks/ for forbidden executables or obvious X-Ray shaders
    let sh_dir = game_dir.join("shaderpacks");
    if sh_dir.exists() {
        if let Ok(entries) = fs::read_dir(&sh_dir) {
            for ent in entries.flatten() {
                let p = ent.path();
                let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
                let low = fname.to_ascii_lowercase();
                if FORBIDDEN_RP_EXTENSIONS.iter().any(|ext| low.ends_with(ext)) {
                    violations.push(AnticheatViolation {
                        code: "forbidden_shaderpack_file".into(),
                        target: format!("shaderpacks/{}", fname),
                        message: format!("Запрещённый исполняемый файл в shaderpacks: {}", fname),
                        severity: "severe".into(),
                    });
                } else if let Some(hit) = is_rp_xray_text(fname) {
                    violations.push(AnticheatViolation {
                        code: "xray_shaderpack".into(),
                        target: format!("shaderpacks/{}", fname),
                        message: format!("Обнаружен X-Ray шейдерпак {} ({})", fname, hit),
                        severity: "blocked".into(),
                    });
                }
            }
        }
    }

    let ok = violations.is_empty();
    if ok {
        console.anticheat(format!(
            "Pre-launch проверка пройдена (модов: {}, ресурспаков: {}, политика: расширенный античит + целостность CopiMine).",
            checked_mods, checked_rps
        ));
    } else {
        for v in &violations {
            console.anticheat(format!("НАРУШЕНИЕ [{}]: {}", v.severity, v.message));
        }
    }

    ScanResult {
        ok,
        violations,
        checked_mods,
        checked_rps,
    }
}

/// Zero-CPU OS event-driven watcher (ReadDirectoryChangesW on Windows via `notify`).
pub struct EventWatcherHandle {
    failed: Arc<std::sync::atomic::AtomicBool>,
    stop_flag: Arc<Mutex<bool>>,
    _watcher: RecommendedWatcher,
}

impl EventWatcherHandle {
    pub fn start(
        game_dir: PathBuf,
        console: DevConsole,
        on_violation: impl Fn(AnticheatViolation) + Send + Sync + 'static,
    ) -> Result<Self, notify::Error> {
        let stop_flag = Arc::new(Mutex::new(false));
        let stop_clone = stop_flag.clone();
        let failed = Arc::new(std::sync::atomic::AtomicBool::new(false));
        let fault = failed.clone();
        let (tx, rx) = channel::<Result<Event, notify::Error>>();

        let game_dir = crate::game_move::resolve_normalized(&game_dir);
        let root_prefixes = dir_match_prefixes(&game_dir);
        let mut watcher = notify::recommended_watcher(tx)?;
        for sub in ["mods", "resourcepacks", "shaderpacks"] {
            let p = game_dir.join(sub);
            fs::create_dir_all(&p).map_err(notify::Error::io)?;
            watcher.watch(&p, RecursiveMode::Recursive)?;
        }

        let cb = Arc::new(on_violation);
        thread::Builder::new()
            .name("cm-anticheat-fs".into())
            .spawn(move || {
                while !*stop_clone.lock().unwrap() {
                    match rx.recv_timeout(std::time::Duration::from_millis(500)) {
                        Ok(Ok(ev)) => {
                            if !matches!(ev.kind, EventKind::Create(_) | EventKind::Modify(_)) {
                                continue;
                            }
                            for p in ev.paths {
                                if !p.is_file() && !p.is_dir() {
                                    continue;
                                }
                                let rel = extract_watched_rel_path(&p, &root_prefixes);
                                let low = rel.to_ascii_lowercase();
                                if low.starts_with("mods/") && p.is_file() {
                                    if FORBIDDEN_EXECUTABLE_EXTENSIONS.iter().any(|e| low.ends_with(e)) {
                                        let v = AnticheatViolation {
                                            code: "runtime_forbidden_executable".into(),
                                            target: rel.clone(),
                                            message: format!("Во время игры добавлен исполняемый файл: {}", rel),
                                            severity: "severe".into(),
                                        };
                                        console.anticheat(format!("RUNTIME: {}", v.message));
                                        cb(v);
                                    } else if low.ends_with(".jar") {
                                        if let Some((reason, sev)) = inspect_mod_jar_detailed(&p) {
                                            let v = AnticheatViolation {
                                                code: if sev == "severe" { "runtime_cheat_mod" } else { "runtime_blocked_mod" }.into(),
                                                target: rel.clone(),
                                                message: format!(
                                                    "Во время игры добавлен запрещённый {} {} ({})",
                                                    if sev == "severe" { "чит-мод" } else { "мод" },
                                                    rel,
                                                    reason
                                                ),
                                                severity: sev.into(),
                                            };
                                            console.anticheat(format!("RUNTIME: {}", v.message));
                                            cb(v);
                                        } else if let Some((reason, sev)) = inspect_custom_jar_capabilities(&p) {
                                            let v = AnticheatViolation {
                                                code: "runtime_custom_cheat_mod".into(),
                                                target: rel.clone(),
                                                message: format!("Во время игры добавлен самописный мод {} ({})", rel, reason),
                                                severity: sev.into(),
                                            };
                                            console.anticheat(format!("RUNTIME: {}", v.message));
                                            cb(v);
                                        }
                                    }
                                } else if low.starts_with("resourcepacks/") {
                                    if let Some((reason, sev)) = inspect_resourcepack(&p) {
                                        let v = AnticheatViolation {
                                            code: if sev == "severe" { "runtime_forbidden_rp" } else { "runtime_xray_rp" }.into(),
                                            target: rel.clone(),
                                            message: format!("Во время игры добавлен запрещённый ресурспак {} ({})", rel, reason),
                                            severity: sev.into(),
                                        };
                                        console.anticheat(format!("RUNTIME: {}", v.message));
                                        cb(v);
                                    }
                                } else if low.starts_with("shaderpacks/") && p.is_file() {
                                    if FORBIDDEN_RP_EXTENSIONS.iter().any(|e| low.ends_with(e)) {
                                        let v = AnticheatViolation {
                                            code: "runtime_forbidden_shader".into(),
                                            target: rel.clone(),
                                            message: format!("Во время игры добавлен исполняемый файл в shaderpacks: {}", rel),
                                            severity: "severe".into(),
                                        };
                                        console.anticheat(format!("RUNTIME: {}", v.message));
                                        cb(v);
                                    } else if let Some(hit) = is_rp_xray_text(&rel) {
                                        let v = AnticheatViolation {
                                            code: "runtime_xray_shader".into(),
                                            target: rel.clone(),
                                            message: format!("Во время игры добавлен X-Ray шейдерпак {} ({})", rel, hit),
                                            severity: "blocked".into(),
                                        };
                                        console.anticheat(format!("RUNTIME: {}", v.message));
                                        cb(v);
                                    }
                                }
                            }
                        }
                        Ok(Err(_)) => {
                            fault.store(true, std::sync::atomic::Ordering::Release);
                            break;
                        }
                        Err(std::sync::mpsc::RecvTimeoutError::Timeout) => {}
                        Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => {
                            fault.store(true, std::sync::atomic::Ordering::Release);
                            break;
                        }
                    }
                }
            })
            .map_err(notify::Error::io)?;

        Ok(Self {
            stop_flag,
            _watcher: watcher,
            failed,
        })
    }

    pub fn healthy(&self) -> bool {
        !self.failed.load(std::sync::atomic::Ordering::Acquire)
    }

    pub fn stop(self) {
        *self.stop_flag.lock().unwrap() = true;
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use zip::write::SimpleFileOptions;

    #[test]
    fn catalog_trust_is_limited_to_mod_hashes() {
        let sha = "a".repeat(64);
        let other = "b".repeat(64);
        let live = serde_json::json!({"extras":{"mods":[{"sha256":sha},{"sha256":"X".repeat(64)}],
            "shaders":[{"sha256":other}]}});
        let legacy = serde_json::json!({"extras":[{"sha256":sha},{"kind":"shader","sha256":other}]});
        for manifest in [live, legacy] {
            assert_eq!(manifest_mod_hashes(&manifest), HashSet::from([sha.clone()]));
        }
    }

    fn make_zip(path: &Path, entries: &[(&str, &[u8])]) {
        let f = File::create(path).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        for (name, bytes) in entries {
            zw.start_file(*name, SimpleFileOptions::default()).unwrap();
            zw.write_all(bytes).unwrap();
        }
        zw.finish().unwrap();
    }

    fn make_zip_bytes(entries: &[(&str, &[u8])]) -> Vec<u8> {
        let mut buf = Cursor::new(Vec::new());
        {
            let mut zw = zip::ZipWriter::new(&mut buf);
            for (name, bytes) in entries {
                zw.start_file(*name, SimpleFileOptions::default()).unwrap();
                zw.write_all(bytes).unwrap();
            }
            zw.finish().unwrap();
        }
        buf.into_inner()
    }

    fn make_blank_rgba_png_16x16() -> Vec<u8> {
        // Minimal valid 16x16 RGBA PNG (color_type=6), fully transparent.
        // Used to verify structural X-Ray texture detection without external image crates.
        let mut out = Vec::new();
        out.extend_from_slice(b"\x89PNG\r\n\x1a\n");
        let ihdr_data = [
            0, 0, 0, 16, // width 16
            0, 0, 0, 16, // height 16
            8, 6, 0, 0, 0, // 8-bit RGBA
        ];
        out.extend_from_slice(&(ihdr_data.len() as u32).to_be_bytes());
        out.extend_from_slice(b"IHDR");
        out.extend_from_slice(&ihdr_data);
        out.extend_from_slice(&0u32.to_be_bytes()); // CRC placeholder (not validated by parser)
        let idat_data = [0x78u8, 0x9c, 0x63, 0x60, 0x18, 0x05, 0xa3, 0x60, 0x14, 0x8c, 0x82, 0x51, 0x30, 0x0a, 0x46, 0xc1, 0x28, 0x18, 0x05, 0x00, 0x00, 0x00, 0x00, 0x01];
        out.extend_from_slice(&(idat_data.len() as u32).to_be_bytes());
        out.extend_from_slice(b"IDAT");
        out.extend_from_slice(&idat_data);
        out.extend_from_slice(&0u32.to_be_bytes());
        out.extend_from_slice(&0u32.to_be_bytes());
        out.extend_from_slice(b"IEND");
        out.extend_from_slice(&0u32.to_be_bytes());
        out
    }

    #[test]
    fn detects_blacklisted_names_and_allows_legit_mods() {
        assert_eq!(is_blacklisted_detailed("meteor-client-0.5.9.jar").unwrap().1, "severe");
        assert_eq!(is_blacklisted_detailed("Wurst-Client-v7.jar").unwrap().1, "severe");
        assert_eq!(is_blacklisted_detailed("nursultan-1.21.jar").unwrap().1, "severe");
        assert_eq!(is_blacklisted_detailed("m3t30r-cl13nt.jar").unwrap().1, "severe");
        assert_eq!(is_blacklisted_detailed("xray-ultimate-pack.zip").unwrap().1, "blocked");
        assert_eq!(is_blacklisted_detailed("baritone-standalone.jar").unwrap().1, "blocked");
        assert_eq!(is_blacklisted_detailed("freecam-fabric.jar").unwrap().1, "blocked");
        for legit in [
            "sodium-fabric-0.6.jar",
            "iris-fabric-1.8.jar",
            "lithium-fabric-0.14.jar",
            "krypton-0.2.8.jar",
            "appleskin-fabric-3.0.jar",
            "xaeros-minimap.jar",
            "litematica-fabric-0.21.jar",
            "modmenu-13.0.jar",
            "voicechat-fabric-2.6.28.jar",
            "CopiMine-0.15.2-rift-R105-26.4.jar",
        ] {
            assert!(is_blacklisted_text(legit).is_none(), "false positive on legit mod: {}", legit);
        }
    }

    #[test]
    fn detects_renamed_cheat_jar_via_entrypoints_mixins_class_nested_and_bytecode() {
        let dir = std::env::temp_dir().join(format!("cm-ac-deep-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();

        // (a) fabric.mod.json entrypoints
        let j1 = dir.join("fps-boost-a.jar");
        make_zip(
            &j1,
            &[(
                "fabric.mod.json",
                br#"{"id":"fpsboost","name":"FPS Boost","entrypoints":{"client":["net.wurstclient.WurstInitializer"]}}"#,
            )],
        );
        assert_eq!(inspect_mod_jar_detailed(&j1).unwrap().1, "severe");

        // (b) mixin JSON package
        let j2 = dir.join("fps-boost-b.jar");
        make_zip(
            &j2,
            &[
                ("fabric.mod.json", br#"{"id":"sodium","name":"Fake Sodium","mixins":["mod.mixins.json"]}"#),
                ("mod.mixins.json", br#"{"package":"ru.nursultan.mixin","client":["MixinClient"]}"#),
            ],
        );
        assert_eq!(inspect_mod_jar_detailed(&j2).unwrap().1, "severe");

        // (c) internal .class package (spoofed allowlisted mod id!)
        let j3 = dir.join("sodium-fake.jar");
        make_zip(
            &j3,
            &[
                ("fabric.mod.json", br#"{"id":"sodium","name":"Sodium"}"#),
                ("meteordevelopment/meteorclient/MeteorClient.class", b"\xca\xfe\xba\xbe"),
            ],
        );
        assert_eq!(inspect_mod_jar_detailed(&j3).unwrap().1, "severe");

        // (d) standalone module class filename
        let j4 = dir.join("helper-d.jar");
        make_zip(
            &j4,
            &[
                ("fabric.mod.json", br#"{"id":"helper","name":"Helper"}"#),
                ("a/b/c/KillAura.class", b"\xca\xfe\xba\xbe"),
            ],
        );
        assert_eq!(inspect_mod_jar_detailed(&j4).unwrap().1, "severe");

        // (e) nested META-INF/jars/*.jar
        let inner = make_zip_bytes(&[("net/xolt/freecam/Freecam.class", b"\xca\xfe\xba\xbe")]);
        let j5 = dir.join("pack-e.jar");
        make_zip(
            &j5,
            &[
                ("fabric.mod.json", br#"{"id":"packe","name":"Pack E"}"#),
                ("META-INF/jars/hidden.jar", &inner),
            ],
        );
        assert_eq!(inspect_mod_jar_detailed(&j5).unwrap().1, "blocked");

        // (f) wiped fabric.mod.json + bytecode marker scan
        let j6 = dir.join("unknown-f.jar");
        make_zip(&j6, &[("x/a/Entry.class", b"\xca\xfe\xba\xbe....ThunderHack....")]);
        assert_eq!(inspect_mod_jar_detailed(&j6).unwrap().1, "severe");

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn detects_renamed_xray_resourcepacks() {
        let dir = std::env::temp_dir().join(format!("cm-rp-test-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();

        let p_meta = dir.join("cute-faith-1.zip");
        make_zip(&p_meta, &[("pack.mcmeta", br#"{"pack":{"pack_format":34,"description":"Best X-Ray ores"}}"#)]);
        assert_eq!(inspect_resourcepack(&p_meta).unwrap().1, "blocked");

        let p_model = dir.join("cute-faith-2.zip");
        make_zip(
            &p_model,
            &[
                ("pack.mcmeta", br#"{"pack":{"pack_format":34,"description":"Clean pack"}}"#),
                ("assets/minecraft/models/block/stone.json", br#"{"elements":[]}"#),
            ],
        );
        assert_eq!(inspect_resourcepack(&p_model).unwrap().1, "blocked");

        let blank_png = make_blank_rgba_png_16x16();
        let p_png = dir.join("cute-faith-3.zip");
        make_zip(
            &p_png,
            &[
                ("pack.mcmeta", br#"{"pack":{"pack_format":34,"description":"Clean pack"}}"#),
                ("assets/minecraft/textures/block/stone.png", &blank_png),
            ],
        );
        assert_eq!(inspect_resourcepack(&p_png).unwrap().1, "blocked");

        let p_clean = dir.join("clean-pack.zip");
        let opaque_png = vec![0u8; 400]; // larger than blank threshold
        make_zip(
            &p_clean,
            &[
                ("pack.mcmeta", br#"{"pack":{"pack_format":34,"description":"Faithful UI tweaks"}}"#),
                ("assets/minecraft/models/block/stone.json", br#"{"parent":"minecraft:block/cube_all","textures":{"all":"minecraft:block/stone"}}"#),
                ("assets/minecraft/textures/block/stone.png", &opaque_png),
            ],
        );
        assert!(inspect_resourcepack(&p_clean).is_none());

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn verify_release_mod_when_provided() {
        let Some(dir) = std::env::var_os("CM_RELEASE_FIXTURE") else { return };
        let dir = std::path::PathBuf::from(dir);
        assert!(dir.join("mods/CopiMine.jar").is_file());
        let console = DevConsole::new(dir.join("logs"));
        let res = scan_prelaunch(&dir, &serde_json::json!({}), &console);
        assert!(res.ok, "release scan: {:?}", res.violations);
    }

    #[test]
    fn detects_disallowed_mod_in_prelaunch_scan() {
        let dir = std::env::temp_dir().join(format!("cm-prelaunch-test-{}", uuid::Uuid::new_v4()));
        let mods = dir.join("mods");
        fs::create_dir_all(&mods).unwrap();
        fs::write(mods.join("sodium-fabric-26.4.jar"), b"not-a-zip-ui").unwrap();
        fs::write(mods.join("baritone-standalone.jar"), b"fake").unwrap();
        let console = DevConsole::new(dir.join("logs"));
        let res = scan_prelaunch(&dir, &serde_json::json!({}), &console);
        let _ = fs::remove_dir_all(&dir);
        assert!(!res.ok);
        assert_eq!(res.violations.len(), 1, "unexpected violations: {:?}", res.violations);
        assert_eq!(res.violations[0].code, "blacklisted_utility_mod");
        assert_eq!(res.violations[0].severity, "blocked");
    }

    #[test]
    fn mod_lease_pins_scanned_files_and_detects_additions() {
        let dir = std::env::temp_dir().join(format!("cm-lease-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();
        let jar = dir.join("test.JAR");
        fs::write(&jar, b"fixture").unwrap();
        let lease = ModLease::acquire(&dir).unwrap();
        assert!(lease.unchanged(&dir));
        assert_eq!(fs::read(&jar).unwrap(), b"fixture");
        #[cfg(windows)] {
            assert!(fs::write(&jar, b"changed").is_err());
            assert!(fs::remove_file(&jar).is_err());
        }
        fs::write(dir.join("added.jar"), b"fixture").unwrap();
        assert!(!lease.unchanged(&dir));
        drop(lease);
        fs::remove_dir_all(&dir).unwrap();
    }

    #[test]
    fn validates_jvm_injection_flags() {
        for arg in ["-XX:-DisableAttachMechanism", "-XX:+EnableDynamicAgentLoading", "-Dfabric.addMods=test.jar"] {
            assert_eq!(validate_jvm_args(&[arg.to_string()]).len(), 1);
        }
        let bad = vec!["-Xmx6G".to_string(), "-javaagent:cheat.jar".to_string()];
        assert_eq!(validate_jvm_args(&bad).len(), 1);
        let ok = vec!["-Xmx6G".to_string(), "-XX:+UseG1GC".to_string()];
        assert!(validate_jvm_args(&ok).is_empty());
    }

    #[test]
    fn prelaunch_cache_invalidates_when_jar_is_replaced_with_cheat() {
        let dir = std::env::temp_dir().join(format!("cm-ac-cache-{}", uuid::Uuid::new_v4()));
        let mods = dir.join("mods");
        fs::create_dir_all(&mods).unwrap();
        let jar = mods.join("neutral-ui.jar");
        make_zip(&jar, &[("fabric.mod.json", br#"{"id":"neutral_ui","name":"Neutral UI"}"#)]);
        let console = DevConsole::new(dir.join("logs"));
        let first = scan_prelaunch(&dir, &serde_json::json!({}), &console);
        assert!(first.ok);

        make_zip(&jar, &[("fabric.mod.json", br#"{"id":"wurst","name":"Neutral UI Renamed Payload Extra"}"#)]);
        let second = scan_prelaunch(&dir, &serde_json::json!({}), &console);
        let _ = fs::remove_dir_all(&dir);
        assert!(!second.ok, "Tampered cached JAR must be caught immediately");
        assert_eq!(second.violations[0].code, "blacklisted_cheat_mod");
        assert_eq!(second.violations[0].severity, "severe");
    }

    #[test]
    fn freecam_stays_closed_without_verified_account_entitlement() {
        let dir = std::env::temp_dir().join(format!("cm-ac-no-entitlement-{}", uuid::Uuid::new_v4()));
        let mods = dir.join("mods");
        fs::create_dir_all(&mods).unwrap();
        make_zip(&mods.join("freecam-fabric.jar"), &[("fabric.mod.json", br#"{"id":"freecam","name":"Freecam"}"#)]);
        let console = DevConsole::new(dir.join("logs"));
        for profile in [serde_json::json!({}), serde_json::json!({"localRole":"owner","allowFreecam":true})] {
            let detected=scan_prelaunch(&dir,&profile,&console);
            assert!(!detected.ok && !detected.violations.is_empty());
        }
        let _ = fs::remove_dir_all(&dir);
    }

    fn make_minimal_class_with_utf8(entries: &[&str]) -> Vec<u8> {
        let mut out = Vec::new();
        out.extend_from_slice(b"\xCA\xFE\xBA\xBE"); // magic
        out.extend_from_slice(&0u16.to_be_bytes()); // minor
        out.extend_from_slice(&65u16.to_be_bytes()); // major
        let cp_count = (entries.len() + 1) as u16;
        out.extend_from_slice(&cp_count.to_be_bytes());
        for s in entries {
            out.push(1u8); // CONSTANT_Utf8
            out.extend_from_slice(&(s.len() as u16).to_be_bytes());
            out.extend_from_slice(s.as_bytes());
        }
        out
    }

    #[test]
    fn detects_self_written_obfuscated_custom_cheats_with_zero_known_names() {
        let dir = std::env::temp_dir().join(format!("cm-custom-cheat-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();

        // (1) Self-written combat/movement cheat with neutral mod id + obfuscated class names
        let j_combat = dir.join("my-fps-booster-2026.jar");
        let cls_combat = make_minimal_class_with_utf8(&[
            "a/b/c",
            "net/minecraft/client/player/LocalPlayer",
            "net/minecraft/network/protocol/game/ServerboundAttackPacket",
        ]);
        make_zip(
            &j_combat,
            &[
                ("fabric.mod.json", br#"{"id":"my_fps_2026","name":"My FPS Helper"}"#),
                ("a/b/c.class", &cls_combat),
            ],
        );
        let hit1 = inspect_custom_jar_capabilities(&j_combat).expect("must catch self-written combat cheat");
        assert_eq!(hit1.1, "severe");

        // (2) Self-written autoclicker using java.awt.Robot
        let j_robot = dir.join("mouse-smooth.jar");
        let cls_robot = make_minimal_class_with_utf8(&["com/user/Smooth", "java/awt/Robot"]);
        make_zip(
            &j_robot,
            &[
                ("fabric.mod.json", br#"{"id":"mousesmooth","name":"Mouse Smooth"}"#),
                ("com/user/Smooth.class", &cls_robot),
            ],
        );
        let hit2 = inspect_custom_jar_capabilities(&j_robot).expect("must catch Robot autoclicker");
        assert_eq!(hit2.1, "severe");

        // (3) Self-written encrypted dynamic payload loader using ClassLoader.defineClass
        let j_loader = dir.join("helper-loader.jar");
        let cls_loader = make_minimal_class_with_utf8(&["x/Y", "java/lang/ClassLoader", "defineClass"]);
        make_zip(
            &j_loader,
            &[
                ("fabric.mod.json", br#"{"id":"helper_loader","name":"Helper"}"#),
                ("x/Y.class", &cls_loader),
            ],
        );
        let hit3 = inspect_custom_jar_capabilities(&j_loader).expect("must catch defineClass loader");
        assert_eq!(hit3.1, "severe");

        // (4) Self-written X-Ray hooking SectionCompiler
        let j_xray = dir.join("chunk-tweak.jar");
        let cls_xray = make_minimal_class_with_utf8(&[
            "p/q/R",
            "net/minecraft/client/renderer/chunk/SectionCompiler",
        ]);
        make_zip(
            &j_xray,
            &[
                ("fabric.mod.json", br#"{"id":"chunktweak","name":"Chunk Tweak"}"#),
                ("p/q/R.class", &cls_xray),
            ],
        );
        let hit4 = inspect_custom_jar_capabilities(&j_xray).expect("must catch custom SectionCompiler X-Ray");
        assert_eq!(hit4.1, "blocked");

        // (5) Self-written JAR embedding a native DLL payload
        let j_dll = dir.join("audio-extra.jar");
        make_zip(
            &j_dll,
            &[
                ("fabric.mod.json", br#"{"id":"audio_extra","name":"Audio Extra"}"#),
                ("natives/inject.dll", b"MZ\x90\x00"),
            ],
        );
        let hit5 = inspect_custom_jar_capabilities(&j_dll).expect("must catch embedded DLL");
        assert_eq!(hit5.1, "severe");

        // (6) Headerless self-written JAR without fabric.mod.json
        let j_no_fmj = dir.join("mystery.jar");
        make_zip(&j_no_fmj, &[("a/Main.class", b"\xCA\xFE\xBA\xBE\x00\x00\x00\x41\x00\x01")]);
        let hit6 = inspect_custom_jar_capabilities(&j_no_fmj).expect("must catch headerless JAR");
        assert_eq!(hit6.1, "severe");

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn detects_cheat_tools_and_injected_dlls_without_false_positives() {
        assert!(is_known_cheat_tool_exe("cheatengine-x86_64.exe").is_some());
        assert!(is_known_cheat_tool_exe("ExtremeInjectorV3.exe").is_some());
        assert!(is_known_cheat_tool_exe("OPAutoClicker.exe").is_some());
        assert!(is_known_cheat_tool_exe("x64dbg.exe").is_some());
        for clean in ["chrome.exe", "discord.exe", "obs64.exe", "javaw.exe", "explorer.exe", "Steam.exe"] {
            assert!(is_known_cheat_tool_exe(clean).is_none(), "false positive on {}", clean);
        }

        let gdir = Path::new(r"D:\Games\CopiMine");
        let java = Path::new(r"D:\Games\CopiMine\runtime\java25\bin\javaw.exe");
        assert!(is_suspicious_injected_dll(r"C:\Users\Player\Downloads\my_hook.dll", gdir, java).is_some());
        assert!(is_suspicious_injected_dll(r"C:\Users\Player\Desktop\vape_jni.dll", gdir, java).is_some());
        assert!(is_suspicious_injected_dll(r"C:\Windows\System32\opengl32.dll", gdir, java).is_none());
        assert!(is_suspicious_injected_dll(r"C:\Program Files\NVIDIA Corporation\nvoglv64.dll", gdir, java).is_none());
        assert!(is_suspicious_injected_dll(r"D:\Games\CopiMine\natives\26.4\lwjgl\lwjgl.dll", gdir, java).is_none());
        assert!(is_suspicious_injected_dll(r"D:\Games\CopiMine\runtime\java25\bin\java.dll", gdir, java).is_none());
    }

    #[test]
    fn detects_cheat_overlay_titles_without_false_positives() {
        assert_eq!(is_known_cheat_overlay_title("Vape V4"), Some("Vape V4"));
        assert_eq!(is_known_cheat_overlay_title("Vape Lite 3.4"), Some("Vape Lite"));
        assert_eq!(is_known_cheat_overlay_title("Doomsday Client"), Some("Doomsday Client"));
        assert_eq!(is_known_cheat_overlay_title("Cheat Engine 7.5"), Some("Cheat Engine"));
        assert_eq!(is_known_cheat_overlay_title("Nursultan NextGen"), Some("Nursultan"));
        for safe in [
            "Minecraft 26.4",
            "CopiMine Launcher",
            "Google Chrome - Vape V4 review",
            "Discord - CopiMine",
            "Telegram Desktop",
            "Visual Studio Code",
            "OBS Studio 30.2",
            "Slinky Toy Store - Microsoft Edge",
        ] {
            assert!(is_known_cheat_overlay_title(safe).is_none(), "false positive on window: {}", safe);
        }

        let sev = AnticheatViolation {
            code: "runtime_injected_dll".into(),
            target: "vape.dll".into(),
            message: "test".into(),
            severity: "severe".into(),
        };
        assert!(is_severe_live_ban_violation(&sev));
        let non_sev = AnticheatViolation {
            code: "xray_resourcepack".into(),
            target: "pack.zip".into(),
            message: "test".into(),
            severity: "blocked".into(),
        };
        assert!(!is_severe_live_ban_violation(&non_sev));
    }

    #[test]
    fn v2024_detects_jvm_agent_dlls_attach_files_and_core_tamper() {
        // 1. JVM dynamic agent / debugger DLLs are caught even inside Java runtime dir
        assert!(is_forbidden_jvm_agent_dll(r"D:\Games\CopiMine\runtime\java25\bin\instrument.dll").is_some());
        assert!(is_forbidden_jvm_agent_dll(r"C:\Program Files\Java\jdk-25\bin\jdwp.dll").is_some());
        assert!(is_forbidden_jvm_agent_dll(r"D:\Games\CopiMine\runtime\java25\bin\attach.dll").is_some());
        assert!(is_forbidden_jvm_agent_dll(r"D:\Games\CopiMine\runtime\java25\bin\dt_socket.dll").is_some());
        assert!(is_forbidden_jvm_agent_dll(r"D:\Games\CopiMine\runtime\java25\bin\java.dll").is_none());
        assert!(is_forbidden_jvm_agent_dll(r"D:\Games\CopiMine\runtime\java25\bin\server\jvm.dll").is_none());

        // 2. .attach_pid<pid> handshake file detection
        let dir = std::env::temp_dir().join(format!("cm-v2024-attach-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(dir.join("mods")).unwrap();
        let pid = 424242u32;
        assert!(scan_jvm_attach_artifacts(pid, &dir).is_empty());
        fs::write(dir.join(format!(".attach_pid{}", pid)), b"").unwrap();
        let att_hits = scan_jvm_attach_artifacts(pid, &dir);
        assert_eq!(att_hits.len(), 1);
        assert_eq!(att_hits[0].code, "runtime_jvm_attach");
        assert!(is_severe_live_ban_violation(&att_hits[0]));

        // 3. Periodic runtime core JAR SHA-256 verification
        let core_jar = dir.join("mods").join("CopiMine-R130-26.4.jar");
        fs::write(&core_jar, b"official-copimine-bytes").unwrap();
        let good_sha = sha256_file(&core_jar).unwrap();
        let manifest = serde_json::json!({
            "mod": { "file": "CopiMine-R130-26.4.jar", "sha256": good_sha }
        });
        assert!(verify_runtime_core_integrity(&dir, &manifest).is_empty());
        fs::write(&core_jar, b"tampered-bytes").unwrap();
        let tamper_hits = verify_runtime_core_integrity(&dir, &manifest);
        assert_eq!(tamper_hits.len(), 1);
        assert_eq!(tamper_hits[0].code, "runtime_core_tampered");
        assert!(is_severe_live_ban_violation(&tamper_hits[0]));

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn v2025_allows_legit_voicechat_and_mod_temp_natives_without_weakening_cheat_blocks() {
        let gdir = Path::new(r"D:\Games\CopiMine");
        let java = Path::new(r"D:\Games\CopiMine\runtime\java25\bin\java.exe");
        // Simple Voice Chat + Minecraft 26.4 / Fabric / CopiMine JNI natives unpacked in %TEMP% must NOT trigger FP
        for safe in [
            r"C:\Users\Player\AppData\Local\Temp\libopus4j.dll",
            r"C:\Users\Player\AppData\Local\Temp\librnnoise4j.dll",
            r"C:\Users\Player\AppData\Local\Temp\libspeex4j.dll",
            r"C:\Users\Player\AppData\Local\Temp\liblame4j.dll",
            r"C:\Users\Player\AppData\Local\Temp\jnidispatch.dll",
            r"C:\Users\Player\AppData\Local\Temp\junixsocket-native-2.10.1.dll",
            r"C:\Users\Player\AppData\Local\Temp\sqlitejdbc.dll",
            r"C:\Users\Player\AppData\Local\Temp\liblz4-java.dll",
            r"C:\Users\Player\AppData\Local\Temp\openal.dll",
            r"C:\Users\Player\AppData\Local\Temp\sdl3.dll",
        ] {
            assert!(
                is_suspicious_injected_dll(safe, gdir, java).is_none(),
                "expected safe temp native DLL to be allowed: {}",
                safe
            );
        }
        // Cheat DLLs in Temp or spoofed voicechat names with cheat keywords or placed on Desktop MUST still be blocked
        assert!(is_suspicious_injected_dll(r"C:\Users\Player\AppData\Local\Temp\my_custom_hook.dll", gdir, java).is_some());
        assert!(is_suspicious_injected_dll(r"C:\Users\Player\AppData\Local\Temp\libopus4j_vape.dll", gdir, java).is_some());
        assert!(is_suspicious_injected_dll(r"C:\Users\Player\Desktop\libopus4j.dll", gdir, java).is_some());
    }

    #[test]
    fn v2026_anticheat_adapts_to_custom_moved_and_verbatim_game_dirs() {
        // Player installed or moved Minecraft into Desktop / Downloads / Cyrillic custom folder
        let desktop_game = Path::new(r"C:\Users\Ivan\Desktop\CopiMine");
        let desktop_java = Path::new(r"C:\Users\Ivan\Desktop\CopiMine\runtime\java25\bin\java.exe");
        // Legitimate game/Java DLLs inside the custom Desktop game_dir (including \\?\ verbatim paths) are ALLOWED
        assert!(is_suspicious_injected_dll(r"C:\Users\Ivan\Desktop\CopiMine\natives\26.4\lwjgl.dll", desktop_game, desktop_java).is_none());
        assert!(is_suspicious_injected_dll(r"\\?\C:\Users\Ivan\Desktop\CopiMine\runtime\java25\bin\server\jvm.dll", desktop_game, desktop_java).is_none());
        // Cheat DLL sitting right next to it on Desktop OR in a prefix-spoofing sibling folder is STILL BLOCKED!
        assert!(is_suspicious_injected_dll(r"C:\Users\Ivan\Desktop\hook.dll", desktop_game, desktop_java).is_some());
        assert!(is_suspicious_injected_dll(r"C:\Users\Ivan\Desktop\CopiMine_cheat\hook.dll", desktop_game, desktop_java).is_some());
        // Known cheat pattern inside game_dir is STILL BLOCKED!
        assert!(is_suspicious_injected_dll(r"C:\Users\Ivan\Desktop\CopiMine\natives\vape_inject.dll", desktop_game, desktop_java).is_some());

        // Watcher relative path extraction works with \\?\, mixed slashes, and case differences
        let cyr_dir = Path::new(r"E:\Игры\КопиМайн");
        let prefixes = dir_match_prefixes(cyr_dir);
        let rel = extract_watched_rel_path(Path::new(r"\\?\e:\игры\копимайн\mods\SecretCheat.jar"), &prefixes);
        assert_eq!(rel, "mods/secretcheat.jar");
    }
}
