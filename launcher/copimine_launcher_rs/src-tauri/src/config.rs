use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::RwLock;

pub const DEFAULT_BASE_URL: &str = "https://copimine.ru";
pub const TARGET_MC_VERSION: &str = "26.4";
pub const TARGET_FABRIC_LOADER: &str = "0.20.1";
pub const MIN_JAVA_MAJOR: u32 = 25;
pub const APP_VERSION: &str = env!("CARGO_PKG_VERSION");
pub const CURRENT_CONFIG_VERSION: u32 = 2;

const VALID_RESOLUTIONS: &[&str] = &["1280x720", "1920x1080", "2560x1440"];

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LauncherSettings {
    #[serde(default = "default_config_version")]
    pub config_version: u32,
    #[serde(default = "default_base_url")]
    pub base_url: String,
    #[serde(default = "default_ram")]
    pub ram_gb: u32,
    #[serde(default = "default_resolution")]
    pub resolution: String,
    #[serde(default)]
    pub fullscreen: bool,
    #[serde(default = "default_game_dir_str")]
    pub game_dir: String,
    /// True once the user explicitly confirmed or moved their game folder (or an install already exists).
    #[serde(default)]
    pub game_dir_confirmed: bool,
    #[serde(default = "default_true")]
    pub auto_update_game: bool,
    #[serde(default = "default_true")]
    pub auto_update_launcher: bool,
    #[serde(default)]
    pub night_mode: bool,
    #[serde(default = "default_theme")]
    pub theme_override: String,
    #[serde(default)]
    pub curseforge_api_key: String,
    #[serde(default)]
    pub low_motion: bool,
    #[serde(default = "default_true")]
    pub show_pets: bool,
    /// Explicit transparent opt-in: NEVER upload crash logs silently before user consent.
    #[serde(default)]
    pub send_crash_reports: bool,
    /// Tracks whether the user already answered the first-error crash-log consent dialog.
    #[serde(default)]
    pub crash_consent_asked: bool,
    /// Marks game session as launched via CopiMine Launcher (without uploading logs).
    #[serde(default = "default_true")]
    pub send_launcher_presence: bool,
    /// Hybrid P2P + server update distribution (pauses automatically while Minecraft runs).
    #[serde(default = "default_true")]
    pub p2p_enabled: bool,
    /// Gentle upload cap in MiB/s so seeding never lags other apps.
    #[serde(default = "default_p2p_cap")]
    pub p2p_upload_mbps: u32,
    /// Tracks whether initial Russian default language check for options.txt already ran.
    #[serde(default)]
    pub default_lang_applied: bool,
    /// Tracks whether initial GUI scale = 2 default check for options.txt already ran.
    #[serde(default)]
    pub default_gui_scale_applied: bool,
    /// Preserve unknown fields written by future or legacy launcher versions across migrations.
    #[serde(flatten)]
    pub extra: serde_json::Map<String, serde_json::Value>,
}

fn default_config_version() -> u32 { 0 }
fn default_base_url() -> String { DEFAULT_BASE_URL.to_string() }
fn default_ram() -> u32 { 6 }
fn default_resolution() -> String { "1920x1080".to_string() }
fn default_true() -> bool { true }
fn default_p2p_cap() -> u32 { 2 }
fn default_theme() -> String { "auto".to_string() }
fn default_game_dir_str() -> String { default_game_dir().to_string_lossy().to_string() }

pub fn is_allowed_base_url(raw: &str) -> bool {
    let u = raw.trim().trim_end_matches('/');
    let Ok(parsed) = reqwest::Url::parse(u) else {
        return false;
    };
    let host = parsed.host_str().unwrap_or("").to_ascii_lowercase();
    if parsed.scheme() == "https" && (host == "copimine.ru" || host.ends_with(".copimine.ru")) {
        return parsed.username().is_empty() && parsed.password().is_none();
    }
    #[cfg(any(debug_assertions, test))]
    {
        if (parsed.scheme() == "http" || parsed.scheme() == "https")
            && (host == "127.0.0.1" || host == "localhost" || host == "::1")
        {
            return true;
        }
    }
    false
}

pub fn app_data_dir() -> PathBuf {
    #[cfg(any(debug_assertions, test))]
    if let Ok(ov) = std::env::var("COPIMINE_APPDATA_DIR") {
        if !ov.trim().is_empty() {
            return PathBuf::from(ov.trim());
        }
    }
    dirs::config_dir()
        .unwrap_or_else(|| PathBuf::from("."))
        .join("CopimineLauncher")
}

pub fn local_data_dir() -> PathBuf {
    #[cfg(any(debug_assertions, test))]
    if let Ok(ov) = std::env::var("COPIMINE_LOCALDATA_DIR") {
        if !ov.trim().is_empty() {
            return PathBuf::from(ov.trim());
        }
    }
    dirs::data_local_dir()
        .unwrap_or_else(|| PathBuf::from("."))
        .join("CopiMine")
}

pub fn default_game_dir() -> PathBuf {
    if cfg!(windows) && Path::new("D:\\").exists() {
        return PathBuf::from("D:\\Games\\CopiMine");
    }
    local_data_dir().join("Game")
}

pub fn system_ram_gb() -> u32 {
    #[cfg(windows)]
    unsafe {
        use windows_sys::Win32::System::SystemInformation::{GlobalMemoryStatusEx, MEMORYSTATUSEX};
        let mut stat: MEMORYSTATUSEX = std::mem::zeroed();
        stat.dwLength = std::mem::size_of::<MEMORYSTATUSEX>() as u32;
        if GlobalMemoryStatusEx(&mut stat) != 0 {
            let gb = (stat.ullTotalPhys as f64 / (1024.0 * 1024.0 * 1024.0)).round() as u32;
            return gb.max(4);
        }
    }
    16
}

/// Safe maximum RAM slider value leaving at least ~2 GB headroom for Windows & browser.
pub fn recommended_max_ram_gb(total_gb: u32) -> u32 {
    total_gb.saturating_sub(2).clamp(4, 32)
}

impl Default for LauncherSettings {
    fn default() -> Self {
        let mut s = Self {
            config_version: CURRENT_CONFIG_VERSION,
            base_url: default_base_url(),
            ram_gb: 6,
            resolution: default_resolution(),
            fullscreen: false,
            game_dir: default_game_dir_str(),
            game_dir_confirmed: false,
            auto_update_game: true,
            auto_update_launcher: true,
            night_mode: false,
            theme_override: default_theme(),
            curseforge_api_key: String::new(),
            low_motion: false,
            show_pets: true,
            send_crash_reports: false,
            crash_consent_asked: false,
            send_launcher_presence: true,
            p2p_enabled: true,
            p2p_upload_mbps: 2,
            default_lang_applied: false,
            default_gui_scale_applied: false,
            extra: serde_json::Map::new(),
        };
        s.normalize();
        s
    }
}

/// Migrates legacy settings JSON (v0/v1) forward while preserving unknown future keys.
pub fn migrate_settings_json(raw: &str) -> Option<LauncherSettings> {
    let mut cfg = serde_json::from_str::<LauncherSettings>(raw).ok()?;
    if cfg.config_version < CURRENT_CONFIG_VERSION {
        // Legacy configs without explicit consent field stay strictly opt-in.
        if !cfg.crash_consent_asked {
            cfg.send_crash_reports = false;
        }
        cfg.config_version = CURRENT_CONFIG_VERSION;
    }
    cfg.normalize();
    Some(cfg)
}

impl LauncherSettings {
    pub fn normalize_with_total(&mut self, total_ram_gb: u32) {
        let u = self.base_url.trim().trim_end_matches('/');
        if is_allowed_base_url(u) {
            self.base_url = u.to_string();
        } else {
            self.base_url = DEFAULT_BASE_URL.to_string();
        }
        let max_ram = recommended_max_ram_gb(total_ram_gb);
        self.ram_gb = self.ram_gb.clamp(2, max_ram);
        let res = self.resolution.replace(' ', "").replace('×', "x");
        if VALID_RESOLUTIONS.contains(&res.as_str()) {
            self.resolution = res;
        } else {
            self.resolution = "1920x1080".to_string();
        }
        if self.game_dir.trim().is_empty() {
            self.game_dir = default_game_dir_str();
        }
        if self.theme_override.trim().is_empty() {
            self.theme_override = "auto".to_string();
        }
        self.p2p_upload_mbps = self.p2p_upload_mbps.clamp(1, 50);
    }

    pub fn normalize(&mut self) {
        self.normalize_with_total(system_ram_gb());
    }

    pub fn parse_resolution(&self) -> (u32, u32) {
        let parts: Vec<&str> = self.resolution.split('x').collect();
        if parts.len() == 2 {
            let w = parts[0].parse::<u32>().unwrap_or(1920);
            let h = parts[1].parse::<u32>().unwrap_or(1080);
            return (w, h);
        }
        (1920, 1080)
    }

    /// Build fast-startup JVM memory + library arguments matching the user's RAM slider setting.
    pub fn build_jvm_args(&self, natives_dir: &Path) -> Vec<String> {
        let xmx = self.ram_gb.max(2);
        let xms = xmx.min(1);
        vec![
            format!("-Xmx{}G", xmx),
            format!("-Xms{}G", xms),
            format!("-Djava.library.path={}", natives_dir.display()),
            "-Djava.net.preferIPv4Stack=true".to_string(),
            "-XX:+UseCompactObjectHeaders".to_string(),
            "-XX:+UseG1GC".to_string(),
            "-XX:MaxGCPauseMillis=100".to_string(),
            "-XX:SoftRefLRUPolicyMSPerMB=50".to_string(),
            "-XX:+UnlockExperimentalVMOptions".to_string(),
            "-XX:+DisableExplicitGC".to_string(),
            "-XX:G1NewSizePercent=30".to_string(),
            "-XX:G1MaxNewSizePercent=40".to_string(),
            "-XX:G1HeapRegionSize=8M".to_string(),
            "-XX:G1ReservePercent=20".to_string(),
            "-XX:G1HeapWastePercent=5".to_string(),
            "-XX:G1MixedGCCountTarget=4".to_string(),
            "-XX:InitiatingHeapOccupancyPercent=15".to_string(),
            "-XX:G1MixedGCLiveThresholdPercent=90".to_string(),
            "-XX:G1RSetUpdatingPauseTimePercent=5".to_string(),
            "-XX:SurvivorRatio=32".to_string(),
            "-XX:+PerfDisableSharedMem".to_string(),
            "-XX:MaxTenuringThreshold=1".to_string(),
        ]
    }

    pub fn to_ui_json(&self) -> serde_json::Value {
        let (w, h) = self.parse_resolution();
        let total = system_ram_gb();
        let max_ram = recommended_max_ram_gb(total);
        serde_json::json!({
            "baseUrl": self.base_url,
            "ramGb": self.ram_gb,
            "maxRamGb": max_ram,
            "totalRamGb": total,
            "resolution": self.resolution,
            "width": w,
            "height": h,
            "fullscreen": self.fullscreen,
            "gameDir": self.game_dir,
            "gameDirConfirmed": self.game_dir_confirmed,
            "autoUpdateGame": self.auto_update_game,
            "autoUpdateLauncher": self.auto_update_launcher,
            "nightMode": self.night_mode,
            "themeTime": if self.night_mode { "night" } else { "day" },
            "themeOverride": self.theme_override,
            "curseforgeApiKey": self.curseforge_api_key,
            "lowMotion": self.low_motion,
            "showPets": self.show_pets,
            "sendCrashReports": self.send_crash_reports,
            "crashConsentAsked": self.crash_consent_asked,
            "sendLauncherPresence": self.send_launcher_presence,
            "p2pEnabled": self.p2p_enabled,
            "p2pUploadMbps": self.p2p_upload_mbps,
        })
    }
}

pub struct ConfigStore {
    data_dir: PathBuf,
    path: PathBuf,
    inner: RwLock<LauncherSettings>,
}

impl ConfigStore {
    pub fn load() -> Self {
        let data_dir = app_data_dir();
        let _ = fs::create_dir_all(&data_dir);
        let path = data_dir.join("settings.json");
        let settings = if path.exists() {
            fs::read_to_string(&path)
                .ok()
                .and_then(|s| migrate_settings_json(&s))
                .unwrap_or_default()
        } else {
            let cfg = LauncherSettings::default();
            let _ = Self::write_file(&path, &cfg);
            cfg
        };
        Self {
            data_dir,
            path,
            inner: RwLock::new(settings),
        }
    }

    fn write_file(path: &Path, cfg: &LauncherSettings) -> std::io::Result<()> {
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)?;
        }
        let tmp = path.with_extension("json.tmp");
        let data = serde_json::to_string_pretty(cfg)
            .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
        fs::write(&tmp, data)?;
        fs::rename(&tmp, path)?;
        Ok(())
    }

    pub fn data_dir(&self) -> PathBuf {
        self.data_dir.clone()
    }

    pub fn logs_dir(&self) -> PathBuf {
        let p = self.data_dir.join("logs");
        let _ = fs::create_dir_all(&p);
        p
    }

    pub fn get(&self) -> LauncherSettings {
        self.inner.read().unwrap().clone()
    }

    pub fn set_game_dir(&self, new_dir: &str) -> Result<LauncherSettings, String> {
        let clean = new_dir.trim();
        if clean.is_empty() {
            return Err("Пустой путь папки игры.".into());
        }
        let normalized = crate::game_move::strip_verbatim_prefix(Path::new(clean))
            .to_string_lossy()
            .to_string();
        let mut cfg = self.inner.write().unwrap();
        let prev = cfg.game_dir.clone();
        let prev_conf = cfg.game_dir_confirmed;
        cfg.game_dir = normalized;
        cfg.game_dir_confirmed = true;
        cfg.normalize();
        if let Err(e) = Self::write_file(&self.path, &cfg) {
            cfg.game_dir = prev;
            cfg.game_dir_confirmed = prev_conf;
            return Err(format!("Не удалось сохранить settings.json: {}", e));
        }
        Ok(cfg.clone())
    }

    pub fn update(&self, patch: &serde_json::Value) -> LauncherSettings {
        let mut cfg = self.inner.write().unwrap();
        if let Some(obj) = patch.as_object() {
            #[cfg(any(debug_assertions, test))]
            if let Some(v) = obj.get("baseUrl").and_then(|x| x.as_str()) {
                if is_allowed_base_url(v) {
                    cfg.base_url = v.to_string();
                }
            }
            if let Some(v) = obj.get("ramGb").and_then(|x| x.as_u64()) {
                cfg.ram_gb = v as u32;
            }
            if let Some(v) = obj.get("resolution").and_then(|x| x.as_str()) {
                cfg.resolution = v.to_string();
            } else if let (Some(w), Some(h)) = (
                obj.get("width").and_then(|x| x.as_u64()),
                obj.get("height").and_then(|x| x.as_u64()),
            ) {
                cfg.resolution = format!("{}x{}", w, h);
            }
            if let Some(v) = obj.get("fullscreen").and_then(|x| x.as_bool()) {
                cfg.fullscreen = v;
            }
            if let Some(v) = obj.get("gameDir").and_then(|x| x.as_str()) {
                cfg.game_dir = v.to_string();
            }
            if let Some(v) = obj.get("autoUpdateGame").and_then(|x| x.as_bool()) {
                cfg.auto_update_game = v;
            }
            if let Some(v) = obj.get("autoUpdateLauncher").and_then(|x| x.as_bool()) {
                cfg.auto_update_launcher = v;
            }
            if let Some(v) = obj.get("nightMode").and_then(|x| x.as_bool()) {
                cfg.night_mode = v;
            } else if let Some(v) = obj.get("themeTime").and_then(|x| x.as_str()) {
                cfg.night_mode = v.eq_ignore_ascii_case("night");
            }
            if let Some(v) = obj.get("themeOverride").and_then(|x| x.as_str()) {
                cfg.theme_override = v.to_string();
            }
            if let Some(v) = obj.get("curseforgeApiKey").and_then(|x| x.as_str()) {
                cfg.curseforge_api_key = v.trim().to_string();
            }
            if let Some(v) = obj.get("lowMotion").and_then(|x| x.as_bool()) {
                cfg.low_motion = v;
            }
            if let Some(v) = obj.get("showPets").and_then(|x| x.as_bool()) {
                cfg.show_pets = v;
            }
            if let Some(v) = obj.get("sendCrashReports").and_then(|x| x.as_bool()) {
                cfg.send_crash_reports = v;
                // User explicitly changed setting in UI -> mark consent answered
                cfg.crash_consent_asked = true;
            }
            if let Some(v) = obj.get("crashConsentAsked").and_then(|x| x.as_bool()) {
                cfg.crash_consent_asked = v;
            }
            if let Some(v) = obj.get("sendLauncherPresence").and_then(|x| x.as_bool()) {
                cfg.send_launcher_presence = v;
            }
            if let Some(v) = obj.get("p2pEnabled").and_then(|x| x.as_bool()) {
                cfg.p2p_enabled = v;
            }
            if let Some(v) = obj.get("p2pUploadMbps").and_then(|x| x.as_u64()) {
                cfg.p2p_upload_mbps = (v as u32).clamp(1, 50);
            }
            if let Some(v) = obj.get("defaultLangApplied").and_then(|x| x.as_bool()) {
                cfg.default_lang_applied = v;
            }
            if let Some(v) = obj.get("defaultGuiScaleApplied").and_then(|x| x.as_bool()) {
                cfg.default_gui_scale_applied = v;
            }
        }
        cfg.normalize();
        let _ = Self::write_file(&self.path, &cfg);
        cfg.clone()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_crash_consent_is_strictly_opt_in() {
        let cfg = LauncherSettings::default();
        assert!(!cfg.send_crash_reports, "must NEVER silently upload crash logs before consent");
        assert!(!cfg.crash_consent_asked);
    }

    #[test]
    fn ram_clamping_and_jvm_args_match_slider_exactly() {
        let mut cfg = LauncherSettings::default();
        cfg.ram_gb = 10;
        cfg.normalize_with_total(16);
        assert_eq!(cfg.ram_gb, 10);
        let args = cfg.build_jvm_args(Path::new(r"D:\Games\CopiMine\natives\26.4"));
        assert_eq!(args[0], "-Xmx10G");
        assert_eq!(args[1], "-Xms1G");
        assert!(args.iter().any(|a| a == "-XX:+UseG1GC"));
        assert!(args.iter().any(|a| a == "-Djava.net.preferIPv4Stack=true"));
        assert!(args.iter().any(|a| a == "-XX:+UseCompactObjectHeaders"));
        assert!(args.iter().any(|a| a == "-XX:SoftRefLRUPolicyMSPerMB=50"));
        assert!(crate::anticheat::validate_jvm_args(&args).is_empty());
        assert!(!args.iter().any(|a| a.contains("AlwaysPreTouch")));

        cfg.ram_gb = 64;
        cfg.normalize_with_total(32);
        assert_eq!(cfg.ram_gb, 30);
        let args30 = cfg.build_jvm_args(Path::new(r"D:\Games\CopiMine\natives\26.4"));
        assert_eq!(args30[0], "-Xmx30G");
        assert_eq!(args30[1], "-Xms1G");

        cfg.ram_gb = 1;
        cfg.normalize_with_total(8);
        assert_eq!(cfg.ram_gb, 2);
        let args2 = cfg.build_jvm_args(Path::new(r"D:\Games\CopiMine\natives\26.4"));
        assert_eq!(args2[0], "-Xmx2G");
        assert_eq!(args2[1], "-Xms1G");
    }

    #[test]
    fn recommended_max_ram_leaves_headroom_for_os() {
        assert_eq!(recommended_max_ram_gb(8), 6);
        assert_eq!(recommended_max_ram_gb(16), 14);
        assert_eq!(recommended_max_ram_gb(32), 30);
        assert_eq!(recommended_max_ram_gb(64), 32);
    }

    #[test]
    fn migrates_legacy_config_and_preserves_unknown_future_fields() {
        let raw = r#"{"ramGb": 8, "sendCrashReports": true, "futureRewriteKey": "keep-me"}"#;
        let cfg = migrate_settings_json(raw).unwrap();
        assert_eq!(cfg.config_version, CURRENT_CONFIG_VERSION);
        assert_eq!(cfg.ram_gb, 8);
        assert!(!cfg.send_crash_reports, "legacy unconsented crash flag must remain opt-in");
        assert_eq!(
            cfg.extra.get("futureRewriteKey").and_then(|v| v.as_str()),
            Some("keep-me")
        );
    }
}
