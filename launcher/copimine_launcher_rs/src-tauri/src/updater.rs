//! Transactional self-updater designed to survive arbitrary future launcher rewrites.
//!
//! Capabilities:
//! - Parses legacy, v2, and future manifest schemas without failing on unknown fields.
//! - Supports `updateMode: "replace"` (atomic EXE swap) and `updateMode: "installer"` (NSIS/MSI/custom).
//! - Validates `minLauncherVersion` / `forceUpdate`, HTTPS mirror fallbacks, SHA-256, and Windows PE headers.
//! - Detached helper runs from a copy of the CURRENT executable (so it works even if the new binary
//!   is a complete rewrite in a different framework with zero knowledge of our CLI flags).
//! - Creates a verified `.bak` backup, swaps atomically with AV/Explorer lock retries, checks a
//!   post-update startup sentinel, and automatically rolls back to `.bak` on crash or hang.

use crate::api::{is_newer_version, is_safe_download_url, is_valid_semver};
use crate::config::{app_data_dir, APP_VERSION};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::fs::{self, File, OpenOptions};
use std::io::{Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::thread;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const MAX_INSTALLER_ARGS: usize = 8;
const MAX_ARG_LEN: usize = 64;
const MAX_MIRRORS: usize = 5;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct LauncherReleaseSpec {
    pub version: String,
    pub sha256: String,
    pub bytes: u64,
    pub url: String,
    pub mirrors: Vec<String>,
    pub block_size: u64,
    pub blocks: Vec<String>,
    pub changelog: String,
    pub min_launcher_version: String,
    pub force_update: bool,
    pub update_mode: String, // "replace" | "installer"
    pub installer_args: Vec<String>,
    pub runtime: String,
    pub verify_flag: Option<String>,
    pub health_check: bool,
    pub health_timeout_sec: u64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateState {
    #[serde(default)]
    pub last_good_version: String,
    #[serde(default)]
    pub last_updated_from: String,
    #[serde(default)]
    pub last_updated_at: u64,
    #[serde(default)]
    pub failed_version: String,
    #[serde(default)]
    pub failed_sha256: String,
    #[serde(default)]
    pub failed_reason: String,
    #[serde(default)]
    pub failed_at: u64,
    #[serde(default)]
    pub pending_rollback_notice: String,
    #[serde(flatten)]
    pub extra: serde_json::Map<String, serde_json::Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateJob {
    pub old_pid: u32,
    pub staged_path: PathBuf,
    pub target_path: PathBuf,
    pub backup_path: PathBuf,
    pub sentinel_path: PathBuf,
    pub data_dir: PathBuf,
    pub target_version: String,
    pub from_version: String,
    pub expected_sha256: String,
    pub update_mode: String,
    #[serde(default)]
    pub installer_args: Vec<String>,
    pub health_check: bool,
    pub health_timeout_sec: u64,
}

fn now_unix_s() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

pub fn updater_log_path(data_dir: &Path) -> PathBuf {
    let dir = data_dir.join("logs");
    let _ = fs::create_dir_all(&dir);
    dir.join("updater.log")
}

pub fn log_line(data_dir: &Path, msg: &str) {
    let path = updater_log_path(data_dir);
    let ts = chrono::Local::now().format("%Y-%m-%d %H:%M:%S");
    if let Ok(mut fh) = OpenOptions::new().create(true).append(true).open(&path) {
        let _ = writeln!(fh, "[{}] {}", ts, msg);
    }
}

pub fn update_state_path(data_dir: &Path) -> PathBuf {
    data_dir.join("update_state.json")
}

pub fn load_update_state(data_dir: &Path) -> UpdateState {
    let path = update_state_path(data_dir);
    fs::read_to_string(&path)
        .ok()
        .and_then(|s| serde_json::from_str::<UpdateState>(&s).ok())
        .unwrap_or_default()
}

pub fn save_update_state(data_dir: &Path, state: &UpdateState) -> std::io::Result<()> {
    fs::create_dir_all(data_dir)?;
    let path = update_state_path(data_dir);
    let tmp = path.with_extension("json.tmp");
    let data = serde_json::to_string_pretty(state)
        .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
    fs::write(&tmp, data)?;
    let _ = fs::rename(&tmp, &path).or_else(|_| {
        fs::copy(&tmp, &path)?;
        let _ = fs::remove_file(&tmp);
        Ok::<(), std::io::Error>(())
    });
    Ok(())
}

pub fn consume_rollback_notice(data_dir: &Path) -> Option<String> {
    let mut st = load_update_state(data_dir);
    if st.pending_rollback_notice.trim().is_empty() {
        return None;
    }
    let notice = st.pending_rollback_notice.clone();
    st.pending_rollback_notice.clear();
    let _ = save_update_state(data_dir, &st);
    Some(notice)
}

pub fn record_healthy_version(data_dir: &Path, version: &str) {
    let mut st = load_update_state(data_dir);
    if st.last_good_version != version {
        st.last_good_version = version.to_string();
        let _ = save_update_state(data_dir, &st);
    }
}

pub fn sanitize_installer_args(raw: &[String]) -> Vec<String> {
    let mut out = Vec::new();
    for arg in raw.iter().take(MAX_INSTALLER_ARGS) {
        let a = arg.trim();
        if a.is_empty() || a.len() > MAX_ARG_LEN {
            continue;
        }
        // Only allow safe flag tokens like /S, --quiet, --silent, -s, /VERYSILENT, /NORESTART
        let safe = a.bytes().all(|b| {
            b.is_ascii_alphanumeric() || matches!(b, b'-' | b'/' | b'_' | b'.' | b'=')
        });
        if safe && (a.starts_with('-') || a.starts_with('/')) {
            out.push(a.to_string());
        }
    }
    out
}

/// Parses manifest `launcher` release tolerant of legacy, v2, and unknown future schemas.
pub fn parse_release_spec(manifest: &serde_json::Value, current_version: &str) -> Option<LauncherReleaseSpec> {
    let l = manifest.get("launcher").filter(|x| x.is_object())?;
    let meta = l.get("meta").and_then(|x| x.as_object());

    let version = l
        .get("version")
        .and_then(|x| x.as_str())
        .map(|s| s.trim().trim_start_matches('v').to_string())
        .unwrap_or_default();
    if version.is_empty() || !is_valid_semver(&version) {
        return None;
    }

    let sha256 = l
        .get("sha256")
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .trim()
        .to_ascii_lowercase();
    let bytes = l.get("bytes").and_then(|x| x.as_u64()).unwrap_or(0);
    let url = l
        .get("url")
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .trim()
        .to_string();

    let mut mirrors = Vec::new();
    for key in ["mirrors", "fallbackUrls"] {
        if let Some(arr) = l.get(key).and_then(|x| x.as_array()) {
            for v in arr {
                if mirrors.len() >= MAX_MIRRORS {
                    break;
                }
                if let Some(u) = v.as_str() {
                    let trimmed = u.trim();
                    if is_safe_download_url(trimmed) && !mirrors.iter().any(|m| m == trimmed) {
                        mirrors.push(trimmed.to_string());
                    }
                }
            }
        }
    }
    if let Some(u) = l.get("fallbackUrl").and_then(|x| x.as_str()) {
        let trimmed = u.trim();
        if mirrors.len() < MAX_MIRRORS
            && is_safe_download_url(trimmed)
            && !mirrors.iter().any(|m| m == trimmed)
        {
            mirrors.push(trimmed.to_string());
        }
    }

    let block_size = l
        .get("blockSize")
        .and_then(|x| x.as_u64())
        .unwrap_or(2 * 1024 * 1024);
    let blocks: Vec<String> = l
        .get("blocks")
        .and_then(|x| x.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|v| v.as_str().map(|s| s.trim().to_ascii_lowercase()))
                .collect()
        })
        .unwrap_or_default();

    let changelog = l
        .get("changelog")
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .trim()
        .to_string();

    let min_launcher_version = l
        .get("minLauncherVersion")
        .or_else(|| manifest.get("minLauncherVersion"))
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .trim()
        .trim_start_matches('v')
        .to_string();

    let explicit_force = l
        .get("forceUpdate")
        .or_else(|| meta.and_then(|m| m.get("forceUpdate")))
        .and_then(|x| x.as_bool())
        .unwrap_or(false);
    let min_forced = !min_launcher_version.is_empty()
        && is_valid_semver(&min_launcher_version)
        && is_newer_version(&min_launcher_version, current_version);
    let force_update = explicit_force || min_forced;

    let runtime = meta
        .and_then(|m| m.get("runtime"))
        .and_then(|x| x.as_str())
        .unwrap_or("rust-tauri")
        .trim()
        .to_ascii_lowercase();

    let raw_mode = l
        .get("updateMode")
        .or_else(|| meta.and_then(|m| m.get("updateMode")))
        .and_then(|x| x.as_str())
        .unwrap_or("replace")
        .trim()
        .to_ascii_lowercase();
    let update_mode = if raw_mode == "installer" {
        "installer".to_string()
    } else {
        "replace".to_string()
    };

    let raw_args: Vec<String> = l
        .get("installerArgs")
        .or_else(|| meta.and_then(|m| m.get("installerArgs")))
        .and_then(|x| x.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|v| v.as_str().map(|s| s.to_string()))
                .collect()
        })
        .unwrap_or_default();
    let installer_args = sanitize_installer_args(&raw_args);

    let is_rust_tauri = runtime.is_empty() || runtime == "rust-tauri";
    let verify_flag = match l
        .get("verifyFlag")
        .or_else(|| meta.and_then(|m| m.get("verifyFlag")))
        .and_then(|x| x.as_str())
    {
        Some("") => None,
        Some(flag) => {
            let clean = sanitize_installer_args(&[flag.to_string()]);
            clean.into_iter().next()
        }
        None if update_mode == "replace" && is_rust_tauri => Some("--cm-verify".to_string()),
        None => None,
    };

    let health_check = l
        .get("healthCheck")
        .or_else(|| meta.and_then(|m| m.get("healthCheck")))
        .and_then(|x| x.as_bool())
        .unwrap_or(update_mode == "replace" && is_rust_tauri);

    let health_timeout_sec = l
        .get("healthTimeoutSec")
        .or_else(|| meta.and_then(|m| m.get("healthTimeoutSec")))
        .and_then(|x| x.as_u64())
        .unwrap_or(18)
        .clamp(5, 60);

    Some(LauncherReleaseSpec {
        version,
        sha256,
        bytes,
        url,
        mirrors,
        block_size,
        blocks,
        changelog,
        min_launcher_version,
        force_update,
        update_mode,
        installer_args,
        runtime,
        verify_flag,
        health_check,
        health_timeout_sec,
    })
}

/// A future correction of the installed version is eligible on a verified SHA mismatch.
pub fn release_needs_update(spec: &LauncherReleaseSpec, current: &str, installed: Option<&Path>) -> bool {
    if is_newer_version(&spec.version, current) {
        return true;
    }
    // Never use a hash difference to authorize an older/different release.
    if spec.version != current || spec.sha256.len() != 64 || !spec.sha256.bytes().all(|b| b.is_ascii_hexdigit()) {
        return false;
    }
    installed.and_then(|p| sha256_hex_file(p).ok())
        .map(|actual| !actual.eq_ignore_ascii_case(&spec.sha256))
        .unwrap_or(false)
}

pub fn build_update_status(manifest: &serde_json::Value, data_dir: &Path) -> serde_json::Value {
    let spec = parse_release_spec(manifest, APP_VERSION);
    let st = load_update_state(data_dir);
    let available = spec
        .as_ref()
        .map(|s| release_needs_update(s, APP_VERSION, std::env::current_exe().ok().as_deref()))
        .unwrap_or(false);
    let force_update = available && spec.as_ref().map(|s| s.force_update).unwrap_or(false);
    let min_ver = spec
        .as_ref()
        .map(|s| s.min_launcher_version.clone())
        .unwrap_or_default();
    let suppressed_failed = available
        && !force_update
        && spec
            .as_ref()
            .map(|s| {
                !st.failed_version.is_empty()
                    && st.failed_version == s.version
                    && (st.failed_sha256.is_empty() || st.failed_sha256 == s.sha256)
            })
            .unwrap_or(false);

    serde_json::json!({
        "launcherUpdateAvailable": available,
        "forceUpdate": force_update,
        "minLauncherVersion": min_ver,
        "updateMode": spec.as_ref().map(|s| s.update_mode.as_str()).unwrap_or("replace"),
        "suppressedFailedVersion": suppressed_failed,
        "failedReason": if suppressed_failed { st.failed_reason } else { String::new() },
        "launcherRelease": manifest.get("launcher")
    })
}

/// Verifies Windows PE executable signature (`MZ` + `e_lfanew` + `PE\0\0`).
pub fn verify_pe_file(path: &Path) -> Result<(), String> {
    let mut f = File::open(path).map_err(|e| format!("Не удалось открыть файл: {}", e))?;
    let len = f
        .metadata()
        .map_err(|e| format!("Не удалось прочитать размер: {}", e))?
        .len();
    if len < 64 {
        return Err("Файл слишком мал и не является программой Windows (PE).".into());
    }
    let mut dos = [0u8; 64];
    f.read_exact(&mut dos)
        .map_err(|e| format!("Ошибка чтения заголовка: {}", e))?;
    if &dos[0..2] != b"MZ" {
        return Err("Отсутствует заголовок MZ — файл повреждён или не является EXE.".into());
    }
    let pe_offset = u32::from_le_bytes([dos[0x3C], dos[0x3D], dos[0x3E], dos[0x3F]]) as u64;
    if pe_offset < 64 || pe_offset.saturating_add(4) > len {
        return Err("Некорректное смещение PE-заголовка.".into());
    }
    f.seek(SeekFrom::Start(pe_offset))
        .map_err(|e| format!("Ошибка поиска PE-заголовка: {}", e))?;
    let mut sig = [0u8; 4];
    f.read_exact(&mut sig)
        .map_err(|e| format!("Ошибка чтения PE-сигнатуры: {}", e))?;
    if &sig != b"PE\0\0" {
        return Err("Отсутствует сигнатура PE\\0\\0 — файл повреждён.".into());
    }
    Ok(())
}

pub fn sha256_hex_file(path: &Path) -> Result<String, String> {
    let mut f = File::open(path).map_err(|e| e.to_string())?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        let n = f.read(&mut buf).map_err(|e| e.to_string())?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}

/// Optional pre-flight check (`staged --cm-verify`): confirms binary loads and links on this PC.
pub fn run_preflight_verify(staged: &Path, flag: &str, timeout: Duration) -> Result<(), String> {
    let mut child = Command::new(staged)
        .arg(flag)
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .spawn()
        .map_err(|e| format!("Не удалось запустить самопроверку обновления: {}", e))?;

    let started = Instant::now();
    loop {
        match child.try_wait() {
            Ok(Some(status)) if status.success() => return Ok(()),
            Ok(Some(status)) => {
                return Err(format!(
                    "Самопроверка нового лаунчера завершилась с кодом {:?}.",
                    status.code()
                ));
            }
            Ok(None) => {
                if started.elapsed() >= timeout {
                    let _ = child.kill();
                    let _ = child.wait();
                    return Err("Превышено время самопроверки нового лаунчера.".into());
                }
                thread::sleep(Duration::from_millis(80));
            }
            Err(e) => return Err(format!("Ошибка контроля самопроверки: {}", e)),
        }
    }
}

pub fn write_health_sentinel(sentinel_path: &Path, version: &str) {
    if let Some(parent) = sentinel_path.parent() {
        let _ = fs::create_dir_all(parent);
    }
    let tmp = sentinel_path.with_extension("tmp");
    let body = format!("OK:{}", version);
    if fs::write(&tmp, body).is_ok() {
        let _ = fs::rename(&tmp, sentinel_path).or_else(|_| {
            fs::write(sentinel_path, format!("OK:{}", version))
        });
    }
}

fn wait_for_pid_exit(pid: u32, max_wait: Duration) {
    if pid == 0 {
        return;
    }
    let started = Instant::now();
    while started.elapsed() < max_wait {
        #[cfg(windows)]
        unsafe {
            use windows_sys::Win32::Foundation::{CloseHandle, WAIT_OBJECT_0};
            use windows_sys::Win32::System::Threading::{
                OpenProcess, WaitForSingleObject, PROCESS_SYNCHRONIZE,
            };
            let h = OpenProcess(PROCESS_SYNCHRONIZE, 0, pid);
            if h.is_null() {
                return;
            }
            let wait_res = WaitForSingleObject(h, 250);
            CloseHandle(h);
            if wait_res == WAIT_OBJECT_0 {
                return;
            }
        }
        #[cfg(not(windows))]
        {
            thread::sleep(Duration::from_millis(250));
            break;
        }
    }
}

/// Copies `src` to `dst` through a same-directory temp file + retry loop for AV/Explorer locks.
fn atomic_replace_with_retries(src: &Path, dst: &Path, max_attempts: usize) -> Result<(), String> {
    let parent = dst.parent().unwrap_or_else(|| Path::new("."));
    fs::create_dir_all(parent).map_err(|e| format!("Не удалось создать папку назначения: {}", e))?;
    let fname = dst
        .file_name()
        .and_then(|x| x.to_str())
        .unwrap_or("CopimineLauncher.exe");
    let tmp = parent.join(format!(".{}.swap.{}.tmp", fname, std::process::id()));

    fs::copy(src, &tmp).map_err(|e| format!("Не удалось подготовить файл для замены: {}", e))?;
    if let Ok(f) = File::open(&tmp) {
        let _ = f.sync_all();
    }

    let mut last_err = String::new();
    for attempt in 0..max_attempts {
        if fs::rename(&tmp, dst).is_ok() {
            return Ok(());
        }
        // Windows rename does not always overwrite an existing file cleanly -> swap via .old
        let old = parent.join(format!(".{}.old.tmp", fname));
        let _ = fs::remove_file(&old);
        if dst.exists() {
            match fs::rename(dst, &old) {
                Ok(()) => match fs::rename(&tmp, dst) {
                    Ok(()) => {
                        let _ = fs::remove_file(&old);
                        return Ok(());
                    }
                    Err(e) => {
                        last_err = e.to_string();
                        let _ = fs::rename(&old, dst);
                    }
                },
                Err(e) => last_err = e.to_string(),
            }
        } else if let Err(e) = fs::rename(&tmp, dst) {
            last_err = e.to_string();
        } else {
            return Ok(());
        }
        // Fallback direct overwrite if rename kept failing
        if attempt + 1 >= max_attempts / 2 {
            if let Ok(_) = fs::copy(&tmp, dst) {
                let _ = fs::remove_file(&tmp);
                return Ok(());
            }
        }
        thread::sleep(Duration::from_millis(450));
    }
    let _ = fs::remove_file(&tmp);
    Err(format!("Не удалось заменить {} (файл занят?): {}", dst.display(), last_err))
}

fn create_backup(target: &Path, backup: &Path) -> Result<(), String> {
    if !target.exists() {
        return Ok(());
    }
    let parent = backup.parent().unwrap_or_else(|| Path::new("."));
    fs::create_dir_all(parent).map_err(|e| format!("Не удалось создать папку резервной копии: {}", e))?;
    let tmp = backup.with_extension("bak.tmp");
    fs::copy(target, &tmp).map_err(|e| format!("Не удалось создать резервную копию: {}", e))?;
    let _ = fs::remove_file(backup);
    fs::rename(&tmp, backup).or_else(|_| {
        fs::copy(&tmp, backup)?;
        let _ = fs::remove_file(&tmp);
        Ok::<(), std::io::Error>(())
    }).map_err(|e| format!("Не удалось сохранить резервную копию: {}", e))?;
    Ok(())
}

fn record_failure_and_rollback(job: &UpdateJob, reason: &str) -> Result<(), String> {
    log_line(&job.data_dir, &format!("ROLLBACK triggered for v{}: {}", job.target_version, reason));
    let mut st = load_update_state(&job.data_dir);
    st.failed_version = job.target_version.clone();
    st.failed_sha256 = job.expected_sha256.clone();
    st.failed_reason = reason.chars().take(240).collect();
    st.failed_at = now_unix_s();
    st.pending_rollback_notice = format!(
        "Обновление v{} не запустилось и было автоматически откачено на v{}. Причина: {}",
        job.target_version, st.last_good_version.clone(), reason
    );
    if st.last_good_version.is_empty() {
        st.pending_rollback_notice = format!(
            "Обновление v{} не запустилось и было автоматически откачено на прошлую рабочую версию.",
            job.target_version
        );
    }
    let _ = save_update_state(&job.data_dir, &st);

    if job.backup_path.exists() {
        atomic_replace_with_retries(&job.backup_path, &job.target_path, 24)?;
        log_line(&job.data_dir, "Restored backup EXE cleanly.");
    }
    Ok(())
}

fn wait_for_health_or_exit(child: &mut Child, sentinel_path: &Path, timeout: Duration) -> Result<(), String> {
    let started = Instant::now();
    loop {
        if let Ok(content) = fs::read_to_string(sentinel_path) {
            if content.starts_with("OK:") {
                return Ok(());
            }
        }
        match child.try_wait() {
            Ok(Some(status)) => {
                // Re-check sentinel once in case it flushed right before exit
                if let Ok(content) = fs::read_to_string(sentinel_path) {
                    if content.starts_with("OK:") {
                        return Ok(());
                    }
                }
                return Err(format!("Процесс завершился сразу после запуска (код {:?}).", status.code()));
            }
            Ok(None) => {
                if started.elapsed() >= timeout {
                    let _ = child.kill();
                    let _ = child.wait();
                    return Err(format!("Новый лаунчер не подтвердил запуск за {} с.", timeout.as_secs()));
                }
                thread::sleep(Duration::from_millis(200));
            }
            Err(e) => return Err(format!("Ошибка ожидания запуска нового лаунчера: {}", e)),
        }
    }
}

/// Core transactional swap engine executed by the detached helper process.
pub fn execute_update_job(job: &UpdateJob) -> bool {
    let _ = fs::create_dir_all(&job.data_dir);
    log_line(
        &job.data_dir,
        &format!(
            "Starting update job: v{} -> v{} (mode={}, healthCheck={}, pid={})",
            job.from_version, job.target_version, job.update_mode, job.health_check, job.old_pid
        ),
    );

    wait_for_pid_exit(job.old_pid, Duration::from_secs(30));

    if !job.staged_path.exists() {
        log_line(&job.data_dir, &format!("Staged file missing: {}", job.staged_path.display()));
        return false;
    }
    if let Err(e) = verify_pe_file(&job.staged_path) {
        log_line(&job.data_dir, &format!("PE verification failed: {}", e));
        let _ = fs::remove_file(&job.staged_path);
        return false;
    }
    if !job.expected_sha256.is_empty() {
        match sha256_hex_file(&job.staged_path) {
            Ok(got) if got == job.expected_sha256.to_ascii_lowercase() => {}
            Ok(got) => {
                log_line(&job.data_dir, &format!("SHA-256 mismatch: got={} expected={}", got, job.expected_sha256));
                let _ = fs::remove_file(&job.staged_path);
                return false;
            }
            Err(e) => {
                log_line(&job.data_dir, &format!("SHA-256 read error: {}", e));
                return false;
            }
        }
    }

    if let Err(e) = create_backup(&job.target_path, &job.backup_path) {
        log_line(&job.data_dir, &format!("Backup failed: {}", e));
        return false;
    }

    if job.update_mode == "installer" {
        let mut cmd = Command::new(&job.staged_path);
        for a in sanitize_installer_args(&job.installer_args) {
            cmd.arg(a);
        }
        match cmd.spawn() {
            Ok(_) => {
                log_line(&job.data_dir, "Spawned installer package successfully.");
                return true;
            }
            Err(e) => {
                log_line(&job.data_dir, &format!("Installer spawn failed: {}", e));
                return false;
            }
        }
    }

    let _ = fs::remove_file(&job.sentinel_path);
    if let Err(e) = atomic_replace_with_retries(&job.staged_path, &job.target_path, 24) {
        log_line(&job.data_dir, &format!("Replace failed: {}", e));
        // Best-effort relaunch old binary if it is still intact
        if job.target_path.exists() {
            let _ = Command::new(&job.target_path).spawn();
        }
        return false;
    }
    log_line(&job.data_dir, "Binary replaced atomically. Launching updated executable…");

    let mut launch = Command::new(&job.target_path);
    if job.health_check {
        launch.arg("--cm-post-update-check").arg(&job.sentinel_path);
    }
    let mut child = match launch.spawn() {
        Ok(c) => c,
        Err(e) => {
            let _ = record_failure_and_rollback(job, &format!("Ошибка запуска EXE: {}", e));
            let _ = Command::new(&job.target_path).spawn();
            let _ = fs::remove_file(&job.staged_path);
            let _ = fs::remove_file(&job.sentinel_path);
            return false;
        }
    };

    if job.health_check {
        let timeout = Duration::from_secs(job.health_timeout_sec.clamp(5, 60));
        if let Err(reason) = wait_for_health_or_exit(&mut child, &job.sentinel_path, timeout) {
            let _ = record_failure_and_rollback(job, &reason);
            let _ = Command::new(&job.target_path).spawn();
            let _ = fs::remove_file(&job.staged_path);
            let _ = fs::remove_file(&job.sentinel_path);
            return false;
        }
    }

    let mut st = load_update_state(&job.data_dir);
    st.last_good_version = job.target_version.clone();
    st.last_updated_from = job.from_version.clone();
    st.last_updated_at = now_unix_s();
    st.failed_version.clear();
    st.failed_sha256.clear();
    st.failed_reason.clear();
    st.failed_at = 0;
    let _ = save_update_state(&job.data_dir, &st);

    let _ = fs::remove_file(&job.staged_path);
    let _ = fs::remove_file(&job.sentinel_path);
    log_line(&job.data_dir, &format!("Update to v{} COMMITTED cleanly!", job.target_version));
    true
}

pub fn run_update_job_file(job_path: &Path) -> bool {
    let Ok(raw) = fs::read_to_string(job_path) else {
        return false;
    };
    let Ok(job) = serde_json::from_str::<UpdateJob>(&raw) else {
        let _ = fs::remove_file(job_path);
        return false;
    };
    let ok = execute_update_job(&job);
    let _ = fs::remove_file(job_path);
    ok
}

pub fn run_legacy_apply_update(pid: u32, src: PathBuf, dst: PathBuf) -> bool {
    let data_dir = app_data_dir();
    let backup = dst.with_extension("exe.bak");
    let sentinel = data_dir.join(format!("update-sentinel-{}.txt", pid));
    let job = UpdateJob {
        old_pid: pid,
        staged_path: src,
        target_path: dst,
        backup_path: backup,
        sentinel_path: sentinel,
        data_dir,
        target_version: String::new(),
        from_version: APP_VERSION.to_string(),
        expected_sha256: String::new(),
        update_mode: "replace".to_string(),
        installer_args: Vec::new(),
        health_check: false,
        health_timeout_sec: 15,
    };
    execute_update_job(&job)
}

/// Prepares and spawns the detached updater helper from a COPY of the CURRENT executable.
pub fn spawn_detached_updater(
    spec: &LauncherReleaseSpec,
    staged: &Path,
    current_exe: &Path,
    data_dir: &Path,
) -> Result<(), String> {
    let pid = std::process::id();
    let helper_exe = data_dir.join(format!("updater-helper-{}.exe", pid));
    let job_path = data_dir.join(format!("update-job-{}.json", pid));
    let sentinel_path = data_dir.join(format!("update-sentinel-{}.txt", pid));
    let backup_path = current_exe.with_extension("exe.bak");

    fs::create_dir_all(data_dir).map_err(|e| format!("Не удалось создать папку данных: {}", e))?;
    fs::copy(current_exe, &helper_exe)
        .map_err(|e| format!("Не удалось подготовить помощник обновления: {}", e))?;

    let job = UpdateJob {
        old_pid: pid,
        staged_path: staged.to_path_buf(),
        target_path: current_exe.to_path_buf(),
        backup_path,
        sentinel_path,
        data_dir: data_dir.to_path_buf(),
        target_version: spec.version.clone(),
        from_version: APP_VERSION.to_string(),
        expected_sha256: spec.sha256.clone(),
        update_mode: spec.update_mode.clone(),
        installer_args: spec.installer_args.clone(),
        health_check: spec.health_check,
        health_timeout_sec: spec.health_timeout_sec,
    };
    let body = serde_json::to_string_pretty(&job).map_err(|e| e.to_string())?;
    fs::write(&job_path, body).map_err(|e| format!("Не удалось записать задание обновления: {}", e))?;

    let spawn_res = Command::new(&helper_exe)
        .arg("--apply-update-job")
        .arg(&job_path)
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .spawn();
    if let Err(e) = spawn_res {
        let _ = fs::remove_file(&helper_exe);
        let _ = fs::remove_file(&job_path);
        return Err(format!("Не удалось запустить помощник обновления: {}", e));
    }
    log_line(
        data_dir,
        &format!("Spawned detached helper {} for v{} ({})", helper_exe.display(), spec.version, spec.update_mode),
    );
    Ok(())
}

/// Cleans old staged binaries, temp update jobs, sentinels, and exited helpers (>5 min old).
pub fn cleanup_stale_update_files(data_dir: &Path) {
    let Ok(entries) = fs::read_dir(data_dir) else {
        return;
    };
    let cutoff = SystemTime::now().checked_sub(Duration::from_secs(300));
    for ent in entries.flatten() {
        let p = ent.path();
        if !p.is_file() {
            continue;
        }
        let name = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
        let is_staged = name.starts_with("CopimineLauncher-")
            && (name.ends_with(".exe") || name.ends_with(".tmp"));
        let is_helper = name.starts_with("updater-helper-") && name.ends_with(".exe");
        let is_job = (name.starts_with("update-job-") && name.ends_with(".json"))
            || (name.starts_with("update-sentinel-") && name.ends_with(".txt"));
        if !(is_staged || is_helper || is_job) {
            continue;
        }
        if is_helper || is_job {
            let old_enough = ent
                .metadata()
                .ok()
                .and_then(|m| m.modified().ok())
                .zip(cutoff)
                .map(|(m, c)| m < c)
                .unwrap_or(false);
            if !old_enough {
                continue;
            }
        }
        let _ = fs::remove_file(&p);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn make_fake_pe(bytes: &[u8]) -> Vec<u8> {
        let mut buf = vec![0u8; 128];
        buf[0] = b'M';
        buf[1] = b'Z';
        buf[0x3C] = 0x40; // pe offset = 64
        buf[64..68].copy_from_slice(b"PE\0\0");
        buf.extend_from_slice(bytes);
        buf
    }

    #[test]
    fn same_version_sha_repair_never_authorizes_downgrade() {
        let root=std::env::temp_dir().join(format!("cm-sha-repair-{}",uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&root).unwrap();
        let exe=root.join("fixture.exe");std::fs::write(&exe,b"installed fixture").unwrap();
        let sha=sha256_hex_file(&exe).unwrap();
        let manifest=|version:&str, hash:&str| serde_json::json!({"launcher":{"version":version,"sha256":hash,"bytes":17,"url":"/api/v1/launcher/files/launcher/fixture.exe"}});
        let spec=parse_release_spec(&manifest("2.0.17",&sha),"2.0.17").unwrap();
        assert!(!release_needs_update(&spec,"2.0.17",Some(&exe)));
        let changed=parse_release_spec(&manifest("2.0.17",&"a".repeat(64)),"2.0.17").unwrap();
        assert!(release_needs_update(&changed,"2.0.17",Some(&exe)));
        assert!(release_needs_update(&changed,"2.0.16",Some(&exe)));
        assert!(release_needs_update(&changed,"2.0.15",Some(&exe)));
        assert!(!release_needs_update(&changed,"2.0.18",Some(&exe)));
        assert!(!release_needs_update(&changed,"2.0.17",None));
        let _=std::fs::remove_dir_all(&root);
    }

    #[test]
    fn parses_legacy_v2_and_future_rewrite_manifests() {
        // Legacy minimal manifest
        let legacy = serde_json::json!({
            "launcher": {
                "version": "2.0.5",
                "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "bytes": 7000000,
                "url": "/api/v1/launcher/files/launcher/CopimineLauncher-2.0.5.exe"
            }
        });
        let s1 = parse_release_spec(&legacy, "2.0.3").unwrap();
        assert_eq!(s1.version, "2.0.5");
        assert_eq!(s1.update_mode, "replace");
        assert!(s1.health_check);
        assert_eq!(s1.verify_flag.as_deref(), Some("--cm-verify"));
        assert!(!s1.force_update);

        // Future complete rewrite (installer + minLauncherVersion + mirrors + unknown field)
        let future = serde_json::json!({
            "schema": 99,
            "futureFlag": true,
            "launcher": {
                "version": "3.0.0",
                "minLauncherVersion": "2.5.0",
                "updateMode": "installer",
                "installerArgs": ["/S", "; rm -rf /", "--quiet"],
                "mirrors": ["https://cdn.copimine.ru/l.exe", "http://evil.example/l.exe"],
                "sha256": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                "bytes": 12000000,
                "url": "https://copimine.ru/Setup3.exe",
                "meta": { "runtime": "electron-v40", "extraFutureKey": 123 }
            }
        });
        let s2 = parse_release_spec(&future, "2.0.3").unwrap();
        assert_eq!(s2.version, "3.0.0");
        assert!(s2.force_update, "minLauncherVersion > current must force update");
        assert_eq!(s2.update_mode, "installer");
        assert_eq!(s2.installer_args, vec!["/S", "--quiet"]);
        assert_eq!(s2.mirrors, vec!["https://cdn.copimine.ru/l.exe"]);
        assert!(!s2.health_check, "non-rust rewrite defaults health_check off unless declared");
        assert!(s2.verify_flag.is_none());
    }

    #[test]
    fn pe_validator_accepts_valid_pe_and_rejects_junk() {
        let dir = std::env::temp_dir().join(format!("cm-pe-test-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();
        let good = dir.join("good.exe");
        let html = dir.join("html.exe");
        let trunc = dir.join("trunc.exe");
        fs::write(&good, make_fake_pe(b"payload")).unwrap();
        fs::write(&html, b"<html>502 Bad Gateway</html>").unwrap();
        fs::write(&trunc, b"MZshort").unwrap();

        assert!(verify_pe_file(&good).is_ok());
        assert!(verify_pe_file(&html).is_err());
        assert!(verify_pe_file(&trunc).is_err());
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn rollback_restores_backup_and_records_failed_version() {
        let dir = std::env::temp_dir().join(format!("cm-rb-test-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();
        let target = dir.join("CopimineLauncher.exe");
        let backup = dir.join("CopimineLauncher.exe.bak");
        let orig = make_fake_pe(b"OLD_WORKING_V202");
        fs::write(&target, &orig).unwrap();
        create_backup(&target, &backup).unwrap();

        // Corrupt target as if broken update ran
        fs::write(&target, make_fake_pe(b"BROKEN_V203")).unwrap();

        let job = UpdateJob {
            old_pid: 0,
            staged_path: dir.join("staged.exe"),
            target_path: target.clone(),
            backup_path: backup,
            sentinel_path: dir.join("sentinel.txt"),
            data_dir: dir.clone(),
            target_version: "9.9.9".into(),
            from_version: "2.0.3".into(),
            expected_sha256: "deadbeef".into(),
            update_mode: "replace".into(),
            installer_args: vec![],
            health_check: true,
            health_timeout_sec: 5,
        };
        record_failure_and_rollback(&job, "crash_on_boot").unwrap();
        assert_eq!(fs::read(&target).unwrap(), orig);
        let st = load_update_state(&dir);
        assert_eq!(st.failed_version, "9.9.9");
        assert!(!st.pending_rollback_notice.is_empty());

        // Suppress infinite update loop on the failed build
        let manifest = serde_json::json!({
            "launcher": {
                "version": "9.9.9",
                "sha256": "deadbeef",
                "bytes": 100,
                "url": "https://copimine.ru/x.exe"
            }
        });
        let status = build_update_status(&manifest, &dir);
        assert_eq!(status.get("suppressedFailedVersion").and_then(|v| v.as_bool()), Some(true));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn health_sentinel_write_and_atomic_replace_work() {
        let dir = std::env::temp_dir().join(format!("cm-swap-test-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();
        let src = dir.join("new.exe");
        let dst = dir.join("app.exe");
        let sent = dir.join("sent.txt");
        let v_old = make_fake_pe(b"V1");
        let v_new = make_fake_pe(b"V2");
        fs::write(&dst, &v_old).unwrap();
        fs::write(&src, &v_new).unwrap();

        atomic_replace_with_retries(&src, &dst, 6).unwrap();
        assert_eq!(fs::read(&dst).unwrap(), v_new);

        write_health_sentinel(&sent, "2.0.3");
        assert_eq!(fs::read_to_string(&sent).unwrap(), "OK:2.0.3");
        let _ = fs::remove_dir_all(&dir);
    }
}
