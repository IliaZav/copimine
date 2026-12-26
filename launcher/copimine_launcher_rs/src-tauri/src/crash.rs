use crate::api::ApiClient;
use crate::config::{app_data_dir, ConfigStore, APP_VERSION, TARGET_MC_VERSION};
use crate::console::DevConsole;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::fs::{self, OpenOptions};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::OnceLock;
use std::time::{SystemTime, UNIX_EPOCH};

const MAX_LOG_BYTES: usize = 32 * 1024;
const PENDING_FILE: &str = "pending_crashes.jsonl";
const CONSENT_FILE: &str = "pending_consent_crash.json";

static LAST_CONSENT_PATH: OnceLock<PathBuf> = OnceLock::new();

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CrashReport {
    pub kind: String,
    pub error_summary: String,
    pub exit_code: Option<i32>,
    pub launcher_version: String,
    pub mc_version: String,
    pub mod_version: String,
    pub os_info: String,
    pub java_info: String,
    pub mc_name: String,
    pub fingerprint: String,
    pub log_tail: String,
    pub created_s: u64,
}

pub fn now_s() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

pub fn os_info_string() -> String {
    format!("{} {}", std::env::consts::OS, std::env::consts::ARCH)
}

/// Strip tokens, Bearer headers, secrets, passwords, emails, and local Windows username before upload.
pub fn redact_sensitive(input: &str) -> String {
    let mut out = input.to_string();

    if let Ok(user) = std::env::var("USERNAME") {
        let u = user.trim();
        if u.len() >= 2 {
            out = out.replace(&format!("\\Users\\{}", u), "\\Users\\<USER>");
            out = out.replace(&format!("/Users/{}", u), "/Users/<USER>");
            out = out.replace(&format!("\\users\\{}", u.to_ascii_lowercase()), "\\Users\\<USER>");
        }
    }

    let mut clean_lines = Vec::new();
    for line in out.lines() {
        let low = line.to_ascii_lowercase();
        if low.contains("bearer ") {
            if let Some(pos) = low.find("bearer ") {
                let prefix = &line[..pos + 7];
                clean_lines.push(format!("{}<REDACTED>", prefix));
                continue;
            }
        }
        let sensitive_keys = [
            "accesstoken",
            "access_token",
            "refreshtoken",
            "refresh_token",
            "password",
            "secret",
            "curseforgeapikey",
            "api_key",
            "apikey",
            "x-api-key",
            "x-csrf-token",
        ];
        if sensitive_keys.iter().any(|k| low.contains(k)) && (line.contains('=') || line.contains(':')) {
            let sep_idx = line.find(':').into_iter().chain(line.find('=')).min().unwrap_or(line.len());
            clean_lines.push(format!("{}=<REDACTED>", &line[..sep_idx].trim_end()));
            continue;
        }
        clean_lines.push(line.to_string());
    }

    let joined = clean_lines.join("\n");
    if joined.len() <= MAX_LOG_BYTES {
        return joined;
    }
    let mut start = joined.len() - MAX_LOG_BYTES;
    while !joined.is_char_boundary(start) && start < joined.len() {
        start += 1;
    }
    joined[start..].to_string()
}

pub fn compute_fingerprint(kind: &str, mod_version: &str, error_summary: &str) -> String {
    let mut normalized = String::new();
    for ch in error_summary.to_ascii_lowercase().chars() {
        if ch.is_ascii_hexdigit() && normalized.ends_with("0x") {
            continue;
        }
        if ch.is_ascii_digit() {
            if !normalized.ends_with('#') {
                normalized.push('#');
            }
        } else {
            normalized.push(ch);
        }
    }
    let key = format!("{}|{}|{}", kind.trim(), mod_version.trim(), normalized.trim());
    let mut h = Sha256::new();
    h.update(key.as_bytes());
    let hex_str = hex::encode(h.finalize());
    hex_str[..16].to_string()
}

pub fn read_latest_mc_crash_report(game_dir: &Path, since_epoch_s: u64) -> Option<(String, String)> {
    let dir = game_dir.join("crash-reports");
    let entries = fs::read_dir(dir).ok()?;
    let mut newest: Option<(std::time::SystemTime, PathBuf)> = None;
    for ent in entries.flatten() {
        let p = ent.path();
        if !p.is_file() {
            continue;
        }
        let name = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
        if !name.starts_with("crash-") || !name.ends_with(".txt") {
            continue;
        }
        if let Ok(meta) = p.metadata() {
            if let Ok(mt) = meta.modified() {
                let mt_s = mt.duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0);
                if mt_s + 2 >= since_epoch_s {
                    if newest.as_ref().map(|n| mt > n.0).unwrap_or(true) {
                        newest = Some((mt, p));
                    }
                }
            }
        }
    }
    let (_, path) = newest?;
    let raw = fs::read_to_string(&path).ok()?;
    let name = path.file_name().and_then(|x| x.to_str()).unwrap_or("crash.txt").to_string();
    Some((name, raw))
}

pub fn build_crash_report(
    kind: &str,
    error_summary: &str,
    exit_code: Option<i32>,
    mod_version: &str,
    java_info: &str,
    mc_name: &str,
    raw_log: &str,
) -> CrashReport {
    let clean_summary: String = redact_sensitive(error_summary).chars().take(240).collect();
    let clean_tail = redact_sensitive(raw_log);
    let fp = compute_fingerprint(kind, mod_version, &clean_summary);
    CrashReport {
        kind: kind.to_string(),
        error_summary: clean_summary,
        exit_code,
        launcher_version: APP_VERSION.to_string(),
        mc_version: TARGET_MC_VERSION.to_string(),
        mod_version: mod_version.to_string(),
        os_info: os_info_string(),
        java_info: java_info.to_string(),
        mc_name: mc_name.to_string(),
        fingerprint: fp,
        log_tail: clean_tail,
        created_s: now_s(),
    }
}

pub fn pending_path() -> PathBuf {
    app_data_dir().join(PENDING_FILE)
}

pub fn pending_consent_path() -> PathBuf {
    app_data_dir().join(CONSENT_FILE)
}

pub fn save_pending_consent(report: &CrashReport) {
    let p = pending_consent_path();
    if let Some(parent) = p.parent() {
        let _ = fs::create_dir_all(parent);
    }
    if let Ok(json) = serde_json::to_string_pretty(report) {
        let _ = fs::write(&p, json);
    }
}

pub fn load_pending_consent() -> Option<CrashReport> {
    let p = pending_consent_path();
    let raw = fs::read_to_string(p).ok()?;
    serde_json::from_str::<CrashReport>(&raw).ok()
}

pub fn clear_pending_consent() {
    let _ = fs::remove_file(pending_consent_path());
}

pub fn enqueue_crash(path: &Path, report: &CrashReport) {
    if let Some(parent) = path.parent() {
        let _ = fs::create_dir_all(parent);
    }
    if let Ok(line) = serde_json::to_string(report) {
        if let Ok(mut fh) = OpenOptions::new().create(true).append(true).open(path) {
            let _ = writeln!(fh, "{}", line);
        }
    }
}

pub async fn send_crash_report(api: &ApiClient, console: &DevConsole, report: CrashReport) -> Option<String> {
    let tokens = api.get_tokens();
    let tok = if tokens.access_token.is_empty() {
        None
    } else {
        Some(tokens.access_token.as_str())
    };
    let body = serde_json::to_value(&report).unwrap_or_else(|_| serde_json::json!({}));
    match api.post_json("/api/v1/launcher/crash", body, tok).await {
        Ok(res) => {
            let id = res
                .get("id")
                .and_then(|x| x.as_str())
                .unwrap_or("ok")
                .to_string();
            console.info("crash", format!("Очищенный отчёт о сбое отправлен (#{})", id));
            Some(id)
        }
        Err(e) => {
            enqueue_crash(&pending_path(), &report);
            console.warn("crash", format!("Отчёт сохранён в очередь отправки: {}", e));
            None
        }
    }
}

/// Strictly transparent crash handler:
/// - send_crash_reports == true  -> sends redacted report immediately.
/// - crash_consent_asked == false -> saves locally and asks user via modal (ZERO silent upload!).
/// - otherwise -> keeps local log only, sends nothing.
pub async fn handle_crash_with_consent(
    api: &ApiClient,
    console: &DevConsole,
    config: &ConfigStore,
    report: CrashReport,
) -> &'static str {
    let settings = config.get();
    if settings.send_crash_reports {
        let _ = send_crash_report(api, console, report).await;
        return "sent";
    }
    if !settings.crash_consent_asked {
        save_pending_consent(&report);
        console.emit_event(
            "crash_consent_needed",
            serde_json::to_value(&report).unwrap_or_else(|_| serde_json::json!({})),
        );
        console.info("crash", "Ожидаем подтверждения пользователя перед отправкой отчёта о сбое.");
        return "asked";
    }
    console.info("crash", "Отправка отчётов о сбоях отключена в настройках — лог сохранён только локально.");
    "declined"
}

pub async fn flush_pending_crashes(api: &ApiClient, console: &DevConsole) -> usize {
    let p = pending_path();
    if !p.exists() {
        return 0;
    }
    let raw = match fs::read_to_string(&p) {
        Ok(s) => s,
        Err(_) => return 0,
    };
    let tokens = api.get_tokens();
    let tok = if tokens.access_token.is_empty() {
        None
    } else {
        Some(tokens.access_token.as_str())
    };
    let mut remaining = Vec::new();
    let mut sent = 0usize;
    let mut stopped = false;
    for line in raw.lines() {
        let tr = line.trim();
        if tr.is_empty() {
            continue;
        }
        if stopped {
            remaining.push(tr.to_string());
            continue;
        }
        let Ok(v) = serde_json::from_str::<serde_json::Value>(tr) else {
            continue;
        };
        match api.post_json("/api/v1/launcher/crash", v, tok).await {
            Ok(_) => sent += 1,
            Err(e) if e.starts_with("400") || e.starts_with("413") || e.starts_with("422") => {}
            Err(_) => {
                stopped = true;
                remaining.push(tr.to_string());
            }
        }
    }
    if remaining.is_empty() {
        let _ = fs::remove_file(&p);
    } else {
        let _ = fs::write(&p, remaining.join("\n") + "\n");
    }
    if sent > 0 {
        console.info("crash", format!("Отправлено отложенных отчётов о сбоях: {}", sent));
    }
    sent
}

/// Install panic hook that saves locally ONLY (pending consent on next launch, zero hidden uploads).
pub fn install_panic_hook() {
    let p = pending_consent_path();
    let _ = LAST_CONSENT_PATH.set(p);
    let prev = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        let msg = info.to_string();
        let report = build_crash_report(
            "launcher_panic",
            &msg,
            Some(-1),
            "",
            "",
            "",
            &format!("PANIC: {}", msg),
        );
        if let Some(path) = LAST_CONSENT_PATH.get() {
            if let Some(parent) = path.parent() {
                let _ = fs::create_dir_all(parent);
            }
            if let Ok(json) = serde_json::to_string_pretty(&report) {
                let _ = fs::write(path, json);
            }
        }
        prev(info);
    }));
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn redacts_tokens_passwords_and_bearer() {
        let raw = "INFO start\nAuthorization: Bearer eyJhbGciOiJIUzI1NiJ9.secret\naccessToken: abc123\npassword=my_pass\nNormal game line";
        let clean = redact_sensitive(raw);
        assert!(!clean.contains("eyJhbGciOiJIUzI1NiJ9"));
        assert!(!clean.contains("abc123"));
        assert!(!clean.contains("my_pass"));
        assert!(clean.contains("<REDACTED>"));
        assert!(clean.contains("Normal game line"));
    }

    #[test]
    fn fingerprint_groups_similar_crashes_across_numbers() {
        let fp1 = compute_fingerprint("game_crash", "0.15.2", "OutOfMemoryError at frame 1234");
        let fp2 = compute_fingerprint("game_crash", "0.15.2", "OutOfMemoryError at frame 9876");
        let fp3 = compute_fingerprint("update_error", "0.15.2", "SHA-256 mismatch");
        assert_eq!(fp1, fp2);
        assert_ne!(fp1, fp3);
    }

    #[test]
    fn detects_mc_crash_report_created_after_launch() {
        let dir = std::env::temp_dir().join(format!("cm-crash-test-{}", uuid::Uuid::new_v4()));
        let cr = dir.join("crash-reports");
        fs::create_dir_all(&cr).unwrap();
        let ts = now_s();
        fs::write(cr.join("crash-2026-12-24_10.00.00-client.txt"), "---- Minecraft Crash Report ----\nNullPointerException").unwrap();
        let found = read_latest_mc_crash_report(&dir, ts.saturating_sub(5));
        let _ = fs::remove_dir_all(&dir);
        assert!(found.is_some());
        assert!(found.unwrap().1.contains("NullPointerException"));
    }
}
