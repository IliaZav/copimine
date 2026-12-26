use crate::console::DevConsole;
use notify::{Event, EventKind, RecommendedWatcher, RecursiveMode, Watcher};
use serde::Serialize;
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fs::{self, File};
use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::mpsc::channel;
use std::sync::{Arc, Mutex};
use std::thread;
use zip::ZipArchive;

/// Known cheat families (checked against mod id, name, JAR inner packages & filename).
pub const BLACKLIST_MOD_PATTERNS: &[&str] = &[
    "meteor-client",
    "meteorclient",
    "wurst",
    "liquidbounce",
    "aristois",
    "bleachhack",
    "thunderhack",
    "catlean",
    "combatant",
    "fdpclient",
    "boze",
    "rusherhack",
    "nursultan",
    "expensive",
    "celestial",
    "doomsday",
    "impact",
    "baritone",
    "seedcracker",
    "seedray",
    "chestesp",
    "chestfinder",
    "playerradar",
    "cheatutils",
    "entityesp",
    "storageesp",
    "advancedxray",
    "xray",
    "x-ray",
    "autototem",
    "autoclicker",
    "killaura",
    "crystalaura",
    "litematica-printer",
    "freecam",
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

pub const FORBIDDEN_RP_EXTENSIONS: &[&str] = &[".jar", ".dll", ".exe", ".class", ".so", ".dylib"];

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
                });
                break;
            }
        }
    }
    violations
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AnticheatViolation {
    pub code: String,
    pub target: String,
    pub message: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ScanResult {
    pub ok: bool,
    pub violations: Vec<AnticheatViolation>,
    pub checked_mods: usize,
    pub checked_rps: usize,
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

pub fn is_blacklisted_text(s: &str) -> Option<&'static str> {
    let low = s.to_ascii_lowercase();
    for pat in BLACKLIST_MOD_PATTERNS {
        if low.contains(pat) {
            return Some(pat);
        }
    }
    None
}

/// Inspect a mod JAR's fabric.mod.json (id/name/description) and internal package paths
/// so renaming wurst.jar -> fps-boost.jar is still caught.
pub fn inspect_mod_jar(path: &Path) -> Option<String> {
    let fname = path.file_name().and_then(|x| x.to_str()).unwrap_or("");
    if let Some(hit) = is_blacklisted_text(fname) {
        return Some(format!("совпадение в имени файла: {}", hit));
    }

    let file = File::open(path).ok()?;
    let mut archive = ZipArchive::new(file).ok()?;

    // 1. Check fabric.mod.json metadata (capped at 256 KiB against ZIP bombs)
    if let Ok(entry) = archive.by_name("fabric.mod.json") {
        let mut txt = String::new();
        if entry.take(256 * 1024).read_to_string(&mut txt).is_ok() {
            if let Ok(v) = serde_json::from_str::<serde_json::Value>(&txt) {
                for field in ["id", "name"] {
                    if let Some(val) = v.get(field).and_then(|x| x.as_str()) {
                        if let Some(hit) = is_blacklisted_text(val) {
                            return Some(format!("fabric.mod.json ({}): {}", field, hit));
                        }
                    }
                }
            }
        }
    }

    // 2. Check package names inside JAR (cap at 5000 entries to stay fast while defeating small padding)
    let limit = archive.len().min(5000);
    for i in 0..limit {
        if let Ok(e) = archive.by_index(i) {
            let name = e.name().to_ascii_lowercase();
            if name.ends_with(".class") {
                for pat in [
                    "meteordevelopment/meteorclient",
                    "net/wurstclient",
                    "net/ccbluex/liquidbounce",
                    "me/deftware/client",
                    "org/bleachhack",
                    "thunder/hack",
                    "baritone/",
                    "kaptainwutax/seedcracker",
                ] {
                    if name.contains(pat) {
                        return Some(format!("внутренняя сигнатура класса: {}", pat));
                    }
                }
            }
        }
    }
    None
}

/// Hybrid anticheat policy:
/// - Allows UI, minimap, optimization, and singleplayer mods freely.
/// - Blocks known cheat clients/mods (by mod id, JAR signature, or filename).
/// - Blocks executable injections in resourcepacks/ and dangerous JVM flags.
/// - Verifies integrity (SHA-256) of CopiMine core mod if present in manifest.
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

    // 3. Scan mods/ against blacklist + core mod hash
    let mods_dir = game_dir.join("mods");
    if mods_dir.exists() {
        if let Ok(entries) = fs::read_dir(&mods_dir) {
            for ent in entries.flatten() {
                let p = ent.path();
                if !p.is_file() {
                    continue;
                }
                let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
                let ext_low = p.extension().and_then(|x| x.to_str()).unwrap_or("").to_ascii_lowercase();
                if ext_low != "jar" {
                    continue;
                }
                checked_mods += 1;

                if let Some(expected_sha) = required_sha.get(fname) {
                    if !expected_sha.is_empty() {
                        match sha256_file(&p) {
                            Ok(actual) if actual == *expected_sha => {}
                            _ => {
                                violations.push(AnticheatViolation {
                                    code: "modified_core_mod".into(),
                                    target: format!("mods/{}", fname),
                                    message: format!("Нарушена целостность основного мода {}", fname),
                                });
                            }
                        }
                    }
                    continue;
                }

                if let Some(reason) = inspect_mod_jar(&p) {
                    violations.push(AnticheatViolation {
                        code: "blacklisted_cheat_mod".into(),
                        target: format!("mods/{}", fname),
                        message: format!("Запрещённый чит-мод {} ({})", fname, reason),
                    });
                }
            }
        }
    }

    // 4. Scan resourcepacks/ for executable files or obvious xray packs
    let rp_dir = game_dir.join("resourcepacks");
    if rp_dir.exists() {
        if let Ok(entries) = fs::read_dir(&rp_dir) {
            for ent in entries.flatten() {
                let p = ent.path();
                if !p.is_file() {
                    continue;
                }
                checked_rps += 1;
                let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
                let low = fname.to_ascii_lowercase();
                if FORBIDDEN_RP_EXTENSIONS.iter().any(|ext| low.ends_with(ext)) {
                    violations.push(AnticheatViolation {
                        code: "forbidden_resourcepack_file".into(),
                        target: format!("resourcepacks/{}", fname),
                        message: format!("Запрещённый исполняемый файл в resourcepacks: {}", fname),
                    });
                } else if low.contains("xray") || low.contains("x-ray") {
                    violations.push(AnticheatViolation {
                        code: "xray_resourcepack".into(),
                        target: format!("resourcepacks/{}", fname),
                        message: format!("Обнаружен X-Ray ресурспак: {}", fname),
                    });
                }
            }
        }
    }

    let ok = violations.is_empty();
    if ok {
        console.anticheat(format!(
            "Pre-launch проверка пройдена (модов: {}, ресурспаков: {}, политика: чёрный список + целостность CopiMine).",
            checked_mods, checked_rps
        ));
    } else {
        for v in &violations {
            console.anticheat(format!("НАРУШЕНИЕ: {}", v.message));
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
        for sub in ["mods", "resourcepacks"] {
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
                                if !p.is_file() {
                                    continue;
                                }
                                let rel = p
                                    .strip_prefix(&game_dir)
                                    .map(|x| x.to_string_lossy().replace('\\', "/"))
                                    .unwrap_or_else(|_| p.to_string_lossy().to_string());
                                let low = rel.to_ascii_lowercase();
                                if low.starts_with("mods/") && low.ends_with(".jar") {
                                    if let Some(reason) = inspect_mod_jar(&p) {
                                        let v = AnticheatViolation {
                                            code: "runtime_cheat_mod".into(),
                                            target: rel.clone(),
                                            message: format!("Во время игры добавлен чит-мод {} ({})", rel, reason),
                                        };
                                        console.anticheat(format!("RUNTIME: {}", v.message));
                                        cb(v);
                                    }
                                } else if low.starts_with("resourcepacks/") {
                                    if FORBIDDEN_RP_EXTENSIONS.iter().any(|e| low.ends_with(e))
                                        || low.contains("xray")
                                        || low.contains("x-ray")
                                    {
                                        let v = AnticheatViolation {
                                            code: "runtime_forbidden_rp".into(),
                                            target: rel.clone(),
                                            message: format!("Во время игры добавлен запрещённый ресурспак: {}", rel),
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

    #[test]
    fn detects_blacklisted_names_and_allows_ui_mods() {
        assert!(is_blacklisted_text("meteor-client-0.5.9.jar").is_some());
        assert!(is_blacklisted_text("Wurst-Client-v7.jar").is_some());
        assert!(is_blacklisted_text("xray-ultimate-pack.zip").is_some());
        assert!(is_blacklisted_text("sodium-fabric-0.6.jar").is_none());
        assert!(is_blacklisted_text("iris-fabric-1.8.jar").is_none());
        assert!(is_blacklisted_text("xaeros-minimap.jar").is_none());
    }

    #[test]
    fn detects_renamed_cheat_jar_via_fabric_mod_json() {
        let dir = std::env::temp_dir().join(format!("cm-ac-test-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();
        let jar = dir.join("fps-boost.jar");
        let f = File::create(&jar).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        zw.start_file("fabric.mod.json", zip::write::SimpleFileOptions::default()).unwrap();
        zw.write_all(br#"{"id":"wurst","name":"FPS Boost Fake"}"#).unwrap();
        zw.finish().unwrap();
        let hit = inspect_mod_jar(&jar);
        let _ = fs::remove_dir_all(&dir);
        assert!(hit.is_some(), "Renamed cheat jar must be caught via fabric.mod.json");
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
        assert_eq!(res.violations[0].code, "blacklisted_cheat_mod");
    }

    #[test]
    fn validates_jvm_injection_flags() {
        let bad = vec!["-Xmx6G".to_string(), "-javaagent:cheat.jar".to_string()];
        assert_eq!(validate_jvm_args(&bad).len(), 1);
        let ok = vec!["-Xmx6G".to_string(), "-XX:+UseG1GC".to_string()];
        assert!(validate_jvm_args(&ok).is_empty());
    }
}
