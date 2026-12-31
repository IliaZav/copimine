mod anticheat;
mod api;
mod config;
mod console;
mod crash;
mod game_move;
mod installer;
mod mc_blocks;
mod launch_access;
mod java_runtime;
mod security_report;
mod mc_runner;
mod modrinth;
mod oauth;
mod p2p;
mod servers_dat;
mod updater;

pub fn run_preflight_self_check() -> bool {
    if !api::is_valid_semver(APP_VERSION) {
        return false;
    }
    if reqwest::Client::builder().use_rustls_tls().build().is_err() {
        return false;
    }
    if config::app_data_dir().as_os_str().is_empty() {
        return false;
    }
    let test_val = serde_json::json!({ "ok": true, "v": APP_VERSION });
    if serde_json::from_str::<serde_json::Value>(&test_val.to_string()).is_err() {
        return false;
    }
    true
}

pub fn run_update_job(job_path: &std::path::Path) -> bool {
    updater::run_update_job_file(job_path)
}

pub fn run_legacy_apply_update(pid: u32, src: std::path::PathBuf, dst: std::path::PathBuf) -> bool {
    updater::run_legacy_apply_update(pid, src, dst)
}

pub fn run_quiet_uninstall(install_dir: &std::path::Path) -> bool {
    installer::perform_uninstall(install_dir, false, false, false, None).is_ok()
}

pub fn run_headless_install_test(install_dir: &std::path::Path) -> Result<serde_json::Value, String> {
    installer::perform_install(install_dir, true, true, false, None)
}

pub fn run_headless_uninstall_test(install_dir: &std::path::Path) -> Result<serde_json::Value, String> {
    installer::perform_uninstall(install_dir, false, false, false, None)
}

use api::{is_newer_version, ApiClient};
use config::{ConfigStore, APP_VERSION, TARGET_FABRIC_LOADER, TARGET_MC_VERSION};
use console::DevConsole;
use mc_runner::GameRunner;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, RwLock};
use tauri::menu::{Menu, MenuItem, PredefinedMenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Manager, State, WebviewUrl, WebviewWindowBuilder, WindowEvent};

struct AppState {
    config: Arc<ConfigStore>,
    api: ApiClient,
    console: DevConsole,
    runner: GameRunner,
    oauth: oauth::OAuthFlow,
    p2p: p2p::P2pSeeder,
    manifest: Arc<RwLock<serde_json::Value>>,
    last_manifest_ok_at: Arc<std::sync::Mutex<Option<std::time::Instant>>>,
    moving_game_dir: Arc<AtomicBool>,
    tray_status_item: Arc<std::sync::Mutex<Option<MenuItem<tauri::Wry>>>>,
}

struct MoveFlagGuard(Arc<AtomicBool>);
impl Drop for MoveFlagGuard {
    fn drop(&mut self) {
        self.0.store(false, Ordering::SeqCst);
    }
}

fn reregister_p2p_after_dir_change(
    manifest: &serde_json::Value,
    game_dir: &Path,
    p2p: &p2p::P2pSeeder,
    console: &DevConsole,
) {
    register_self_launcher_for_p2p(manifest, p2p, console);
    let mods_dir = game_dir.join("mods");
    for key in ["mod", "voicechat"] {
        let Some(item) = manifest.get(key) else {
            continue;
        };
        let file = item.get("file").and_then(|x| x.as_str()).unwrap_or("");
        let sha256 = item.get("sha256").and_then(|x| x.as_str()).unwrap_or("");
        let block_size = item.get("blockSize").and_then(|x| x.as_u64()).unwrap_or(2 * 1024 * 1024);
        if file.is_empty() || sha256.len() != 64 {
            continue;
        }
        let dest = mods_dir.join(file);
        if dest.is_file() && anticheat::sha256_file(&dest).ok().as_deref() == Some(sha256.to_ascii_lowercase().as_str()) {
            let sz = std::fs::metadata(&dest).map(|m| m.len()).unwrap_or(0);
            if sz > 0 {
                p2p.register_verified_file(sha256, dest, sz, block_size);
            }
        }
    }
}

fn format_auth(profile: Option<&serde_json::Value>, api: &ApiClient) -> serde_json::Value {
    let Some(raw_p) = profile else {
        return serde_json::json!({
            "authenticated": false,
            "mcLinked": false,
            "linked": false,
            "userId": "",
            "login": "",
            "displayName": "Гость",
            "mcName": "",
            "mcUuid": "",
            "skinHeadUrl": "assets/px/head-player.png",
            "blocked": false,
            "blockedReason": "",
            "blockedUntil": 0
        });
    };
    let p = raw_p
        .get("account")
        .filter(|x| x.is_object())
        .unwrap_or(raw_p);
    let mut obj = p.as_object().cloned().unwrap_or_default();
    let head_raw = obj
        .get("skinHeadUrl")
        .or_else(|| obj.get("skinUrl"))
        .and_then(|x| x.as_str())
        .unwrap_or("");
    let head = if head_raw.starts_with('/') {
        api.resolve_url(head_raw)
    } else if head_raw.is_empty() {
        "assets/px/head-player.png".to_string()
    } else {
        head_raw.to_string()
    };
    let mc_linked = obj.get("linked").and_then(|x| x.as_bool()).unwrap_or(false);
    let authed = obj.get("userId").and_then(|x| x.as_str()).map(|s| !s.is_empty()).unwrap_or(false)
        || obj.get("login").and_then(|x| x.as_str()).map(|s| !s.is_empty()).unwrap_or(false);
    obj.insert("skinHeadUrl".into(), serde_json::json!(head));
    obj.insert("authenticated".into(), serde_json::json!(authed));
    obj.insert("mcLinked".into(), serde_json::json!(mc_linked));
    obj.insert("linked".into(), serde_json::json!(mc_linked));
    serde_json::Value::Object(obj)
}

pub async fn enrich_auth_avatar(auth: &mut serde_json::Value, api: &ApiClient) {
    let url = auth
        .get("skinHeadUrl")
        .and_then(|x| x.as_str())
        .unwrap_or("")
        .to_string();
    if url.starts_with("https://") || url.starts_with("http://") {
        if let Some(data_url) = api.fetch_avatar_data_url(&url).await {
            if let Some(map) = auth.as_object_mut() {
                map.insert("skinHeadUrl".into(), serde_json::json!(data_url));
            }
        }
    }
}

fn register_self_launcher_for_p2p(
    manifest: &serde_json::Value,
    p2p: &p2p::P2pSeeder,
    console: &DevConsole,
) {
    let Some(l) = manifest.get("launcher") else {
        return;
    };
    let sha256 = l.get("sha256").and_then(|x| x.as_str()).unwrap_or("").trim().to_ascii_lowercase();
    if sha256.len() != 64 || !sha256.bytes().all(|b| b.is_ascii_hexdigit()) {
        return;
    }
    let remote_ver = l.get("version").and_then(|x| x.as_str()).unwrap_or("");
    if is_newer_version(remote_ver, APP_VERSION) {
        return;
    }
    let Ok(exe_path) = std::env::current_exe() else {
        return;
    };
    let Ok(meta) = std::fs::metadata(&exe_path) else {
        return;
    };
    let expected_bytes = l.get("bytes").and_then(|x| x.as_u64()).unwrap_or(0);
    if expected_bytes > 0 && meta.len() != expected_bytes {
        return;
    }
    if p2p.shared_hashes().iter().any(|h| h == &sha256) {
        return;
    }
    if anticheat::sha256_file(&exe_path).ok().as_deref() == Some(sha256.as_str()) {
        let block_size = l.get("blockSize").and_then(|x| x.as_u64()).unwrap_or(2 * 1024 * 1024);
        p2p.register_verified_file(&sha256, exe_path, meta.len(), block_size);
        console.info("p2p", format!("Лаунчер v{} добавлен в P2P-раздачу.", APP_VERSION));
    }
}

#[tauri::command]
async fn get_bootstrap(state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    let settings = state.config.get();
    let data_dir = state.config.data_dir();
    updater::cleanup_stale_update_files(&data_dir);
    let manifest = state.api.get_manifest().await;
    *state.manifest.write().unwrap() = manifest.clone();
    if manifest.get("ok").and_then(|x| x.as_bool()) == Some(true) {
        *state.last_manifest_ok_at.lock().unwrap() = Some(std::time::Instant::now());
    }
    register_self_launcher_for_p2p(&manifest, &state.p2p, &state.console);
    let (profile, bans) = state.api.fetch_profile_and_bans().await;
    let security_flushed = crate::security_report::flush(&state.api, profile.as_ref().and_then(|p|p.get("userId")).and_then(|x|x.as_str()).unwrap_or_default()).await;
    if security_flushed > 0 { state.console.info("anticheat", format!("Доставлено отложенных отчётов: {}", security_flushed)); }
    let flushed = state.api.flush_telemetry().await;
    if flushed > 0 {
        state.console.info("telemetry", format!("Отправлено отложенных событий: {}", flushed));
    }
    if settings.send_crash_reports {
        let _ = crash::flush_pending_crashes(&state.api, &state.console).await;
    }
    let pending_consent_crash = if !settings.crash_consent_asked {
        crash::load_pending_consent()
    } else {
        None
    };
    let server = state.api.get_public_status().await;
    let update_status = updater::build_update_status(&manifest, &data_dir);
    let rollback_notice = updater::consume_rollback_notice(&data_dir);
    let mut auth = format_auth(profile.as_ref(), &state.api);
    enrich_auth_avatar(&mut auth, &state.api).await;
    Ok(serde_json::json!({
        "ok": true,
        "launcherVersion": APP_VERSION,
        "engine": "rust-tauri2",
        "settings": settings.to_ui_json(),
        "auth": auth,
        "manifest": manifest,
        "server": server,
        "bans": bans,
        "updateStatus": update_status,
        "rollbackNotice": rollback_notice,
        "logs": state.console.get_logs(),
        "pendingConsentCrash": pending_consent_crash,
        "gameState": {
            "state": if state.runner.is_running() { "running" } else { "idle" }
        }
    }))
}

#[tauri::command]
async fn refresh_state(state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    let manifest = state.api.get_manifest().await;
    *state.manifest.write().unwrap() = manifest.clone();
    if manifest.get("ok").and_then(|x| x.as_bool()) == Some(true) {
        *state.last_manifest_ok_at.lock().unwrap() = Some(std::time::Instant::now());
    }
    let (profile, bans) = state.api.fetch_profile_and_bans().await;
    let server = state.api.get_public_status().await;
    let mut auth = format_auth(profile.as_ref(), &state.api);
    enrich_auth_avatar(&mut auth, &state.api).await;
    state.console.emit_event("auth_state", auth.clone());
    state.console.emit_event("bans_updated", bans.clone());
    Ok(serde_json::json!({
        "ok": true,
        "manifest": manifest,
        "auth": auth,
        "server": server,
        "bans": bans
    }))
}

#[tauri::command]
async fn start_oauth_login(
    app: AppHandle,
    state: State<'_, AppState>,
    mode: Option<String>,
) -> Result<serde_json::Value, String> {
    state
        .oauth
        .start(
            app,
            state.api.clone(),
            state.console.clone(),
            mode.unwrap_or_else(|| "login".into()),
            format_auth,
        )
        .await
}

#[tauri::command]
async fn cancel_oauth_login(state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    state.oauth.cancel().await;
    Ok(serde_json::json!({ "ok": true }))
}

#[tauri::command]
async fn start_device_auth(state: State<'_, AppState>, mode: Option<String>) -> Result<serde_json::Value, String> {
    let body = serde_json::json!({
        "deviceName": "CopiMine Rust Launcher",
        "osName": if cfg!(windows) { "Windows" } else { "Linux" },
        "mode": mode.unwrap_or_else(|| "login".into()),
    });
    state.api.post_json("/api/v1/launcher/device/start", body, None).await
}

#[tauri::command]
async fn poll_device_auth(state: State<'_, AppState>, device_code: String) -> Result<serde_json::Value, String> {
    let res = state
        .api
        .post_json(
            "/api/v1/launcher/device/poll",
            serde_json::json!({ "deviceCode": device_code }),
            None,
        )
        .await?;
    if res.get("status").and_then(|x| x.as_str()) == Some("approved") {
        let acc = res.get("accessToken").and_then(|x| x.as_str()).unwrap_or("").to_string();
        let ref_tok = res.get("refreshToken").and_then(|x| x.as_str()).unwrap_or("").to_string();
        if !acc.is_empty() {
            state.api.save_tokens(acc, ref_tok);
        }
        let (profile, bans) = state.api.fetch_profile_and_bans().await;
        let mut auth = format_auth(profile.as_ref(), &state.api);
        enrich_auth_avatar(&mut auth, &state.api).await;
        state.console.emit_event("auth_state", auth.clone());
        state.console.emit_event("bans_updated", bans.clone());
        return Ok(serde_json::json!({ "ok": true, "status": "approved", "auth": auth, "bans": bans }));
    }
    Ok(res)
}

#[tauri::command]
async fn logout(state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    let tokens = state.api.get_tokens();
    if !tokens.access_token.is_empty() {
        let _ = state
            .api
            .post_json("/api/v1/launcher/logout", serde_json::json!({}), Some(&tokens.access_token))
            .await;
    }
    state.api.clear_tokens();
    let auth = format_auth(None, &state.api);
    let bans = serde_json::json!({ "ok": true, "banned": false, "bans": [] });
    state.console.emit_event("auth_state", auth.clone());
    state.console.emit_event("bans_updated", bans.clone());
    Ok(serde_json::json!({ "ok": true, "auth": auth, "bans": bans }))
}

#[tauri::command]
async fn check_updates(state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return Ok(serde_json::json!({
            "ok": false,
            "error": "moving_game_dir",
            "message": "Идёт перенос папки игры. Дождитесь завершения."
        }));
    }
    let settings = state.config.get();
    let manifest = state.api.get_manifest().await;
    *state.manifest.write().unwrap() = manifest.clone();
    if manifest.get("ok").and_then(|x| x.as_bool()) == Some(false) {
        state.console.error("updater", "Манифест недоступен.");
        return Ok(serde_json::json!({
            "ok": false,
            "error": "manifest_unavailable",
            "message": "Не удалось получить манифест с сервера."
        }));
    }
    *state.last_manifest_ok_at.lock().unwrap() = Some(std::time::Instant::now());
    let gdir = PathBuf::from(&settings.game_dir);
    let mods_updated = match mc_runner::sync_required_mods(&state.api, &gdir, &manifest, &state.console, &state.p2p, settings.p2p_enabled).await {
        Ok(list) => list,
        Err(e) => {
            state.console.error("updater", format!("Ошибка обновления модов: {}", e));
            let rep = crash::build_crash_report(
                "update_error",
                &e,
                None,
                manifest.get("mod").and_then(|m| m.get("version")).and_then(|x| x.as_str()).unwrap_or(""),
                "",
                "",
                &state.console.format_tail(120),
            );
            let _ = crash::handle_crash_with_consent(&state.api, &state.console, &state.config, rep).await;
            return Ok(serde_json::json!({ "ok": false, "error": "update_failed", "message": e }));
        }
    };
    let update_status = updater::build_update_status(&manifest, &state.config.data_dir());
    let launcher_avail = update_status
        .get("launcherUpdateAvailable")
        .and_then(|x| x.as_bool())
        .unwrap_or(false);
    let force_update = update_status
        .get("forceUpdate")
        .and_then(|x| x.as_bool())
        .unwrap_or(false);
    let remote_l_ver = manifest
        .get("launcher")
        .and_then(|l| l.get("version"))
        .and_then(|x| x.as_str())
        .unwrap_or(APP_VERSION);
    if !launcher_avail {
        register_self_launcher_for_p2p(&manifest, &state.p2p, &state.console);
    }
    let mod_ver = manifest.get("mod").and_then(|m| m.get("version")).and_then(|x| x.as_str()).unwrap_or("0.15.2");
    let message = if launcher_avail {
        if force_update {
            format!("Требуется обязательное обновление лаунчера v{}.", remote_l_ver)
        } else {
            format!("Доступно обновление лаунчера v{}.", remote_l_ver)
        }
    } else if !mods_updated.is_empty() {
        format!("Обновлено модов: {}", mods_updated.join(", "))
    } else {
        format!("Актуальная версия CopiMine {} (MC {}, Fabric {})", mod_ver, TARGET_MC_VERSION, TARGET_FABRIC_LOADER)
    };
    Ok(serde_json::json!({
        "ok": true,
        "modsUpdated": mods_updated,
        "updateAvailable": !mods_updated.is_empty(),
        "launcherUpdateAvailable": launcher_avail,
        "forceUpdate": force_update,
        "minLauncherVersion": update_status.get("minLauncherVersion"),
        "updateMode": update_status.get("updateMode"),
        "suppressedFailedVersion": update_status.get("suppressedFailedVersion"),
        "failedReason": update_status.get("failedReason"),
        "launcherRelease": manifest.get("launcher"),
        "currentVersion": APP_VERSION,
        "remoteVersion": remote_l_ver,
        "message": message
    }))
}

#[tauri::command]
async fn apply_launcher_update(app: AppHandle, state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return Ok(serde_json::json!({
            "ok": false,
            "message": "Идёт перенос папки игры. Обновите лаунчер после завершения."
        }));
    }
    let settings = state.config.get();
    let data_dir = state.config.data_dir();
    let manifest = state.api.get_manifest().await;
    *state.manifest.write().unwrap() = manifest.clone();
    let Some(spec) = updater::parse_release_spec(&manifest, APP_VERSION) else {
        return Ok(serde_json::json!({ "ok": false, "message": "Нет корректных данных об обновлении лаунчера." }));
    };
    if !updater::release_needs_update(&spec, APP_VERSION, std::env::current_exe().ok().as_deref()) {
        return Ok(serde_json::json!({
            "ok": true,
            "started": false,
            "message": format!("Установлена актуальная версия v{}.", APP_VERSION)
        }));
    }
    let clean_ver = spec.version.clone();
    if spec.url.is_empty() {
        return Ok(serde_json::json!({ "ok": false, "message": "Ссылка на обновление отсутствует." }));
    }
    if spec.sha256.len() != 64 || !spec.sha256.bytes().all(|b| b.is_ascii_hexdigit()) {
        return Ok(serde_json::json!({ "ok": false, "message": "Обновление отклонено: отсутствует контрольный отпечаток SHA-256." }));
    }
    let filename = format!("CopimineLauncher-{}.exe", clean_ver);
    let staged = data_dir.join(&filename);
    let _ = std::fs::remove_file(&staged);

    let peers = if settings.p2p_enabled && !spec.blocks.is_empty() {
        p2p::fetch_peers(&state.api, &spec.sha256, state.p2p.local_port()).await
    } else {
        Vec::new()
    };
    let peer_count = peers.len();
    if peer_count > 0 {
        state.console.info("p2p", format!("Обновление лаунчера v{}: сервер + пиры ({}).", clean_ver, peer_count));
    } else {
        state.console.info("updater", format!("Загрузка обновления лаунчера v{} с сервера…", clean_ver));
    }

    let dl_res = p2p::download_hybrid_p2p(
        &state.api,
        &spec.url,
        &staged,
        &spec.sha256,
        spec.bytes,
        spec.block_size,
        &spec.blocks,
        &peers,
        |dl, tot, mbps, pct, fp, fs_c| {
            let eta_sec = if mbps > 0.05 && tot > dl {
                ((tot - dl) as f64 / (1024.0 * 1024.0)) / mbps
            } else {
                0.0
            };
            state.console.emit_event(
                "update_progress",
                serde_json::json!({
                    "active": true,
                    "mode": "launcher",
                    "pct": pct,
                    "speedMbps": mbps,
                    "etaSec": eta_sec.round(),
                    "downloadedMb": (dl as f64 / 1048576.0 * 10.0).round() / 10.0,
                    "totalMb": (tot as f64 / 1048576.0 * 10.0).round() / 10.0,
                    "fromPeers": fp,
                    "fromServer": fs_c,
                    "peerCount": peer_count,
                    "filename": filename,
                    "version": clean_ver
                }),
            );
        },
    )
    .await;

    let (from_p, from_s) = match dl_res {
        Ok((_sz, _s256, _s1, fp, fs_c)) => (fp, fs_c),
        Err(primary_err) => {
            updater::log_line(&data_dir, &format!("Primary/P2P download failed for v{}: {}", clean_ver, primary_err));
            state.console.warn("updater", format!("Основная загрузка не удалась ({}). Пробуем резервные каналы…", primary_err));
            let _ = std::fs::remove_file(&staged);

            let mut candidates: Vec<String> = Vec::with_capacity(1 + spec.mirrors.len());
            candidates.push(spec.url.clone());
            candidates.extend(spec.mirrors.iter().cloned());

            let mut last_err = primary_err;
            let mut succeeded = false;
            for (idx, candidate_url) in candidates.iter().enumerate() {
                let _ = std::fs::remove_file(&staged);
                state.console.info("updater", format!("Запасная загрузка ({}/{})…", idx + 1, candidates.len()));
                let fallback_res = state
                    .api
                    .download_file(candidate_url, &staged, &spec.sha256, "", |dl, tot, mbps, pct| {
                        let eta_sec = if mbps > 0.05 && tot > dl {
                            ((tot - dl) as f64 / (1024.0 * 1024.0)) / mbps
                        } else {
                            0.0
                        };
                        state.console.emit_event(
                            "update_progress",
                            serde_json::json!({
                                "active": true,
                                "mode": "launcher",
                                "pct": pct,
                                "speedMbps": mbps,
                                "etaSec": eta_sec.round(),
                                "downloadedMb": (dl as f64 / 1048576.0 * 10.0).round() / 10.0,
                                "totalMb": (tot as f64 / 1048576.0 * 10.0).round() / 10.0,
                                "fromPeers": 0,
                                "fromServer": 1,
                                "peerCount": 0,
                                "filename": filename,
                                "version": clean_ver
                            }),
                        );
                    })
                    .await;
                match fallback_res {
                    Ok(_) => {
                        succeeded = true;
                        break;
                    }
                    Err(e) => {
                        updater::log_line(&data_dir, &format!("Mirror {} failed: {}", candidate_url, e));
                        last_err = e;
                    }
                }
            }
            if !succeeded {
                let _ = std::fs::remove_file(&staged);
                state.console.error("updater", last_err.clone());
                state.console.emit_event(
                    "update_progress",
                    serde_json::json!({ "active": false, "mode": "launcher", "error": last_err }),
                );
                return Ok(serde_json::json!({ "ok": false, "message": last_err }));
            }
            (0, 1)
        }
    };

    if let Err(pe_err) = updater::verify_pe_file(&staged) {
        let _ = std::fs::remove_file(&staged);
        updater::log_line(&data_dir, &format!("Staged PE check failed for v{}: {}", clean_ver, pe_err));
        state.console.error("updater", pe_err.clone());
        state.console.emit_event(
            "update_progress",
            serde_json::json!({ "active": false, "mode": "launcher", "error": pe_err }),
        );
        return Ok(serde_json::json!({ "ok": false, "message": pe_err }));
    }

    if let Some(ref flag) = spec.verify_flag {
        state.console.emit_event(
            "update_progress",
            serde_json::json!({
                "active": true,
                "mode": "launcher",
                "pct": 99,
                "stage": "Самопроверка обновления…",
                "fromPeers": from_p,
                "fromServer": from_s,
                "filename": filename,
                "version": clean_ver
            }),
        );
        let staged_chk = staged.clone();
        let flag_chk = flag.clone();
        let verify_res = tokio::task::spawn_blocking(move || {
            updater::run_preflight_verify(&staged_chk, &flag_chk, std::time::Duration::from_secs(6))
        })
        .await
        .map_err(|e| format!("Ошибка потока самопроверки: {}", e))?;
        if let Err(ver_err) = verify_res {
            let _ = std::fs::remove_file(&staged);
            updater::log_line(&data_dir, &format!("Preflight verify failed for v{}: {}", clean_ver, ver_err));
            state.console.error("updater", ver_err.clone());
            state.console.emit_event(
                "update_progress",
                serde_json::json!({ "active": false, "mode": "launcher", "error": ver_err }),
            );
            return Ok(serde_json::json!({ "ok": false, "message": ver_err }));
        }
    }

    state.console.info("p2p", format!("Лаунчер v{} проверен (пиры: {}, сервер: {}).", clean_ver, from_p, from_s));
    state.console.emit_event(
        "update_progress",
        serde_json::json!({
            "active": true,
            "mode": "launcher",
            "pct": 100,
            "stage": "Перезапуск лаунчера…",
            "fromPeers": from_p,
            "fromServer": from_s,
            "filename": filename,
            "version": clean_ver
        }),
    );

    let current_exe = std::env::current_exe().map_err(|e| e.to_string())?;
    if let Err(e) = updater::spawn_detached_updater(&spec, &staged, &current_exe, &data_dir) {
        let _ = std::fs::remove_file(&staged);
        let msg = format!("Не удалось запустить помощник обновления: {}", e);
        updater::log_line(&data_dir, &msg);
        state.console.error("updater", msg.clone());
        state.console.emit_event(
            "update_progress",
            serde_json::json!({ "active": false, "mode": "launcher", "error": msg }),
        );
        return Ok(serde_json::json!({ "ok": false, "message": msg }));
    }

    let _ = tokio::time::timeout(
        std::time::Duration::from_millis(800),
        state.p2p.announce_stopped(&state.api),
    )
    .await;
    app.exit(0);
    Ok(serde_json::json!({ "ok": true, "restarting": true, "fromPeers": from_p, "fromServer": from_s }))
}

#[tauri::command]
async fn launch_game(app: AppHandle, state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return Ok(serde_json::json!({
            "ok": false,
            "error": "moving_game_dir",
            "message": "Идёт перенос папки игры. Дождитесь завершения."
        }));
    }
    if state.runner.is_running() {
        return Ok(serde_json::json!({ "ok": false, "error": "already_running", "message": "Игра уже запущена." }));
    }
    let settings = state.config.get();
    let ((profile, bans), fresh_manifest) = tokio::join!(
        state.api.fetch_profile_and_bans(),
        state.api.get_manifest()
    );
    let Some(prof) = profile else {
        return Ok(serde_json::json!({ "ok": false, "error": "auth_required", "message": "Сначала войдите через copimine.ru." }));
    };
    if bans.get("banned").and_then(|x| x.as_bool()) == Some(true)
        || prof.get("blocked").and_then(|x| x.as_bool()) == Some(true)
    {
        return Ok(serde_json::json!({ "ok": false, "error": "account_banned", "message": "Аккаунт заблокирован." }));
    }
    if fresh_manifest.get("ok").and_then(|x| x.as_bool()) != Some(true) {
        return Ok(serde_json::json!({"ok":false,"error":"manifest_unavailable","message":"Не удалось проверить актуальные версии. Повторите позже."}));
    }
    let manifest = fresh_manifest;
    *state.manifest.write().unwrap() = manifest.clone();
    *state.last_manifest_ok_at.lock().unwrap() = Some(std::time::Instant::now());
    state.console.emit_event("manifest_updated",manifest.clone());
    let spec=updater::parse_release_spec(&manifest,APP_VERSION)
        .ok_or_else(|| "Не удалось проверить версию лаунчера.".to_string())?;
    if spec.sha256.len()!=64 || !spec.sha256.bytes().all(|b|b.is_ascii_hexdigit()) {
        return Ok(serde_json::json!({"ok":false,"error":"manifest_invalid","message":"Сервер не предоставил контрольную сумму лаунчера."}));
    }
    let exe=std::env::current_exe().map_err(|_| "Не удалось проверить файл лаунчера.".to_string())?;
    let actual=updater::sha256_hex_file(&exe).map_err(|_| "Не удалось проверить файл лаунчера.".to_string())?;
    match launch_access::launcher_gate(APP_VERSION,&spec.version,&actual,&spec.sha256) {
        Ok(true) => return apply_launcher_update(app,state).await,
        Ok(false) => {},
        Err(message) => return Ok(serde_json::json!({"ok":false,"error":"launcher_version","message":message})),
    }
    let runner = state.runner.clone();
    let api = state.api.clone();
    let console = state.console.clone();
    let config = state.config.clone();
    let p2p_seeder = state.p2p.clone();
    let app_hide = app.clone();
    let app_show = app.clone();
    let app_tray = app.clone();
    let app_err = app.clone();
    let tray_status_ref = state.tray_status_item.clone();

    tokio::spawn(async move {
        let res = runner
            .launch(
                api,
                console.clone(),
                config,
                p2p_seeder,
                settings,
                manifest,
                prof,
                move || {
                    if let Some(w) = app_hide.get_webview_window("main") {
                        let _ = w.hide();
                    }
                },
                move || {
                    if let Some(w) = app_show.get_webview_window("main") {
                        let _ = w.show();
                        let _ = w.set_focus();
                    }
                },
                move |status_text| {
                    if let Some(tray) = app_tray.tray_by_id("copimine-tray") {
                        let _ = tray.set_tooltip(Some(status_text));
                    }
                    if let Some(item) = tray_status_ref.lock().unwrap().as_ref() {
                        let _ = item.set_text(status_text);
                    }
                },
            )
            .await;
        // Auto-open Developer Console strictly when launch or game errors!
        if let Err(err) = res {
            console.error("launch", err.clone());
            console.emit_event("game_state", serde_json::json!({ "state": "error", "sub": err }));
            let _ = build_or_focus_console(&app_err);
        }
    });
    Ok(serde_json::json!({ "ok": true, "started": true }))
}

#[tauri::command]
fn get_pending_consent_crash(state: State<'_, AppState>) -> serde_json::Value {
    let settings = state.config.get();
    if settings.crash_consent_asked {
        return serde_json::json!({ "ok": true, "report": null });
    }
    serde_json::json!({ "ok": true, "report": crash::load_pending_consent() })
}

#[tauri::command]
async fn respond_crash_consent(
    state: State<'_, AppState>,
    send_now: bool,
    remember_always: bool,
) -> Result<serde_json::Value, String> {
    let updated = state.config.update(&serde_json::json!({
        "crashConsentAsked": true,
        "sendCrashReports": remember_always && send_now,
    }));
    let pending = crash::load_pending_consent();
    crash::clear_pending_consent();
    let mut sent_id: Option<String> = None;
    if send_now {
        if let Some(rep) = pending {
            sent_id = crash::send_crash_report(&state.api, &state.console, rep).await;
        }
    } else {
        state.console.info("crash", "Пользователь отказался от отправки лога сбоя. Лог удалён из очереди.");
    }
    Ok(serde_json::json!({
        "ok": true,
        "sent": sent_id.is_some(),
        "crashId": sent_id,
        "settings": updated.to_ui_json()
    }))
}

#[tauri::command]
fn save_settings(state: State<'_, AppState>, mut patch: serde_json::Value) -> serde_json::Value {
    let locked_dir = state.runner.is_running() || state.moving_game_dir.load(Ordering::SeqCst);
    if locked_dir {
        if let Some(obj) = patch.as_object_mut() {
            obj.remove("gameDir");
        }
    }
    let prev_dir = state.config.get().game_dir;
    let updated = state.config.update(&patch);
    if !locked_dir && updated.game_dir != prev_dir {
        let dest = PathBuf::from(&updated.game_dir);
        anticheat::adapt_to_game_dir(&dest, &state.console);
        let manifest = state.manifest.read().unwrap().clone();
        state.p2p.clear_files();
        reregister_p2p_after_dir_change(&manifest, &dest, &state.p2p, &state.console);
    }
    state.api.set_base_url(&updated.base_url);
    state.p2p.set_enabled(updated.p2p_enabled);
    state.p2p.set_upload_limit_mbps(updated.p2p_upload_mbps);
    state.console.info("config", format!("Настройки сохранены (RAM {} ГБ, тема: {}, P2P: {})", updated.ram_gb, updated.theme_override, if updated.p2p_enabled { "вкл" } else { "выкл" }));
    serde_json::json!({ "ok": true, "settings": updated.to_ui_json() })
}

#[tauri::command]
fn get_game_dir_info(state: State<'_, AppState>) -> serde_json::Value {
    let cur = PathBuf::from(state.config.get().game_dir);
    let info = game_move::inspect_game_dir(&cur);
    let preview = game_move::preview_install_dir(&cur);
    serde_json::json!({ "ok": true, "info": info, "installPreview": preview })
}

#[tauri::command]
async fn preview_install_dir(target_dir: String) -> Result<serde_json::Value, String> {
    let preview = tokio::task::spawn_blocking(move || game_move::preview_install_dir_raw(&target_dir, false))
        .await
        .map_err(|e| e.to_string())?;
    Ok(serde_json::json!({ "ok": preview.ok, "preview": preview }))
}

#[tauri::command]
async fn pick_install_dir(state: State<'_, AppState>, current_dir: Option<String>) -> Result<serde_json::Value, String> {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return Ok(serde_json::json!({ "ok": false, "message": "Дождитесь завершения переноса." }));
    }
    if state.runner.is_running() {
        return Ok(serde_json::json!({ "ok": false, "message": "Закройте Minecraft перед выбором папки." }));
    }
    let cur = current_dir
        .as_deref()
        .map(|s| s.trim().trim_matches('"').trim())
        .filter(|s| !s.is_empty())
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from(state.config.get().game_dir));
    let picked = tokio::task::spawn_blocking(move || {
        let mut dlg = rfd::FileDialog::new();
        if let Some(start) = game_move::nearest_existing_ancestor(&cur)
            .and_then(|p| p.parent().map(Path::to_path_buf).or(Some(p)))
        {
            dlg = dlg.set_directory(start);
        }
        dlg.pick_folder()
    })
    .await
    .map_err(|e| e.to_string())?;
    let Some(dir) = picked else {
        return Ok(serde_json::json!({ "ok": false, "cancelled": true }));
    };
    let preview = tokio::task::spawn_blocking(move || game_move::preview_install_dir(&dir))
        .await
        .map_err(|e| e.to_string())?;
    Ok(serde_json::json!({ "ok": preview.ok, "preview": preview }))
}

#[tauri::command]
fn confirm_install_dir(state: State<'_, AppState>, target_dir: String) -> serde_json::Value {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return serde_json::json!({ "ok": false, "error": "moving", "message": "Дождитесь завершения переноса." });
    }
    if state.runner.is_running() {
        return serde_json::json!({ "ok": false, "error": "running", "message": "Закройте Minecraft перед сменой папки." });
    }
    let preview = game_move::preview_install_dir_raw(&target_dir, false);
    if !preview.ok {
        let err_msg = if preview.error.is_empty() {
            "Неподходящая папка установки.".to_string()
        } else {
            preview.error.clone()
        };
        return serde_json::json!({
            "ok": false,
            "error": "invalid_dir",
            "message": err_msg,
            "preview": preview
        });
    }
    let dest = PathBuf::from(&preview.path);
    let p = dest.to_string_lossy().to_string();
    match state.config.set_game_dir(&p) {
        Ok(updated) => {
            let final_dir = PathBuf::from(&updated.game_dir);
            anticheat::adapt_to_game_dir(&final_dir, &state.console);
            let info = game_move::inspect_game_dir(&final_dir);
            let manifest = state.manifest.read().unwrap().clone();
            state.p2p.clear_files();
            reregister_p2p_after_dir_change(&manifest, &final_dir, &state.p2p, &state.console);
            state.console.info("config", format!("Выбрана папка установки Minecraft: {}", updated.game_dir));
            serde_json::json!({
                "ok": true,
                "path": updated.game_dir,
                "info": info,
                "existingInstall": preview.existing_install,
                "settings": updated.to_ui_json()
            })
        }
        Err(e) => serde_json::json!({ "ok": false, "error": "save_failed", "message": e }),
    }
}

#[tauri::command]
fn choose_game_dir(state: State<'_, AppState>) -> serde_json::Value {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return serde_json::json!({ "ok": false, "error": "moving", "message": "Дождитесь завершения переноса." });
    }
    if state.runner.is_running() {
        return serde_json::json!({ "ok": false, "error": "running", "message": "Закройте Minecraft перед сменой папки." });
    }
    let cur = PathBuf::from(state.config.get().game_dir);
    let mut dlg = rfd::FileDialog::new();
    if let Some(start) = game_move::nearest_existing_ancestor(&cur) {
        dlg = dlg.set_directory(start);
    }
    if let Some(picked) = dlg.pick_folder() {
        let preview = game_move::preview_install_dir(&picked);
        let dest = PathBuf::from(&preview.path);
        if !preview.ok && preview.error.contains("отдельную папку") {
            return serde_json::json!({
                "ok": false,
                "error": "forbidden_root",
                "message": preview.error
            });
        }
        if let Err(err) = game_move::probe_dir_writable(&dest) {
            return serde_json::json!({ "ok": false, "error": "not_writable", "message": err });
        }
        let had_files = game_move::inspect_game_dir(&cur).has_files;
        let p = dest.to_string_lossy().to_string();
        match state.config.set_game_dir(&p) {
            Ok(updated) => {
                let final_dir = PathBuf::from(&updated.game_dir);
                anticheat::adapt_to_game_dir(&final_dir, &state.console);
                let info = game_move::inspect_game_dir(&final_dir);
                let manifest = state.manifest.read().unwrap().clone();
                state.p2p.clear_files();
                reregister_p2p_after_dir_change(&manifest, &final_dir, &state.p2p, &state.console);
                state.console.info("config", format!("Папка игры изменена на {}", updated.game_dir));
                return serde_json::json!({
                    "ok": true,
                    "path": updated.game_dir,
                    "info": info,
                    "existingInstall": preview.existing_install,
                    "suggestedSubfolder": preview.suggested_subfolder,
                    "hadPreviousFiles": had_files && !game_move::is_child_or_same(&cur, &dest) && cur != dest
                });
            }
            Err(e) => {
                return serde_json::json!({ "ok": false, "error": "save_failed", "message": e });
            }
        }
    }
    serde_json::json!({ "ok": false, "cancelled": true })
}

#[tauri::command]
async fn pick_move_target(state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return Ok(serde_json::json!({ "ok": false, "message": "Перенос уже идёт." }));
    }
    if state.runner.is_running() {
        return Ok(serde_json::json!({ "ok": false, "message": "Закройте Minecraft перед переносом папки игры." }));
    }
    let cur = PathBuf::from(state.config.get().game_dir);
    let picked = tokio::task::spawn_blocking(move || {
        let mut dlg = rfd::FileDialog::new();
        if let Some(start) = game_move::nearest_existing_ancestor(&cur).and_then(|p| p.parent().map(Path::to_path_buf).or(Some(p))) {
            dlg = dlg.set_directory(start);
        }
        dlg.pick_folder()
    })
    .await
    .map_err(|e| e.to_string())?;
    let Some(dir) = picked else {
        return Ok(serde_json::json!({ "ok": false, "cancelled": true }));
    };
    let src = PathBuf::from(state.config.get().game_dir);
    let preview = tokio::task::spawn_blocking(move || game_move::preview_move(&src, &dir))
        .await
        .map_err(|e| e.to_string())?;
    Ok(serde_json::json!({ "ok": preview.ok, "preview": preview }))
}

#[tauri::command]
async fn move_game_dir(state: State<'_, AppState>, target_dir: String) -> Result<serde_json::Value, String> {
    if state.runner.is_running() {
        return Ok(serde_json::json!({
            "ok": false,
            "message": "Закройте Minecraft перед переносом папки игры."
        }));
    }
    if state
        .moving_game_dir
        .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
        .is_err()
    {
        return Ok(serde_json::json!({
            "ok": false,
            "message": "Перенос уже выполняется."
        }));
    }
    let _guard = MoveFlagGuard(state.moving_game_dir.clone());
    let src = PathBuf::from(state.config.get().game_dir);
    let dst = PathBuf::from(target_dir.trim());

    // Pause P2P and drop references to old game_dir so Windows never keeps file handles locked!
    let p2p_was_paused = state.runner.is_running();
    state.p2p.set_paused_for_game(true);
    state.p2p.clear_files();
    tokio::time::sleep(std::time::Duration::from_millis(160)).await;

    let config = state.config.clone();
    let console = state.console.clone();
    console.info("move", format!("Перенос папки игры: {} -> {}", src.display(), dst.display()));

    let move_res = tokio::task::spawn_blocking(move || {
        game_move::execute_game_move(
            &src,
            &dst,
            false,
            |new_path| config.set_game_dir(new_path).map(|_| ()),
            |progress| {
                console.emit_event(
                    "move_progress",
                    serde_json::to_value(&progress).unwrap_or_else(|_| serde_json::json!({})),
                );
            },
        )
    })
    .await
    .map_err(|e| format!("Ошибка потока переноса: {}", e))?;

    let new_gdir = PathBuf::from(state.config.get().game_dir);
    let manifest = state.manifest.read().unwrap().clone();
    reregister_p2p_after_dir_change(&manifest, &new_gdir, &state.p2p, &state.console);
    state.p2p.set_paused_for_game(p2p_was_paused);

    match move_res {
        Ok(res) => {
            anticheat::adapt_to_game_dir(&new_gdir, &state.console);
            if !res.warning.is_empty() {
                state.console.warn("move", res.warning.clone());
            } else {
                state.console.info("move", res.message.clone());
            }
            let info = game_move::inspect_game_dir(&new_gdir);
            Ok(serde_json::json!({
                "ok": true,
                "result": res,
                "settings": state.config.get().to_ui_json(),
                "info": info
            }))
        }
        Err(err) => {
            state.console.error("move", format!("Перенос отменён: {}", err));
            state.console.emit_event(
                "move_progress",
                serde_json::json!({ "active": false, "error": err }),
            );
            Ok(serde_json::json!({ "ok": false, "message": err }))
        }
    }
}

#[tauri::command]
fn open_path(state: State<'_, AppState>, target: String) -> serde_json::Value {
    let gdir = PathBuf::from(state.config.get().game_dir);
    let dest = match target.trim() {
        "logs" | "logs_dir" => state.console.logs_dir(),
        "mods" => gdir.join("mods"),
        "shaderpacks" | "shaders" => gdir.join("shaderpacks"),
        "resourcepacks" => gdir.join("resourcepacks"),
        _ => gdir,
    };
    let _ = std::fs::create_dir_all(&dest);
    match open::that(&dest) {
        Ok(_) => serde_json::json!({ "ok": true, "path": dest.to_string_lossy() }),
        Err(e) => serde_json::json!({ "ok": false, "error": e.to_string() }),
    }
}

#[tauri::command]
fn open_external(url: String) -> serde_json::Value {
    if !(url.starts_with("https://") || url.starts_with("http://")) {
        return serde_json::json!({ "ok": false, "error": "invalid_url" });
    }
    match open::that(&url) {
        Ok(_) => serde_json::json!({ "ok": true }),
        Err(e) => serde_json::json!({ "ok": false, "error": e.to_string() }),
    }
}

#[tauri::command]
fn copy_text(text: String) -> serde_json::Value {
    match arboard::Clipboard::new().and_then(|mut c| c.set_text(text)) {
        Ok(_) => serde_json::json!({ "ok": true }),
        Err(e) => serde_json::json!({ "ok": false, "error": e.to_string() }),
    }
}

#[tauri::command]
fn get_logs(state: State<'_, AppState>) -> Vec<console::LogEntry> {
    state.console.get_logs()
}

#[tauri::command]
fn clear_logs(state: State<'_, AppState>) -> serde_json::Value {
    state.console.clear();
    serde_json::json!({ "ok": true })
}

/// Separate native Developer Console window (`console.html`).
/// MUST be async / off-main-thread: calling `WebviewWindowBuilder::build()` synchronously
/// inside a Windows Tauri v2 command or tray callback deadlocks WebView2 (white frozen window).
fn build_or_focus_console(app: &AppHandle) -> Result<serde_json::Value, String> {
    if let Some(win) = app.get_webview_window("console") {
        let _ = win.show();
        let _ = win.unminimize();
        let _ = win.set_focus();
        return Ok(serde_json::json!({ "ok": true, "focused": true }));
    }
    let mut builder = WebviewWindowBuilder::new(app, "console", WebviewUrl::App("console.html".into()))
        .title("CopiMine — Консоль разработчика")
        .inner_size(860.0, 480.0)
        .min_inner_size(620.0, 320.0)
        .resizable(true)
        .decorations(true)
        .center();
    if let Some(icon) = app.default_window_icon().cloned() {
        builder = builder.icon(icon).map_err(|e| e.to_string())?;
    }
    let _win = builder.build().map_err(|e| e.to_string())?;
    Ok(serde_json::json!({ "ok": true, "created": true }))
}

#[tauri::command]
async fn open_console_window(app: AppHandle) -> Result<serde_json::Value, String> {
    build_or_focus_console(&app)
}

#[tauri::command]
async fn library_search(
    state: State<'_, AppState>,
    project_type: String,
    query: String,
    offset: Option<u32>,
) -> Result<serde_json::Value, String> {
    let settings = state.config.get();
    modrinth::search_modrinth(
        &state.api,
        Path::new(&settings.game_dir),
        &project_type,
        &query,
        offset.unwrap_or(0),
        &settings.curseforge_api_key,
    )
    .await
}

#[tauri::command]
async fn library_install(
    state: State<'_, AppState>,
    project_id: String,
    project_type: String,
) -> Result<serde_json::Value, String> {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return Err("Идёт перенос папки игры. Дождитесь завершения.".into());
    }
    let gdir = PathBuf::from(state.config.get().game_dir);
    modrinth::install_modrinth_project(&state.api, &gdir, &state.console, &project_id, &project_type).await
}

#[tauri::command]
async fn get_mc_block_textures(
    state: State<'_, AppState>,
    mc_version: Option<String>,
) -> Result<serde_json::Value, String> {
    let settings = state.config.get();
    let manifest_ver = state
        .manifest
        .read()
        .unwrap()
        .get("minecraft")
        .and_then(|x| x.as_str())
        .unwrap_or(TARGET_MC_VERSION)
        .to_string();
    let ver = mc_version
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .unwrap_or(manifest_ver);
    let game_dir = PathBuf::from(settings.game_dir);
    tokio::task::spawn_blocking(move || mc_blocks::load_mc_block_textures_json(&game_dir, &ver))
        .await
        .map_err(|e| format!("block textures task failed: {e}"))
}

#[tauri::command]
async fn library_installed(
    state: State<'_, AppState>,
    project_type: Option<String>,
) -> Result<serde_json::Value, String> {
    let gdir = PathBuf::from(state.config.get().game_dir);
    let ptype = project_type.unwrap_or_else(|| "all".into());
    let (items, counts) = modrinth::list_installed_enriched(&state.api, &gdir, &ptype).await;
    Ok(serde_json::json!({ "ok": true, "items": items, "counts": counts }))
}

#[tauri::command]
fn library_remove(state: State<'_, AppState>, project_type: String, filename: String) -> Result<serde_json::Value, String> {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return Err("Идёт перенос папки игры. Дождитесь завершения.".into());
    }
    let gdir = PathBuf::from(state.config.get().game_dir);
    modrinth::remove_installed(&gdir, &project_type, &filename)?;
    Ok(serde_json::json!({ "ok": true }))
}

#[tauri::command]
fn window_minimize(app: AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        let _ = w.minimize();
    }
}

#[tauri::command]
fn window_toggle_maximize(app: AppHandle) {
    if let Some(w) = app.get_webview_window("main") {
        if w.is_maximized().unwrap_or(false) {
            let _ = w.unmaximize();
        } else {
            let _ = w.maximize();
        }
    }
}

/// Seamless tray-mode close: while Minecraft is running, hide to system tray without interrupting anticheat!
#[tauri::command]
async fn window_close(app: AppHandle, state: State<'_, AppState>) -> Result<serde_json::Value, String> {
    if state.moving_game_dir.load(Ordering::SeqCst) {
        return Ok(serde_json::json!({
            "ok": false,
            "moving": true,
            "message": "Идёт перенос папки игры. Дождитесь завершения, чтобы не потерять файлы."
        }));
    }
    if state.runner.is_running() {
        if let Some(w) = app.get_webview_window("main") {
            let _ = w.hide();
        }
        state.console.info("tray", "Лаунчер свёрнут в трей — античит продолжает работать.");
        return Ok(serde_json::json!({ "ok": true, "hiddenToTray": true }));
    }
    let _ = tokio::time::timeout(
        std::time::Duration::from_millis(1200),
        state.p2p.announce_stopped(&state.api),
    )
    .await;
    app.exit(0);
    Ok(serde_json::json!({ "ok": true }))
}

#[tauri::command]
async fn quit_launcher(app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    state.runner.terminate();
    let _ = tokio::time::timeout(
        std::time::Duration::from_millis(1200),
        state.p2p.announce_stopped(&state.api),
    )
    .await;
    app.exit(0);
    Ok(())
}

pub fn run() {
    let mode = installer::detect_app_mode();
    if mode != installer::AppMode::Launcher {
        let is_uninstall = mode == installer::AppMode::Uninstall;
        let url = if is_uninstall { "uninstall.html" } else { "setup.html" };
        let title = if is_uninstall {
            "Удаление CopiMine Launcher"
        } else {
            "Установка CopiMine Launcher"
        };
        let win_h = if is_uninstall { 448.0 } else { 516.0 };

        tauri::Builder::default()
            .setup(move |app| {
                let mut builder = WebviewWindowBuilder::new(app, "main", WebviewUrl::App(url.into()))
                    .title(title)
                    .inner_size(564.0, win_h)
                    .resizable(false)
                    .decorations(false)
                    .center();
                if let Some(icon) = app.default_window_icon().cloned() {
                    builder = builder.icon(icon)?;
                }
                let _win = builder.build()?;
                Ok(())
            })
            .invoke_handler(tauri::generate_handler![
                installer::installer_get_info,
                installer::installer_pick_dir,
                installer::installer_run,
                installer::installer_finish,
                installer::uninstaller_run,
                installer::installer_open_site,
                installer::installer_minimize,
                installer::installer_close,
            ])
            .run(tauri::generate_context!())
            .expect("error while running CopiMine Installer");
        return;
    }

    crash::install_panic_hook();
    let config = Arc::new(ConfigStore::load());
    let settings = config.get();
    let api = ApiClient::new(settings.base_url.clone());
    let console = DevConsole::new(config.logs_dir());
    let runner = GameRunner::new();
    let manifest = Arc::new(RwLock::new(serde_json::json!({
        "minecraft": TARGET_MC_VERSION,
        "fabricLoader": TARGET_FABRIC_LOADER,
        "javaMin": 25,
        "serverAddress": "copimine.ru",
        "styling": {}
    })));

    console.info("app", format!("Запуск CopiMine Launcher v{}", APP_VERSION));
    console.anticheat("Проверка файлов активна.");

    let p2p = p2p::P2pSeeder::new(settings.p2p_enabled, settings.p2p_upload_mbps);
    let data_dir_boot = config.data_dir();
    let moving_game_dir = Arc::new(AtomicBool::new(false));
    let last_manifest_ok_at = Arc::new(std::sync::Mutex::new(None::<std::time::Instant>));

    let tray_status_item = Arc::new(std::sync::Mutex::new(None));
    let state = AppState {
        config: config.clone(),
        api: api.clone(),
        console: console.clone(),
        runner: runner.clone(),
        oauth: oauth::OAuthFlow::new(),
        p2p: p2p.clone(),
        manifest: manifest.clone(),
        last_manifest_ok_at: last_manifest_ok_at.clone(),
        moving_game_dir: moving_game_dir.clone(),
        tray_status_item: tray_status_item.clone(),
    };

    let bg_config = config;
    let bg_api = api.clone();
    let bg_console = console.clone();
    let bg_runner = runner;
    let bg_manifest = manifest;
    let bg_last_manifest_ok_at = last_manifest_ok_at;
    let bg_moving = moving_game_dir;
    let bg_p2p = p2p.clone();
    let bg_data_dir = data_dir_boot.clone();

    tauri::Builder::default()
        .manage(state)
        .setup(move |app| {
            p2p.ensure_started(api.clone(), console.clone());
            let mut builder = WebviewWindowBuilder::new(app, "main", WebviewUrl::App("index.html".into()))
                .title("CopiMine Launcher")
                .inner_size(960.0, 560.0)
                .resizable(false)
                .decorations(false)
                .center();
            if let Some(icon) = app.default_window_icon().cloned() {
                builder = builder.icon(icon)?;
            }
            let _main_win = builder.build()?;

            let args: Vec<String> = std::env::args().collect();
            if let Some(pos) = args.iter().position(|a| a == "--cm-post-update-check") {
                if let Some(sentinel) = args.get(pos + 1) {
                    updater::write_health_sentinel(&PathBuf::from(sentinel), APP_VERSION);
                }
            }
            updater::record_healthy_version(&data_dir_boot, APP_VERSION);

            console.attach_app(app.handle().clone());

            if oauth::activation_token().is_some() && api.get_tokens().access_token.is_empty() {
                let act_handle=app.handle().clone();let act_api=api.clone();let act_console=console.clone();let flow=app.state::<AppState>().oauth.clone();
                tauri::async_runtime::spawn(async move{
                    tokio::time::sleep(std::time::Duration::from_secs(2)).await;
                    if act_api.get_tokens().access_token.is_empty(){let _=flow.start(act_handle,act_api,act_console,"activation".into(),format_auth).await;}
                });
            }

            // Immediate startup update check (reusing get_bootstrap()'s fresh manifest when <20s old
            // to avoid duplicate requests), then gentle periodic polling (12-15 min + jitter,
            // exponential backoff on errors, ETag/304, skipped while MC runs or moving game_dir).
            tauri::async_runtime::spawn(async move {
                let base_secs: u64 = 12 * 60;
                let max_backoff: u64 = 4; // up to ~48-60 min on errors
                let mut backoff: u64 = 1;
                let mut last_etag: Option<String> = None;
                let mut last_notified_launcher: Option<(String, bool)> = None;
                let mut last_notified_mod_sha = String::new();
                let mut first_tick = true;

                loop {
                    if first_tick {
                        first_tick = false;
                        // Give the webview ~2s to attach event listeners and finish get_bootstrap().
                        tokio::time::sleep(std::time::Duration::from_secs(2)).await;
                    } else {
                        let jitter_secs = (uuid::Uuid::new_v4().as_bytes()[0] as u64) % 180;
                        let wait_secs = base_secs.saturating_mul(backoff) + jitter_secs;
                        tokio::time::sleep(std::time::Duration::from_secs(wait_secs)).await;
                    }

                    if bg_runner.is_running() || bg_moving.load(Ordering::SeqCst) {
                        continue;
                    }
                    let cfg = bg_config.get();
                    if !cfg.auto_update_launcher && !cfg.auto_update_game {
                        continue;
                    }

                    let recent_boot_manifest = {
                        let ts = *bg_last_manifest_ok_at.lock().unwrap();
                        if let Some(at) = ts {
                            if at.elapsed() < std::time::Duration::from_secs(20) {
                                Some(bg_manifest.read().unwrap().clone())
                            } else {
                                None
                            }
                        } else {
                            None
                        }
                    };

                    let fetched = if let Some(cached) = recent_boot_manifest {
                        api::ManifestFetchResult::Updated { manifest: cached, etag: last_etag.clone() }
                    } else {
                        bg_api.fetch_manifest_if_changed(last_etag.as_deref()).await
                    };

                    match fetched {
                        api::ManifestFetchResult::NotModified => {
                            backoff = 1;
                        }
                        api::ManifestFetchResult::Error(_) => {
                            backoff = (backoff.saturating_mul(2)).min(max_backoff);
                        }
                        api::ManifestFetchResult::Updated { manifest: fresh, etag } => {
                            backoff = 1;
                            if etag.is_some() {
                                last_etag = etag;
                            }
                            *bg_last_manifest_ok_at.lock().unwrap() = Some(std::time::Instant::now());
                            let (prev_mod_sha, manifest_changed) = {
                                let mut guard = bg_manifest.write().unwrap();
                                let prev_sha = guard
                                    .get("mod")
                                    .and_then(|m| m.get("sha256"))
                                    .and_then(|x| x.as_str())
                                    .unwrap_or("")
                                    .to_ascii_lowercase();
                                let changed = *guard != fresh;
                                *guard = fresh.clone();
                                (prev_sha, changed)
                            };
                            if manifest_changed {
                                bg_console.emit_event("manifest_updated", fresh.clone());
                            }
                            let status = updater::build_update_status(&fresh, &bg_data_dir);
                            let launcher_avail = status
                                .get("launcherUpdateAvailable")
                                .and_then(|x| x.as_bool())
                                .unwrap_or(false);
                            let force_update = status
                                .get("forceUpdate")
                                .and_then(|x| x.as_bool())
                                .unwrap_or(false);
                            if launcher_avail {
                                let remote_ver = fresh
                                    .get("launcher")
                                    .and_then(|l| l.get("version"))
                                    .and_then(|x| x.as_str())
                                    .unwrap_or("")
                                    .to_string();
                                let key = (remote_ver.clone(), force_update);
                                if last_notified_launcher.as_ref() != Some(&key) {
                                    last_notified_launcher = Some(key);
                                    bg_console.info(
                                        "updater",
                                        format!("Обнаружено обновление лаунчера v{}.", remote_ver),
                                    );
                                    bg_console.emit_event(
                                        "launcher_update_available",
                                        serde_json::json!({
                                            "launcherRelease": fresh.get("launcher"),
                                            "launcherUpdateAvailable": true,
                                            "forceUpdate": force_update,
                                            "suppressedFailedVersion": status.get("suppressedFailedVersion"),
                                            "failedReason": status.get("failedReason"),
                                            "remoteVersion": remote_ver,
                                        }),
                                    );
                                }
                            } else {
                                last_notified_launcher = None;
                                register_self_launcher_for_p2p(&fresh, &bg_p2p, &bg_console);
                                if cfg.auto_update_game {
                                    let new_mod_sha = fresh
                                        .get("mod")
                                        .and_then(|m| m.get("sha256"))
                                        .and_then(|x| x.as_str())
                                        .unwrap_or("")
                                        .to_ascii_lowercase();
                                    let new_mod_ver = fresh
                                        .get("mod")
                                        .and_then(|m| m.get("version"))
                                        .and_then(|x| x.as_str())
                                        .unwrap_or("");
                                    if new_mod_sha.len() == 64
                                        && !prev_mod_sha.is_empty()
                                        && new_mod_sha != prev_mod_sha
                                        && new_mod_sha != last_notified_mod_sha
                                    {
                                        last_notified_mod_sha = new_mod_sha.clone();
                                        bg_console.info(
                                            "updater",
                                            format!("Доступно обновление мода CopiMine {}.", new_mod_ver),
                                        );
                                        bg_console.emit_event(
                                            "mod_update_available",
                                            serde_json::json!({
                                                "version": new_mod_ver,
                                                "sha256": new_mod_sha,
                                            }),
                                        );
                                    }
                                }
                            }
                        }
                    }
                }
            });

            // Build Windows System Tray Icon with live Anti-Cheat status + quick Appeal link
            let status_item = MenuItem::with_id(app, "ac_status", "CopiMine Античит — готов", false, None::<&str>)?;
            *tray_status_item.lock().unwrap() = Some(status_item.clone());
            let sep_top = PredefinedMenuItem::separator(app)?;
            let open_item = MenuItem::with_id(app, "open", "Открыть лаунчер", true, None::<&str>)?;
            let folder_item = MenuItem::with_id(app, "folder", "Открыть папку игры", true, None::<&str>)?;
            let appeal_item = MenuItem::with_id(app, "appeal", "Подать апелляцию (copimine.ru)", true, None::<&str>)?;
            let sep = PredefinedMenuItem::separator(app)?;
            let quit_item = MenuItem::with_id(app, "quit", "Выйти (остановить игру)", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&status_item, &sep_top, &open_item, &folder_item, &appeal_item, &sep, &quit_item])?;

            let mut tray = TrayIconBuilder::with_id("copimine-tray")
                .tooltip("CopiMine Launcher — Античит готов")
                .menu(&menu)
                .show_menu_on_left_click(false)
                .on_menu_event(|app, ev| match ev.id.as_ref() {
                    "open" => {
                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.unminimize();
                            let _ = w.set_focus();
                        }
                    }
                    "folder" => {
                        let st = app.state::<AppState>();
                        let gdir = PathBuf::from(st.config.get().game_dir);
                        let _ = std::fs::create_dir_all(&gdir);
                        let _ = open::that(gdir);
                    }
                    "appeal" => {
                        let _ = open::that("https://copimine.ru/#appeal");
                    }
                    "quit" => {
                        let app_c = app.clone();
                        tauri::async_runtime::spawn(async move {
                            let st = app_c.state::<AppState>();
                            st.runner.terminate();
                            let _ = tokio::time::timeout(
                                std::time::Duration::from_millis(1200),
                                st.p2p.announce_stopped(&st.api),
                            )
                            .await;
                            app_c.exit(0);
                        });
                    }
                    _ => {}
                })
                .on_tray_icon_event(|tray, event| {
                    if let TrayIconEvent::Click {
                        button: MouseButton::Left,
                        button_state: MouseButtonState::Up,
                        ..
                    } = event
                    {
                        let app = tray.app_handle();
                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.unminimize();
                            let _ = w.set_focus();
                        }
                    }
                });

            if let Some(icon) = app.default_window_icon().cloned() {
                tray = tray.icon(icon);
            }
            tray.build(app)?;
            Ok(())
        })
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { api, .. } = event {
                if window.label() == "main" {
                    let st = window.app_handle().state::<AppState>();
                    if st.moving_game_dir.load(Ordering::SeqCst) {
                        api.prevent_close();
                        st.console.warn("move", "Окно не закрыто: идёт перенос папки игры.");
                        return;
                    }
                    if st.runner.is_running() {
                        api.prevent_close();
                        let _ = window.hide();
                        st.console.info("tray", "Окно скрыто в трей — античит продолжает работу.");
                    }
                }
            }
        })
        .invoke_handler(tauri::generate_handler![
            get_bootstrap,
            refresh_state,
            start_oauth_login,
            cancel_oauth_login,
            start_device_auth,
            poll_device_auth,
            logout,
            check_updates,
            apply_launcher_update,
            launch_game,
            get_pending_consent_crash,
            respond_crash_consent,
            save_settings,
            get_game_dir_info,
            preview_install_dir,
            pick_install_dir,
            confirm_install_dir,
            choose_game_dir,
            pick_move_target,
            move_game_dir,
            open_path,
            open_external,
            copy_text,
            get_logs,
            clear_logs,
            open_console_window,
            library_search,
            library_install,
            library_installed,
            library_remove,
            get_mc_block_textures,
            window_minimize,
            window_toggle_maximize,
            window_close,
            quit_launcher
        ])
        .run(tauri::generate_context!())
        .expect("error while running CopiMine Launcher");
}
