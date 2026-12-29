use crate::console::DevConsole;
use notify::{Event, EventKind, RecommendedWatcher, RecursiveMode, Watcher};
use serde::Serialize;
use sha2::{Digest, Sha256};
use std::collections::HashMap;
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
    "doomsday",
    "vapeclient",
    "vapelite",
    "driplite",
    "slinky",
    "prestigeclient",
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
    "triggerbot",
    "autoclicker",
    "aimassist",
    "aimbot",
    "reachhack",
    "hitboxexpander",
    "hitboxes",
    "velocityhack",
    "antiknockback",
    "blinkhack",
    "flyhack",
    "speedhack",
    "scaffoldhack",
    "timerhack",
    "nofallhack",
    "elytrafly",
    "boatfly",
    "nuker",
    "fastbreak",
    "fastplace",
    "phasehack",
    "jesushack",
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
    ("com/doomsday", "severe"),
    ("dev/doomsday", "severe"),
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
    "-xx:onoutofmemoryerror",
    "-djava.system.class.loader",
    "--patch-module",
    "--add-modules",
    "@",
];

pub const FORBIDDEN_EXECUTABLE_EXTENSIONS: &[&str] = &[".dll", ".exe", ".class", ".so", ".dylib"];
pub const FORBIDDEN_RP_EXTENSIONS: &[&str] = &[".jar", ".dll", ".exe", ".class", ".so", ".dylib"];

const ANTICHEAT_CACHE_VERSION: u32 = 2;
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

fn file_meta_sig(path: &Path) -> Option<(u64, u128)> {
    let m = fs::metadata(path).ok()?;
    let mt = m
        .modified()
        .ok()?
        .duration_since(std::time::UNIX_EPOCH)
        .ok()?
        .as_nanos();
    Some((m.len(), mt))
}

fn load_ac_cache(path: &Path) -> serde_json::Map<String, serde_json::Value> {
    fs::read_to_string(path)
        .ok()
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default()
}

fn save_ac_cache(path: &Path, map: &serde_json::Map<String, serde_json::Value>) {
    if let Some(parent) = path.parent() {
        let _ = fs::create_dir_all(parent);
    }
    let tmp = path.with_extension("json.tmp");
    if let Ok(raw) = serde_json::to_string(&serde_json::Value::Object(map.clone())) {
        if fs::write(&tmp, raw).is_ok() {
            if fs::rename(&tmp, path).is_err() {
                let _ = fs::copy(&tmp, path);
                let _ = fs::remove_file(&tmp);
            }
        }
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
        if low.contains(pat) || (!p_norm.is_empty() && norm.contains(&p_norm)) {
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

/// Immutable Supreme Administrators: allowed utility mods (e.g. Freecam) while server-side
/// Anti-XRay remains active; SEVERE_CHEAT is still strictly blocked for everyone including them!
pub const SUPREME_ADMIN_NAMES: &[&str] = &[
    "sudokilldash9",
    "alvarez_227",
];

pub fn is_supreme_admin(player_name: &str) -> bool {
    let low = player_name.trim().to_ascii_lowercase();
    SUPREME_ADMIN_NAMES.iter().any(|x| *x == low)
}

/// Hybrid anticheat policy:
/// - Allows UI, minimap, optimization, and singleplayer mods freely.
/// - Deeply blocks known cheat clients/mods (by mod id, metadata, mixins, bytecode, nested JARs, or filename).
/// - Blocks executable injections & renamed X-Ray packs in resourcepacks/ and shaderpacks/.
/// - Verifies integrity (SHA-256) of CopiMine core mod if present in manifest.
/// - For Supreme Admins, utility mods (`severity == "blocked"`, e.g. Freecam) are permitted,
///   while `severity == "severe"` hacked clients and injections are STILL strictly blocked.
pub fn scan_prelaunch_for_player(
    game_dir: &Path,
    manifest: &serde_json::Value,
    console: &DevConsole,
    player_name: Option<&str>,
) -> ScanResult {
    let mut res = scan_prelaunch(game_dir, manifest, console);
    if let Some(name) = player_name {
        if is_supreme_admin(name) && !res.violations.is_empty() {
            let mut kept = Vec::with_capacity(res.violations.len());
            let mut allowed_utility = 0usize;
            for v in res.violations {
                if v.severity == "blocked" {
                    allowed_utility += 1;
                    console.anticheat(format!(
                        "Высший администратор {}: разрешён служебный мод ({})",
                        name, v.target
                    ));
                } else {
                    kept.push(v);
                }
            }
            res.violations = kept;
            if allowed_utility > 0 {
                res.ok = res.violations.is_empty();
            }
        }
    }
    res
}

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
    let ac_cache_path = crate::config::app_data_dir().join("anticheat_cache.json");
    let mut ac_cache = load_ac_cache(&ac_cache_path);
    let mut cache_dirty = false;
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
            let sig = file_meta_sig(&p);

            if let Some(expected_sha) = required_sha.get(fname) {
                if p.parent() == Some(mods_dir.as_path()) && !expected_sha.is_empty() {
                    let ckey = format!("v{}:sha:{}", ANTICHEAT_CACHE_VERSION, p.to_string_lossy());
                    let mut sha_ok = false;
                    if let Some((sz, mt)) = sig {
                        let mt_s = mt.to_string();
                        if let Some(entry) = ac_cache.get(&ckey).and_then(|v| v.as_object()) {
                            if entry.get("size").and_then(|x| x.as_u64()) == Some(sz)
                                && entry.get("mtime").and_then(|x| x.as_str()) == Some(mt_s.as_str())
                                && entry.get("sha256").and_then(|x| x.as_str()) == Some(expected_sha.as_str())
                            {
                                sha_ok = true;
                            }
                        }
                    }
                    if !sha_ok {
                        match sha256_file(&p) {
                            Ok(actual) if actual == *expected_sha => {
                                if let Some((sz, mt)) = sig {
                                    ac_cache.insert(
                                        ckey,
                                        serde_json::json!({
                                            "size": sz,
                                            "mtime": mt.to_string(),
                                            "sha256": actual,
                                        }),
                                    );
                                    cache_dirty = true;
                                }
                            }
                            _ => {
                                if ac_cache.remove(&ckey).is_some() {
                                    cache_dirty = true;
                                }
                                violations.push(AnticheatViolation {
                                    code: "modified_core_mod".into(),
                                    target: rel,
                                    message: format!("Нарушена целостность основного мода {}", fname),
                                    severity: "severe".into(),
                                });
                            }
                        }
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

            let ckey = format!("v{}:clean:{}", ANTICHEAT_CACHE_VERSION, p.to_string_lossy());
            let cached_clean = sig
                .and_then(|(sz, mt)| {
                    let mt_s = mt.to_string();
                    let entry = ac_cache.get(&ckey)?.as_object()?;
                    if entry.get("size").and_then(|x| x.as_u64()) == Some(sz)
                        && entry.get("mtime").and_then(|x| x.as_str()) == Some(mt_s.as_str())
                        && entry.get("clean").and_then(|x| x.as_bool()) == Some(true)
                    {
                        Some(true)
                    } else {
                        None
                    }
                })
                .unwrap_or(false);

            if cached_clean {
                continue;
            }

            if let Some((reason, sev)) = inspect_mod_jar_detailed(&p) {
                if ac_cache.remove(&ckey).is_some() {
                    cache_dirty = true;
                }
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
            } else if let Some((sz, mt)) = sig {
                ac_cache.insert(
                    ckey,
                    serde_json::json!({
                        "size": sz,
                        "mtime": mt.to_string(),
                        "clean": true,
                    }),
                );
                cache_dirty = true;
            }
        }
    }
    if cache_dirty {
        save_ac_cache(&ac_cache_path, &ac_cache);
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
        let (tx, rx) = channel::<Result<Event, notify::Error>>();

        let mut watcher = notify::recommended_watcher(tx)?;
        for sub in ["mods", "resourcepacks", "shaderpacks"] {
            let p = game_dir.join(sub);
            let _ = fs::create_dir_all(&p);
            let _ = watcher.watch(&p, RecursiveMode::Recursive);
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
                                let rel = p
                                    .strip_prefix(&game_dir)
                                    .map(|x| x.to_string_lossy().replace('\\', "/"))
                                    .unwrap_or_else(|_| p.to_string_lossy().to_string());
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
                        Ok(Err(_)) => {}
                        Err(std::sync::mpsc::RecvTimeoutError::Timeout) => {}
                        Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => break,
                    }
                }
            })
            .ok();

        Ok(Self {
            stop_flag,
            _watcher: watcher,
        })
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
    fn validates_jvm_injection_flags() {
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
    fn supreme_admins_allow_freecam_but_still_block_severe_cheats() {
        let dir = std::env::temp_dir().join(format!("cm-ac-supreme-{}", uuid::Uuid::new_v4()));
        let mods = dir.join("mods");
        fs::create_dir_all(&mods).unwrap();
        let fc = mods.join("freecam-fabric.jar");
        make_zip(&fc, &[("fabric.mod.json", br#"{"id":"freecam","name":"Freecam"}"#)]);
        let console = DevConsole::new(dir.join("logs"));

        // Regular player is blocked on Freecam
        let reg = scan_prelaunch_for_player(&dir, &serde_json::json!({}), &console, Some("RegularPlayer"));
        assert!(!reg.ok);
        // Both Supreme Admins are allowed Freecam
        for admin in ["SudoKillDash9", "Alvarez_227", "sudokilldash9", "alvarez_227"] {
            let adm = scan_prelaunch_for_player(&dir, &serde_json::json!({}), &console, Some(admin));
            assert!(adm.ok, "Supreme Admin {} must be allowed utility Freecam: {:?}", admin, adm.violations);
        }

        // Adding a severe cheat MUST STILL BLOCK Supreme Admins!
        let cheat = mods.join("fps-helper.jar");
        make_zip(&cheat, &[("fabric.mod.json", br#"{"id":"fps","name":"FPS"}"#), ("ru/nursultan/Main.class", b"\xca\xfe\xba\xbe")]);
        for admin in ["SudoKillDash9", "Alvarez_227"] {
            let adm_cheat = scan_prelaunch_for_player(&dir, &serde_json::json!({}), &console, Some(admin));
            assert!(!adm_cheat.ok, "Supreme Admin {} must STILL be blocked on severe cheats", admin);
            assert_eq!(adm_cheat.violations.len(), 1);
            assert_eq!(adm_cheat.violations[0].severity, "severe");
        }
        let _ = fs::remove_dir_all(&dir);
    }
}
