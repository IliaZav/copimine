use crate::anticheat::{
    scan_prelaunch, validate_jvm_args, EventWatcherHandle, DANGEROUS_ENV_VARS,
};
use crate::api::ApiClient;
use crate::config::{ConfigStore, LauncherSettings, APP_VERSION, TARGET_FABRIC_LOADER, TARGET_MC_VERSION};
use crate::console::DevConsole;
use std::collections::HashSet;
use std::fs;
use std::io::{BufRead, BufReader};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::{Duration, Instant};

#[cfg(windows)]
use std::os::windows::process::CommandExt;

const MOJANG_MANIFEST_URL: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
const MOJANG_RESOURCES_URL: &str = "https://resources.download.minecraft.net";

fn read_fabric_mod_id(path: &Path) -> Option<String> {
    let f = fs::File::open(path).ok()?;
    let mut z = zip::ZipArchive::new(f).ok()?;
    let mut entry = z.by_name("fabric.mod.json").ok()?;
    let mut txt = String::new();
    std::io::Read::read_to_string(&mut std::io::Read::take(&mut entry, 256 * 1024), &mut txt).ok()?;
    let v: serde_json::Value = serde_json::from_str(&txt).ok()?;
    v.get("id").and_then(|x| x.as_str()).map(|s| s.to_string())
}

fn manifest_versions(manifest: &serde_json::Value) -> (String, String) {
    let mc = manifest
        .get("minecraft")
        .and_then(|x| x.as_str())
        .filter(|s| !s.trim().is_empty())
        .unwrap_or(TARGET_MC_VERSION)
        .to_string();
    let loader = manifest
        .get("fabricLoader")
        .and_then(|x| x.as_str())
        .filter(|s| !s.trim().is_empty())
        .unwrap_or(TARGET_FABRIC_LOADER)
        .to_string();
    (mc, loader)
}

fn file_sig(path: &Path) -> Option<(u64, u128)> {
    let m = fs::metadata(path).ok()?;
    let mt = m
        .modified()
        .ok()?
        .duration_since(std::time::UNIX_EPOCH)
        .ok()?
        .as_nanos();
    Some((m.len(), mt))
}

fn mods_dir_fingerprint(mods_dir: &Path) -> String {
    let Ok(rd) = fs::read_dir(mods_dir) else {
        return String::new();
    };
    let mut rows: Vec<String> = Vec::new();
    for ent in rd.flatten() {
        let p = ent.path();
        if !p.is_file() {
            continue;
        }
        let name = p.file_name().and_then(|s| s.to_str()).unwrap_or("");
        if !name.to_ascii_lowercase().ends_with(".jar") {
            continue;
        }
        if let Some((sz, mt)) = file_sig(&p) {
            rows.push(format!("{}:{}:{}", name, sz, mt / 1_000_000));
        }
    }
    rows.sort();
    rows.join("|")
}

fn read_json_map(path: &Path) -> serde_json::Map<String, serde_json::Value> {
    fs::read_to_string(path)
        .ok()
        .and_then(|s| serde_json::from_str::<serde_json::Value>(&s).ok())
        .and_then(|v| v.as_object().cloned())
        .unwrap_or_default()
}

fn write_json_value(path: &Path, val: &serde_json::Value) {
    if let Some(parent) = path.parent() {
        let _ = fs::create_dir_all(parent);
    }
    let tmp = path.with_extension("json.tmp");
    if let Ok(raw) = serde_json::to_string(val) {
        if fs::write(&tmp, raw).is_ok() {
            if fs::rename(&tmp, path).is_err() {
                let _ = fs::copy(&tmp, path);
                let _ = fs::remove_file(&tmp);
            }
        }
    }
}

pub async fn sync_required_mods(
    api: &ApiClient,
    game_dir: &Path,
    manifest: &serde_json::Value,
    console: &DevConsole,
    p2p_seeder: &crate::p2p::P2pSeeder,
    p2p_enabled: bool,
) -> Result<Vec<String>, String> {
    let mut updated = Vec::new();
    let mods_dir = game_dir.join("mods");
    fs::create_dir_all(&mods_dir).map_err(|e| e.to_string())?;
    for (key, expected_mod_id) in [("mod", "copimine_rift"), ("voicechat", "voicechat")] {
        if let Some(item) = manifest.get(key) {
            let file = item.get("file").and_then(|x| x.as_str()).unwrap_or("");
            let url = item.get("url").and_then(|x| x.as_str()).unwrap_or("");
            let sha256 = item.get("sha256").and_then(|x| x.as_str()).unwrap_or("");
            let ver = item.get("version").and_then(|x| x.as_str()).unwrap_or("");
            let total_bytes = item.get("bytes").and_then(|x| x.as_u64()).unwrap_or(0);
            let block_size = item.get("blockSize").and_then(|x| x.as_u64()).unwrap_or(2 * 1024 * 1024);
            let blocks: Vec<String> = item
                .get("blocks")
                .and_then(|x| x.as_array())
                .map(|arr| arr.iter().filter_map(|v| v.as_str().map(|s| s.to_string())).collect())
                .unwrap_or_default();
            if file.is_empty() || url.is_empty() || ver.is_empty() || total_bytes==0 || !crate::api::is_safe_download_url(url) {
                return Err(format!("Сервер не предоставил корректные данные обязательного файла {}.",key));
            }
            if sha256.len() != 64 || !sha256.bytes().all(|b| b.is_ascii_hexdigit()) {
                return Err(format!("Отсутствует контрольный отпечаток для {}.", file));
            }
            let dest = safe_join_filename(&mods_dir, file)?;
            // Mandatory release integrity is re-read from disk at each Play; a cached mtime is not proof.
            let need_dl = !dest.is_file() || crate::anticheat::sha256_file(&dest).map(|h|!h.eq_ignore_ascii_case(sha256)).unwrap_or(true);
            if need_dl {
                let peers = if p2p_enabled && sha256.len() == 64 {
                    crate::p2p::fetch_peers(api, sha256, p2p_seeder.local_port()).await
                } else {
                    Vec::new()
                };
                if peers.is_empty() {
                    console.info("updater", format!("Загрузка {} ({}) с сервера", file, ver));
                } else {
                    console.info("p2p", format!("Гибридная загрузка {} ({}): сервер + пиры ({})", file, ver, peers.len()));
                }
                let (_sz, _s256, _s1, from_p, from_s) = crate::p2p::download_hybrid_p2p(
                    api,
                    url,
                    &dest,
                    sha256,
                    total_bytes,
                    block_size,
                    &blocks,
                    &peers,
                    |dl, tot, mbps, pct, fp, fs_c| {
                        let label = if fp > 0 {
                            format!("{} (пиры: {} / серв.: {})", file, fp, fs_c)
                        } else {
                            file.to_string()
                        };
                        console.emit_event(
                            "update_progress",
                            serde_json::json!({
                                "active": true,
                                "pct": pct,
                                "speedMbps": mbps,
                                "downloadedMb": (dl as f64 / (1024.0 * 1024.0) * 10.0).round() / 10.0,
                                "totalMb": (tot as f64 / (1024.0 * 1024.0) * 10.0).round() / 10.0,
                                "filename": label,
                                "version": ver
                            }),
                        );
                    },
                )
                .await
                .map_err(|e| {
                    console.error("updater", format!("Ошибка загрузки {}: {}", file, e));
                    e
                })?;
                if from_p > 0 || from_s > 1 {
                    console.info("p2p", format!("{} готов: блоков с пиров={}, с сервера={}.", file, from_p, from_s));
                }
                console.emit_event("update_progress", serde_json::json!({ "active": false }));
                updated.push(file.to_string());
            }

            if !crate::anticheat::sha256_file(&dest).map(|h|h.eq_ignore_ascii_case(sha256)).unwrap_or(false)
                || fs::metadata(&dest).map(|m|m.len()).unwrap_or(0)!=total_bytes
                || read_fabric_mod_id(&dest).as_deref()!=Some(expected_mod_id) {
                return Err(format!("Проверка обязательного мода {} не пройдена.",file));
            }
            // Register verified local release JAR for P2P seeding (blocks paused while game runs!)
            if !sha256.is_empty() && dest.is_file() {
                let sz = fs::metadata(&dest).map(|m| m.len()).unwrap_or(total_bytes);
                p2p_seeder.register_verified_file(sha256, dest.clone(), sz, block_size);
            }

            // Strictly remove superseded JARs sharing the exact same fabric.mod.json "id" (never touches other mods!)
            // Skip opening every JAR as a ZIP on warm launches when mods/ fingerprint matches last clean sweep.
            let clean_cache_path = crate::config::app_data_dir().join("mods_clean_cache.json");
            let current_fp = mods_dir_fingerprint(&mods_dir);
            let dir_scope = crate::anticheat::normalize_path_for_match(&game_dir.to_string_lossy());
            let clean_key = format!("{}|{}|{}", dir_scope, key, file);
            let mut clean_map = read_json_map(&clean_cache_path);
            let already_swept = !need_dl
                && !current_fp.is_empty()
                && clean_map.get(&clean_key).and_then(|v| v.as_str()) == Some(current_fp.as_str());
            if !already_swept {
                if let Ok(entries) = fs::read_dir(&mods_dir) {
                    for ent in entries.flatten() {
                        let p = ent.path();
                        if !p.is_file() {
                            continue;
                        }
                        let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
                        if !fname.to_ascii_lowercase().ends_with(".jar") || fname == file {
                            continue;
                        }
                        if read_fabric_mod_id(&p).as_deref() == Some(expected_mod_id) {
                            fs::remove_file(&p).map_err(|_|format!("Не удалось удалить старую версию обязательного мода {}.",fname))?;
                            console.info("updater", format!("Удалена старая версия мода: {}", fname));
                        }
                    }
                }
                let post_fp = mods_dir_fingerprint(&mods_dir);
                clean_map.insert(clean_key, serde_json::Value::String(post_fp));
                write_json_value(&clean_cache_path, &serde_json::Value::Object(clean_map));
            }
        } else { return Err(format!("Обязательный мод {} отсутствует в манифесте.",key)); }
    }
    Ok(updated)
}

#[derive(Clone)]
pub struct GameRunner {
    running: Arc<Mutex<bool>>,
    child: Arc<Mutex<Option<Child>>>,
}

impl GameRunner {
    pub fn new() -> Self {
        Self {
            running: Arc::new(Mutex::new(false)),
            child: Arc::new(Mutex::new(None)),
        }
    }

    pub fn is_running(&self) -> bool {
        *self.running.lock().unwrap()
    }

    pub fn terminate(&self) {
        if let Some(mut c) = self.child.lock().unwrap().take() {
            let _ = c.kill();
            let _ = c.wait();
        }
    }

    pub async fn launch(
        &self,
        api: ApiClient,
        console: DevConsole,
        config: Arc<ConfigStore>,
        p2p_seeder: crate::p2p::P2pSeeder,
        settings: LauncherSettings,
        manifest: serde_json::Value,
        profile: serde_json::Value,
        on_hide_to_tray: impl Fn() + Send + 'static,
        on_restore_from_tray: impl Fn() + Send + Sync + 'static,
        on_tray_status: impl Fn(&str) + Send + Sync + 'static,
    ) -> Result<(), String> {
        {
            let mut flag = self.running.lock().unwrap();
            if *flag {
                return Err("Игра уже запущена.".into());
            }
            *flag = true;
        }

        let on_restore_arc = Arc::new(on_restore_from_tray);
        let on_tray_status_arc = Arc::new(on_tray_status);
        let res = self
            .launch_inner(
                &api,
                &console,
                &config,
                &p2p_seeder,
                &settings,
                &manifest,
                &profile,
                on_hide_to_tray,
                on_restore_arc,
                on_tray_status_arc.clone(),
            )
            .await;

        on_tray_status_arc("CopiMine Launcher — Античит готов");
        p2p_seeder.set_paused_for_game(false);
        *self.child.lock().unwrap() = None;
        *self.running.lock().unwrap() = false;
        res
    }

    #[allow(clippy::too_many_arguments)]
    async fn launch_inner(
        &self,
        api: &ApiClient,
        console: &DevConsole,
        config: &Arc<ConfigStore>,
        p2p_seeder: &crate::p2p::P2pSeeder,
        settings: &LauncherSettings,
        manifest: &serde_json::Value,
        profile: &serde_json::Value,
        on_hide_to_tray: impl Fn() + Send + 'static,
        on_restore_from_tray: Arc<dyn Fn() + Send + Sync + 'static>,
        on_tray_status: Arc<dyn Fn(&str) + Send + Sync + 'static>,
    ) -> Result<(), String> {
        let prep_started = Instant::now();
        let gdir = crate::game_move::resolve_normalized(&PathBuf::from(&settings.game_dir));
        fs::create_dir_all(gdir.join("mods"))
            .map_err(|e| format!("Папка игры недоступна ({}): {}", gdir.display(), e))?;
        crate::game_move::probe_dir_writable(&gdir)?;
        fs::create_dir_all(gdir.join("shaderpacks")).ok();
        fs::create_dir_all(gdir.join("resourcepacks")).ok();

        let (mc_version, fabric_loader) = manifest_versions(manifest);

        // 1. Sync required CopiMine mod + voicechat FIRST (hybrid P2P + server WebSeed!)
        console.emit_event("game_state",serde_json::json!({"state":"checking","sub":format!("Проверка обязательных модов ({})…",mc_version)}));
        // Mandatory gameplay and voice modules cannot be disabled by the optional update setting.
        sync_required_mods(api,&gdir,manifest,console,p2p_seeder,settings.p2p_enabled).await?;
        // 1.5 Ensure required Fabric libraries exist for user-installed mods (skip Modrinth API if mods/ unchanged!)
        let mods_fp = mods_dir_fingerprint(&gdir.join("mods"));
        let deps_cache_path = config.data_dir().join("deps_cache.json");
        let gdir_scope = crate::anticheat::normalize_path_for_match(&gdir.to_string_lossy());
        let deps_map = read_json_map(&deps_cache_path);
        let deps_cache_ok = deps_map.get("schema").and_then(|v| v.as_u64()) == Some(2)
            && !mods_fp.is_empty()
            && deps_map.get("modsFp").and_then(|v| v.as_str()) == Some(mods_fp.as_str())
            && deps_map.get("gameDir").and_then(|v| v.as_str()) == Some(gdir_scope.as_str());
        if !deps_cache_ok {
            console.emit_event(
                "game_state",
                serde_json::json!({ "state": "checking", "sub": "Проверка библиотек модов…" }),
            );
            match crate::modrinth::ensure_missing_dependencies(api, &gdir, console).await {
                Ok(installed) => {
                    if !installed.is_empty() {
                        console.info("library", format!("Доустановлены библиотеки: {}", installed.join(", ")));
                    }
                    let new_fp = mods_dir_fingerprint(&gdir.join("mods"));
                    write_json_value(&deps_cache_path, &serde_json::json!({ "schema": 2, "modsFp": new_fp, "gameDir": gdir_scope }));
                }
                Err(e) => {
                    console.warn("library", format!("Не удалось проверить библиотеки: {}", e));
                }
            }
        }
        // Pause P2P seeding right before launching Minecraft so uplink ping stays pristine!
        p2p_seeder.set_paused_for_game(true);

        console.emit_event(
            "game_state",
            serde_json::json!({ "state": "checking", "sub": "Проверка файлов и античит…" }),
        );

        let username = profile
            .get("mcName")
            .or_else(|| profile.get("login"))
            .and_then(|x| x.as_str())
            .unwrap_or("Player");
        let mc_uuid = profile
            .get("mcUuid")
            .and_then(|x| x.as_str())
            .unwrap_or("00000000-0000-0000-0000-000000000000");

        // 2-4. Run pre-launch anticheat scan, Java lookup, server/lang prep, and classpath resolution in parallel!
        let gdir_ac = gdir.clone();
        let man_ac = manifest.clone();
        let con_ac = console.clone();
        let scan_fut = tokio::task::spawn_blocking(move || {
            let lease = crate::anticheat::ModLease::acquire(&gdir_ac.join("mods"))
                .map_err(|e| format!("Не удалось защитить файлы модов. Закройте редакторы и проверьте папку mods. {}", e))?;
            let mut scan = scan_prelaunch(&gdir_ac, &man_ac, &con_ac);
            let ext_tools = crate::anticheat::scan_external_cheat_tools();
            if !ext_tools.is_empty() {
                for v in &ext_tools {
                    con_ac.anticheat(format!("НАРУШЕНИЕ [{}]: {}", v.severity, v.message));
                }
                scan.violations.extend(ext_tools);
                scan.ok = false;
            }
            Ok::<_, String>((lease, scan))
        });

        let account_id = profile.get("userId").and_then(|v|v.as_str()).unwrap_or_default().to_string();
        let security_mod_version = manifest.get("mod").and_then(|m|m.get("version")).and_then(|v|v.as_str()).unwrap_or_default().to_string();
        crate::security_report::flush(api, &account_id).await;

        let server_addr = manifest
            .get("serverAddress")
            .and_then(|x| x.as_str())
            .unwrap_or(crate::servers_dat::DEFAULT_SERVER_ADDR)
            .to_string();
        let gdir_srv = gdir.clone();
        let srv_addr_bg = server_addr.clone();
        let need_lang = !settings.default_lang_applied;
        let need_gui_scale = !settings.default_gui_scale_applied;
        let prep_meta_fut = tokio::task::spawn_blocking(move || {
            let srv_res = crate::servers_dat::ensure_official_server(&gdir_srv, &srv_addr_bg);
            let lang_res = if need_lang {
                Some(ensure_default_russian_lang(&gdir_srv))
            } else {
                None
            };
            let gui_res = if need_gui_scale {
                Some(ensure_default_gui_scale(&gdir_srv))
            } else {
                None
            };
            (srv_res, lang_res, gui_res)
        });

        let (scan_join, meta_join) = tokio::join!(scan_fut, prep_meta_fut);
        let (lease, mut scan) = scan_join.map_err(|e| format!("Сбой проверки античита: {}", e))??;
        if scan.ok {
            // Layer 1 + Layer 2: Verify every third-party JAR under active ModLease lock against
            // CopiMine manifest SHA-256 or Modrinth official SHA-512 + deep bytecode capability scan!
            let origin_violations = crate::anticheat::verify_mod_origins_modrinth(api, &gdir, manifest, console).await;
            if !origin_violations.is_empty() {
                scan.violations.extend(origin_violations);
                scan.ok = false;
            }
        }
        if !scan.ok {
            let details = scan
                .violations
                .iter()
                .map(|v| v.message.as_str())
                .collect::<Vec<_>>()
                .join("; ");
            let msg = format!(
                "Вход запрещён античитом: обнаружены запрещённые моды или читы ({}). Удалите их из папки игры и перезапустите игру.",
                details
            );
            console.emit_event(
                "anticheat_alert",
                serde_json::json!({ "title": "Запуск остановлен античитом", "message": msg }),
            );
            console.emit_event("game_state", serde_json::json!({ "state": "error", "sub": msg }));
            if !crate::security_report::record(api, &account_id, &security_mod_version, false, &scan.violations).await {
                console.warn("anticheat", "Отчёт будет повторно отправлен при следующем входе в этот аккаунт.");
            }
            return Err(msg);
        }

        // A clean install resolves the official game Java major before downloading game files.
        // Missing, stale or damaged managed runtimes are repaired in the same Play operation.
        let (mojang_meta, _) = resolve_version_jsons(api, &gdir, &mc_version, &fabric_loader, console).await?;
        let major = crate::java_runtime::required_major(&mojang_meta)?;
        let java_exe = crate::java_runtime::ensure_managed_java(api, &gdir, major, console).await?;
        console.info("mc", format!("Используем Java {}",major));
        let (cp, asset_idx, main_class) = resolve_launch_classpath_fast(api, &gdir, &mc_version, &fabric_loader, console).await?;

        if let Ok((srv_res, lang_opt, gui_opt)) = meta_join {
            match srv_res {
                Ok(true) => console.info("mc", format!("Сервер {} добавлен в «Сетевая игра» с иконкой CopiMine.", server_addr)),
                Ok(false) => {}
                Err(e) => console.warn("mc", format!("Не удалось обновить servers.dat: {}", e)),
            }
            if let Some(lang_res) = lang_opt {
                match lang_res {
                    Ok(true) => {
                        console.info("mc", "Язык Minecraft по умолчанию установлен: Русский (ru_ru).");
                        config.update(&serde_json::json!({ "defaultLangApplied": true }));
                    }
                    Ok(false) => {
                        config.update(&serde_json::json!({ "defaultLangApplied": true }));
                    }
                    Err(e) => console.warn("mc", format!("Не удалось обновить язык в options.txt: {}", e)),
                }
            }
            if let Some(gui_res) = gui_opt {
                match gui_res {
                    Ok(true) => {
                        console.info("mc", "Масштаб интерфейса Minecraft по умолчанию установлен: 2.");
                        config.update(&serde_json::json!({ "defaultGuiScaleApplied": true }));
                    }
                    Ok(false) => {
                        config.update(&serde_json::json!({ "defaultGuiScaleApplied": true }));
                    }
                    Err(e) => console.warn("mc", format!("Не удалось обновить guiScale в options.txt: {}", e)),
                }
            }
        }

        let (width, height) = settings.parse_resolution();
        let natives_dir = gdir.join("natives").join(&mc_version);
        let natives_java = natives_dir.join("java");
        let natives_jna = natives_dir.join("jna");
        let natives_lwjgl = natives_dir.join("lwjgl");
        let natives_netty = natives_dir.join("netty");
        for d in [&natives_dir, &natives_java, &natives_jna, &natives_lwjgl, &natives_netty] {
            fs::create_dir_all(d).ok();
        }

        let mut jvm_args = settings.build_jvm_args(&natives_java);
        jvm_args.extend([
            "-XX:StackShadowPages=32".to_string(),
            "--enable-native-access=ALL-UNNAMED".to_string(),
            "--add-exports".to_string(),
            "java.base/jdk.internal.misc=ALL-UNNAMED".to_string(),
            format!("-Djna.tmpdir={}", natives_jna.display()),
            format!("-Dorg.lwjgl.system.SharedLibraryExtractPath={}", natives_lwjgl.display()),
            format!("-Dio.netty.native.workdir={}", natives_netty.display()),
        ]);
        let bad_jvm = validate_jvm_args(&jvm_args);
        if !bad_jvm.is_empty() {
            let msg = bad_jvm[0].message.clone();
            console.error("anticheat", msg.clone());
            return Err(msg);
        }
        console.info("mc", format!("Память Java: {} {} (из настройки {} ГБ)", jvm_args[0], jvm_args[1], settings.ram_gb));

        let mut cmd = Command::new(&java_exe);
        cmd.current_dir(&gdir)
            .args(&jvm_args)
            .arg("-XX:+DisableAttachMechanism")
            .arg("-XX:-EnableDynamicAgentLoading")
            .arg("-cp")
            .arg(&cp)
            .arg(main_class)
            .arg("--username")
            .arg(username)
            .arg("--version")
            .arg(format!("{}-fabric-{}", mc_version, fabric_loader))
            .arg("--gameDir")
            .arg(&gdir)
            .arg("--assetsDir")
            .arg(gdir.join("assets"))
            .arg("--assetIndex")
            .arg(asset_idx)
            .arg("--uuid")
            .arg(mc_uuid)
            .arg("--accessToken")
            .arg("0")
            .arg("--userType")
            .arg("legacy")
            .arg("--width")
            .arg(width.to_string())
            .arg("--height")
            .arg(height.to_string());
        if settings.fullscreen {
            cmd.arg("--fullscreen");
        }
        for var in DANGEROUS_ENV_VARS {
            cmd.env_remove(var);
        }
        let fresh=api.get_manifest().await;
        if fresh["ok"].as_bool()!=Some(true)||fresh["launcher"]["version"].as_str()!=Some(APP_VERSION)||fresh["mod"]["sha256"]!=manifest["mod"]["sha256"]||fresh["voicechat"]["sha256"]!=manifest["voicechat"]["sha256"]{
            return Err("Сборка изменилась во время подготовки. Нажмите «Играть» ещё раз, чтобы обновиться.".into());
        }
        let launch_access=crate::launch_access::issue(api,&fresh,username).await?;
        let broker=crate::launch_access::ProofBroker::start(api.clone(),fresh,username.to_string(),account_id.clone(),launch_access).await?;
        cmd.env_remove("COPIMINE_PLAY");
        cmd.env("COPIMINE_PLAY_BROKER_PORT",broker.port.to_string());
        cmd.env("COPIMINE_PLAY_BROKER_CAP",&broker.capability);
        cmd.env("COPIMINE_PLAY_SERVER",&server_addr);
        cmd.env("COPIMINE_LAUNCHER_VERSION",APP_VERSION);
        cmd.stdout(Stdio::piped()).stderr(Stdio::piped());
        #[cfg(windows)]
        cmd.creation_flags(0x08000000); // CREATE_NO_WINDOW

        console.emit_event(
            "game_state",
            serde_json::json!({ "state": "launching", "sub": format!("Запуск Minecraft {}…", mc_version) }),
        );
        console.info("mc", format!("Запуск Minecraft {} (Fabric {}) для {}...", mc_version, fabric_loader, username));
        let mod_ver_str = manifest
            .get("mod")
            .and_then(|m| m.get("version"))
            .and_then(|x| x.as_str())
            .unwrap_or("")
            .to_string();
        if settings.send_launcher_presence {
            let api_t = api.clone();
            let con_t = console.clone();
            let mv_t = mod_ver_str.clone();
            let mc_t = mc_version.clone();
            let fl_t = fabric_loader.clone();
            let un_t = username.to_string();
            let ram_t = settings.ram_gb;
            tokio::spawn(async move {
                if let Some(res) = api_t
                    .post_telemetry(
                        "launch_start",
                        serde_json::json!({
                            "modVersion": mv_t,
                            "osInfo": crate::crash::os_info_string(),
                            "details": {
                                "mcVersion": mc_t,
                                "fabricLoader": fl_t,
                                "mcName": un_t,
                                "ramGb": ram_t
                            }
                        }),
                    )
                    .await
                {
                    if let Some(rew) = res.get("launcherRewardPromo") {
                        let code = rew.get("code").and_then(|x| x.as_str()).unwrap_or("");
                        if !code.is_empty() {
                            con_t.info("promo", format!("Выдан личный промокод на 100 CM: {} (ввод в корзине на copimine.ru)", code));
                            con_t.emit_event(
                                "promo_reward",
                                serde_json::json!({ "code": code, "rewardCm": 100 }),
                            );
                        }
                    }
                }
            });
        }

        console.info("mc", format!("Подготовка заняла {:.2}с.", prep_started.elapsed().as_secs_f64()));
        // Zero-CPU OS event-driven anticheat watcher running while game is active
        let ac_stopped = Arc::new(std::sync::atomic::AtomicBool::new(false));
        let ac_stopped_watch = ac_stopped.clone();
        let c_watch = console.clone();
        let api_watch = api.clone();
        let runner_watch = self.clone();
        let restore_watch = on_restore_from_tray.clone();
        let tray_watch = on_tray_status.clone();
        let account_watch = account_id.clone();
        let mod_watch = security_mod_version.clone();
        let rt_watch = tokio::runtime::Handle::current();
        let watcher = EventWatcherHandle::start(gdir.clone(), console.clone(), move |v| {
            if ac_stopped_watch.swap(true, std::sync::atomic::Ordering::SeqCst) {
                return;
            }
            tray_watch("CopiMine Античит — обнаружено нарушение!");
            let base_msg = v.message.clone();
            let a = api_watch.clone();
            let c_async = c_watch.clone();
            let account = account_watch.clone();
            let mv = mod_watch.clone();
            let r_async = runner_watch.clone();
            let rest_async = restore_watch.clone();
            rt_watch.spawn(async move {
                let severe = crate::anticheat::is_severe_live_ban_violation(&v);
                let enf = if severe {
                    let (_, res) = crate::security_report::record_and_enforce(&a, &account, &mv, true, &[v.clone()]).await;
                    res
                } else {
                    let _ = crate::security_report::record(&a, &account, &mv, true, &[v.clone()]).await;
                    None
                };
                let (title, msg, appeal_code, appeal_url, action) = match enf {
                    Some(ref res) if res.action == "banned" && !res.appeal_code.is_empty() => {
                        let _ = crate::security_report::save_local_appeal_bundle(&res.appeal_code, &mv, &[v]);
                        let url = format!("https://copimine.ru/#appeal?code={}", res.appeal_code);
                        let detail = if res.reason.trim().is_empty() { base_msg.clone() } else { format!("{} ({})", base_msg, res.reason.trim()) };
                        (
                            "Аккаунт заблокирован античитом".to_string(),
                            format!("{} · Код апелляции: {}", detail, res.appeal_code),
                            res.appeal_code.clone(),
                            url,
                            res.action.clone(),
                        )
                    }
                    Some(ref res) if res.action == "supreme_kick" => (
                        "Сработал античит (высший админ)".to_string(),
                        format!(
                            "{}{} · Сессия остановлена без бана (защита высшего администратора).",
                            base_msg,
                            if res.reason.trim().is_empty() { String::new() } else { format!(" ({})", res.reason.trim()) }
                        ),
                        String::new(),
                        String::new(),
                        res.action.clone(),
                    ),
                    _ => (
                        "Игра остановлена античитом".to_string(),
                        base_msg,
                        String::new(),
                        String::new(),
                        "stopped".to_string(),
                    ),
                };
                c_async.emit_event(
                    "anticheat_alert",
                    serde_json::json!({
                        "title": title,
                        "message": msg,
                        "appealCode": appeal_code,
                        "appealUrl": appeal_url,
                        "action": action,
                    }),
                );
                c_async.emit_event(
                    "game_state",
                    serde_json::json!({ "state": "error", "sub": msg }),
                );
                let (_, fresh_bans) = a.fetch_profile_and_bans().await;
                c_async.emit_event("bans_updated", fresh_bans);
                r_async.terminate();
                rest_async();
            });
        })
        .map_err(|e| format!("Не удалось включить наблюдение античита: {}", e))?;

        if !watcher.healthy() || !lease.unchanged(&gdir.join("mods")) {
            watcher.stop();
            return Err("Список модов изменился во время проверки. Повторите запуск.".into());
        }
        let mut child = cmd
            .spawn()
            .map_err(|e| format!("Не удалось запустить Java: {}", e))?;
        let stdout = child.stdout.take();
        let stderr = child.stderr.take();
        let pid = child.id();
        *self.child.lock().unwrap() = Some(child);

        on_tray_status(&format!("CopiMine Античит — защита в реальном времени (PID {})", pid));
        console.emit_event(
            "game_state",
            serde_json::json!({ "state": "running", "pid": pid, "sub": "В игре (живая защита в трее)" }),
        );
        on_hide_to_tray();

        // Log pumps -> separate Dev Console window + CopiMine mod error detector (consent-gated!)
        let mod_err_count = Arc::new(std::sync::atomic::AtomicUsize::new(0));
        // Capture Tokio runtime handle on the async task before entering raw OS thread
        let rt_handle = tokio::runtime::Handle::current();
        if let Some(out) = stdout {
            let c = console.clone();
            let api_m = api.clone();
            let cfg_m = config.clone();
            let mv_m = mod_ver_str.clone();
            let jv_m = java_exe.display().to_string();
            let un_m = username.to_string();
            let cnt_m = mod_err_count.clone();
            let rt_m = rt_handle.clone();
            thread::Builder::new()
                .name("cm-mc-stdout".into())
                .spawn(move || {
                    for line in BufReader::new(out).lines().flatten() {
                        if line.trim().is_empty() {
                            continue;
                        }
                        c.game(line.clone());
                        let low = line.to_ascii_lowercase();
                        let looks_mod_err = (low.contains("error") || low.contains("exception") || low.contains("caused by:"))
                            && (low.contains("copimine") || low.contains("ru.copimine"));
                        if looks_mod_err && cnt_m.fetch_add(1, std::sync::atomic::Ordering::Relaxed) < 3 {
                            let rep = crate::crash::build_crash_report(
                                "mod_error",
                                &line,
                                None,
                                &mv_m,
                                &jv_m,
                                &un_m,
                                &c.format_tail(90),
                            );
                            let a = api_m.clone();
                            let cc = c.clone();
                            let cg = cfg_m.clone();
                            rt_m.spawn(async move {
                                let _ = crate::crash::handle_crash_with_consent(&a, &cc, &cg, rep).await;
                            });
                        }
                    }
                })
                .ok();
        }
        if let Some(err) = stderr {
            let c = console.clone();
            thread::Builder::new()
                .name("cm-mc-stderr".into())
                .spawn(move || {
                    for line in BufReader::new(err).lines().flatten() {
                        if !line.trim().is_empty() {
                            c.warn("mc-stderr", line);
                        }
                    }
                })
                .ok();
        }

        // Wait loop + lightweight 45s heartbeat (uses exact server event name "heartbeat"!)
        let started = Instant::now();
        let started_epoch_s = crate::crash::now_s();
        let mut last_hb = Instant::now();
        let mut last_inventory = Instant::now();
        let mut last_core_hash = Instant::now();
        let exit_code = loop {
            tokio::time::sleep(Duration::from_millis(500)).await;
            if ac_stopped.load(std::sync::atomic::Ordering::SeqCst) {
                self.terminate();
                break -2;
            }
            if last_inventory.elapsed() >= Duration::from_secs(2) {
                last_inventory = Instant::now();
                if !watcher.healthy() || !lease.unchanged(&gdir.join("mods")) {
                    // Local integrity failure, never an accusation or ban.
                    ac_stopped.store(true, std::sync::atomic::Ordering::SeqCst);
                    on_tray_status("CopiMine Античит — проверка файлов");
                    let message = "Изменился набор модов или прервалась проверка файлов. Перезапустите игру.";
                    console.error("anticheat", message.to_string());
                    console.emit_event("anticheat_alert", serde_json::json!({"title":"Проверка файлов","message":message}));
                    self.terminate();
                    break -2;
                }
                let mut rt_violations = crate::anticheat::scan_external_cheat_tools();
                rt_violations.extend(crate::anticheat::scan_process_injected_dlls(pid, &gdir, &java_exe));
                rt_violations.extend(crate::anticheat::scan_process_debugger_and_overlays(pid));
                rt_violations.extend(crate::anticheat::scan_jvm_attach_artifacts(pid, &gdir));
                if last_core_hash.elapsed() >= Duration::from_secs(30) {
                    last_core_hash = Instant::now();
                    let gd_c = gdir.clone();
                    let mf_c = manifest.clone();
                    if let Ok(core_v) = tokio::task::spawn_blocking(move || {
                        crate::anticheat::verify_runtime_core_integrity(&gd_c, &mf_c)
                    })
                    .await
                    {
                        rt_violations.extend(core_v);
                    }
                }
                if !rt_violations.is_empty() {
                    ac_stopped.store(true, std::sync::atomic::Ordering::SeqCst);
                    on_tray_status("CopiMine Античит — обнаружено нарушение!");
                    let details = rt_violations
                        .iter()
                        .map(|v| v.message.as_str())
                        .collect::<Vec<_>>()
                        .join("; ");
                    let base_msg = format!("Игра остановлена античитом: {}", details);
                    console.anticheat(format!("RUNTIME: {}", base_msg));
                    let has_severe = rt_violations
                        .iter()
                        .any(crate::anticheat::is_severe_live_ban_violation);
                    let enf = if has_severe {
                        let (_, res) = crate::security_report::record_and_enforce(
                            api,
                            &account_id,
                            &security_mod_version,
                            true,
                            &rt_violations,
                        )
                        .await;
                        res
                    } else {
                        let _ = crate::security_report::record(
                            api,
                            &account_id,
                            &security_mod_version,
                            true,
                            &rt_violations,
                        )
                        .await;
                        None
                    };
                    let (title, message, appeal_code, appeal_url, action) = match enf {
                        Some(ref res) if res.action == "banned" && !res.appeal_code.is_empty() => {
                            let _ = crate::security_report::save_local_appeal_bundle(
                                &res.appeal_code,
                                &security_mod_version,
                                &rt_violations,
                            );
                            let url = format!("https://copimine.ru/#appeal?code={}", res.appeal_code);
                            let detail = if res.reason.trim().is_empty() {
                                base_msg.clone()
                            } else {
                                format!("{} ({})", base_msg, res.reason.trim())
                            };
                            (
                                "Аккаунт заблокирован античитом".to_string(),
                                format!("{} · Код апелляции: {}", detail, res.appeal_code),
                                res.appeal_code.clone(),
                                url,
                                res.action.clone(),
                            )
                        }
                        Some(ref res) if res.action == "supreme_kick" => (
                            "Сработал античит (высший админ)".to_string(),
                            format!(
                                "{}{} · Сессия остановлена без бана (защита высшего администратора).",
                                base_msg,
                                if res.reason.trim().is_empty() {
                                    String::new()
                                } else {
                                    format!(" ({})", res.reason.trim())
                                }
                            ),
                            String::new(),
                            String::new(),
                            res.action.clone(),
                        ),
                        _ => (
                            "Игра остановлена античитом".to_string(),
                            base_msg,
                            String::new(),
                            String::new(),
                            "stopped".to_string(),
                        ),
                    };
                    console.emit_event(
                        "anticheat_alert",
                        serde_json::json!({
                            "title": title,
                            "message": message,
                            "appealCode": appeal_code,
                            "appealUrl": appeal_url,
                            "action": action,
                        }),
                    );
                    console.emit_event("game_state", serde_json::json!({"state":"error","sub":message}));
                    let (_, fresh_bans) = api.fetch_profile_and_bans().await;
                    console.emit_event("bans_updated", fresh_bans);
                    self.terminate();
                    break -2;
                }
            }
            if settings.send_launcher_presence && last_hb.elapsed() >= Duration::from_secs(45) {
                last_hb = Instant::now();
                api.post_telemetry(
                    "heartbeat",
                    serde_json::json!({
                        "modVersion": mod_ver_str,
                        "osInfo": crate::crash::os_info_string(),
                        "details": { "mcVersion": mc_version, "inGame": true }
                    }),
                )
                .await;
            }
            let status_opt = {
                let mut guard = self.child.lock().unwrap();
                match guard.as_mut() {
                    Some(c) => match c.try_wait() {
                        Ok(Some(st)) => Some(st.code().unwrap_or(0)),
                        Ok(None) => None,
                        Err(_) => Some(-1),
                    },
                    None => Some(0),
                }
            };
            if let Some(code) = status_opt {
                break code;
            }
        };

        watcher.stop();
        drop(lease);
        let secs = started.elapsed().as_secs_f64();
        console.info("mc26.4", format!("Игра завершилась с кодом {} ({:.1}с).", exit_code, secs));
        if settings.send_launcher_presence {
            api.post_telemetry(
                "launch_exit",
                serde_json::json!({
                    "modVersion": mod_ver_str,
                    "details": { "exitCode": exit_code, "durationSec": secs.round() }
                }),
            )
            .await;
        }

        // Transparent consent-gated crash report handling (ZERO silent upload before consent!)
        // Skip crash modal when anti-cheat intentionally terminated the session (`ac_stopped`).
        let was_ac_stopped = ac_stopped.load(std::sync::atomic::Ordering::SeqCst);
        let mc_crash = if was_ac_stopped {
            None
        } else {
            crate::crash::read_latest_mc_crash_report(&gdir, started_epoch_s)
        };
        let crash_summary_opt = if !was_ac_stopped && (exit_code != 0 || mc_crash.is_some()) {
            let summary = if let Some((ref name, _)) = mc_crash {
                format!("Краш Minecraft ({}, код {})", name, exit_code)
            } else {
                format!("Аварийный выход Minecraft (код {})", exit_code)
            };
            let mut combined = console.format_tail(180);
            if let Some((name, body)) = mc_crash {
                combined.push_str(&format!("\n\n=== {} ===\n{}", name, body));
            }
            let rep = crate::crash::build_crash_report(
                "game_crash",
                &summary,
                Some(exit_code),
                &mod_ver_str,
                &java_exe.display().to_string(),
                username,
                &combined,
            );
            let _ = crate::crash::handle_crash_with_consent(api, console, config, rep).await;
            Some(summary)
        } else {
            None
        };

        on_restore_from_tray();
        if let Some(summary) = crash_summary_opt {
            return Err(summary);
        }
        console.emit_event("game_state", serde_json::json!({ "state": "idle", "exitCode": exit_code }));
        Ok(())
    }
}

fn is_safe_id(s: &str) -> bool {
    !s.is_empty()
        && s.len() <= 64
        && !s.contains("..")
        && s.bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b'+' | b'-'))
}

fn is_non_empty_file(path: &Path) -> bool {
    fs::metadata(path).map(|m| m.is_file() && m.len() > 0).unwrap_or(false)
}

fn is_hex_sha1(s: &str) -> bool {
    s.len() == 40 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

fn safe_join_filename(base: &Path, name: &str) -> Result<PathBuf, String> {
    if name.is_empty()
        || name.contains('/')
        || name.contains('\\')
        || name.contains(':')
        || name.contains('\0')
    {
        return Err(format!("Недопустимое имя файла: {}", name));
    }
    let mut comps = Path::new(name).components();
    match (comps.next(), comps.next()) {
        (Some(std::path::Component::Normal(c)), None) => Ok(base.join(c)),
        _ => Err(format!("Недопустимое имя файла: {}", name)),
    }
}

fn safe_join_relpath(base: &Path, rel: &str) -> Result<PathBuf, String> {
    if rel.is_empty() || rel.contains('\\') || rel.contains(':') || rel.contains('\0') {
        return Err(format!("Недопустимый путь: {}", rel));
    }
    let mut out = base.to_path_buf();
    let mut count = 0usize;
    for comp in Path::new(rel).components() {
        match comp {
            std::path::Component::Normal(c) => {
                out.push(c);
                count += 1;
            }
            _ => return Err(format!("Недопустимый сегмент пути: {}", rel)),
        }
    }
    if count == 0 {
        return Err(format!("Пустой путь: {}", rel));
    }
    Ok(out)
}

fn maven_to_path(coord: &str) -> String {
    let base = coord.split('@').next().unwrap_or(coord);
    let ext = coord.split('@').nth(1).unwrap_or("jar");
    let parts: Vec<&str> = base.split(':').collect();
    if parts.len() < 3 {
        return String::new();
    }
    let grp = parts[0].replace('.', "/");
    let art = parts[1];
    let ver = parts[2];
    let cls = parts.get(3).copied().unwrap_or("");
    let fname = if cls.is_empty() {
        format!("{}-{}.{}", art, ver, ext)
    } else {
        format!("{}-{}-{}.{}", art, ver, cls, ext)
    };
    format!("{}/{}/{}/{}", grp, art, ver, fname)
}

fn sig_token(path: &Path) -> Option<String> {
    let (sz, mt) = file_sig(path)?;
    Some(format!("{}:{}", sz, mt))
}

async fn resolve_launch_classpath_fast(
    api: &ApiClient,
    game_dir: &Path,
    mc_version: &str,
    fabric_loader: &str,
    console: &DevConsole,
) -> Result<(String, String, String), String> {
    if !is_safe_id(mc_version) || !is_safe_id(fabric_loader) {
        return Err("Некорректная версия Minecraft или Fabric.".into());
    }
    let v_json = game_dir
        .join("versions")
        .join(mc_version)
        .join(format!("{}.json", mc_version));
    let f_id = format!("{}-fabric-{}", mc_version, fabric_loader);
    let f_json = game_dir.join("versions").join(&f_id).join(format!("{}.json", f_id));

    let cp_cache_path = crate::config::app_data_dir().join("cp_cache.json");
    let cache_key = format!("{}|{}|{}", game_dir.to_string_lossy(), mc_version, fabric_loader);
    let sep = if cfg!(windows) { ';' } else { ':' };

    if let (Some(v_sig), Some(f_sig)) = (sig_token(&v_json), sig_token(&f_json)) {
        let cmap = read_json_map(&cp_cache_path);
        if let Some(entry) = cmap.get(&cache_key).and_then(|v| v.as_object()) {
            let cached_asset_idx = entry.get("assetIdx").and_then(|x| x.as_str()).unwrap_or("");
            let cached_main = entry.get("mainClass").and_then(|x| x.as_str()).unwrap_or("");
            let cached_cp = entry.get("cp").and_then(|x| x.as_str()).unwrap_or("");
            let marker_path = game_dir
                .join("assets")
                .join(format!(".cm_verified_{}.json", cached_asset_idx));
            if !cached_asset_idx.is_empty()
                && !cached_main.is_empty()
                && !cached_cp.is_empty()
                && entry.get("vSig").and_then(|x| x.as_str()) == Some(v_sig.as_str())
                && entry.get("fSig").and_then(|x| x.as_str()) == Some(f_sig.as_str())
                && sig_token(&marker_path).as_deref() == entry.get("assetSig").and_then(|x| x.as_str())
                && cached_cp.split(sep).all(|p| !p.is_empty() && is_non_empty_file(Path::new(p)))
            {
                return Ok((
                    cached_cp.to_string(),
                    cached_asset_idx.to_string(),
                    cached_main.to_string(),
                ));
            }
        }
    }

    let (mojang_json, fabric_json) = resolve_version_jsons(api, game_dir, mc_version, fabric_loader, console).await?;
    let cp = ensure_game_files(api, game_dir, mc_version, &mojang_json, &fabric_json, console).await?;
    let asset_idx = mojang_json
        .get("assetIndex")
        .and_then(|a| a.get("id"))
        .and_then(|x| x.as_str())
        .unwrap_or("36")
        .to_string();
    let main_class = fabric_json
        .get("mainClass")
        .and_then(|x| x.as_str())
        .unwrap_or("net.fabricmc.loader.impl.launch.knot.KnotClient")
        .to_string();

    let marker_path = game_dir
        .join("assets")
        .join(format!(".cm_verified_{}.json", asset_idx));
    if let (Some(v_sig), Some(f_sig), Some(a_sig)) = (sig_token(&v_json), sig_token(&f_json), sig_token(&marker_path)) {
        let mut cmap = read_json_map(&cp_cache_path);
        cmap.insert(
            cache_key,
            serde_json::json!({
                "vSig": v_sig,
                "fSig": f_sig,
                "assetSig": a_sig,
                "assetIdx": asset_idx,
                "mainClass": main_class,
                "cp": cp,
            }),
        );
        write_json_value(&cp_cache_path, &serde_json::Value::Object(cmap));
    }

    Ok((cp, asset_idx, main_class))
}

async fn resolve_version_jsons(
    api: &ApiClient,
    game_dir: &Path,
    mc_version: &str,
    fabric_loader: &str,
    console: &DevConsole,
) -> Result<(serde_json::Value, serde_json::Value), String> {
    if !is_safe_id(mc_version) || !is_safe_id(fabric_loader) {
        return Err("Некорректная версия Minecraft или Fabric.".into());
    }
    let v_json = game_dir
        .join("versions")
        .join(mc_version)
        .join(format!("{}.json", mc_version));
    let f_id = format!("{}-fabric-{}", mc_version, fabric_loader);
    let f_json = game_dir.join("versions").join(&f_id).join(format!("{}.json", f_id));

    let mojang_val = if v_json.exists() {
        serde_json::from_str(&fs::read_to_string(&v_json).map_err(|e| e.to_string())?)
            .map_err(|e| e.to_string())?
    } else {
        console.info("mc", format!("Загрузка манифеста Mojang {}…", mc_version));
        let manifest: serde_json::Value = api
            .http()
            .get(MOJANG_MANIFEST_URL)
            .send()
            .await
            .map_err(|e| e.to_string())?
            .json()
            .await
            .map_err(|e| e.to_string())?;
        let entry = manifest
            .get("versions")
            .and_then(|v| v.as_array())
            .and_then(|arr| arr.iter().find(|e| e.get("id").and_then(|x| x.as_str()) == Some(mc_version)))
            .ok_or_else(|| format!("Версия {} не найдена в манифесте Mojang.", mc_version))?;
        let url = entry.get("url").and_then(|x| x.as_str()).unwrap_or("");
        let sha1 = entry.get("sha1").and_then(|x| x.as_str()).unwrap_or("");
        api.download_file(url, &v_json, "", sha1, |_, _, _, _| {}).await?;
        serde_json::from_str(&fs::read_to_string(&v_json).map_err(|e| e.to_string())?)
            .map_err(|e| e.to_string())?
    };

    let fabric_val = if f_json.exists() {
        serde_json::from_str(&fs::read_to_string(&f_json).map_err(|e| e.to_string())?)
            .map_err(|e| e.to_string())?
    } else {
        console.info("mc", format!("Загрузка профиля Fabric {}…", fabric_loader));
        let f_url = format!(
            "https://meta.fabricmc.net/v2/versions/loader/{}/{}/profile/json",
            mc_version, fabric_loader
        );
        api.download_file(&f_url, &f_json, "", "", |_, _, _, _| {}).await?;
        serde_json::from_str(&fs::read_to_string(&f_json).map_err(|e| e.to_string())?)
            .map_err(|e| e.to_string())?
    };

    Ok((mojang_val, fabric_val))
}

async fn ensure_game_files(
    api: &ApiClient,
    game_dir: &Path,
    mc_version: &str,
    mojang: &serde_json::Value,
    fabric: &serde_json::Value,
    console: &DevConsole,
) -> Result<String, String> {
    // 1. Client JAR + 2. Libraries + 3. Asset index — prepare & download concurrently!
    let client_jar = game_dir
        .join("versions")
        .join(mc_version)
        .join(format!("{}.jar", mc_version));
    let client_dl = if !is_non_empty_file(&client_jar) {
        let info = mojang.get("downloads").and_then(|d| d.get("client"));
        let url = info.and_then(|i| i.get("url")).and_then(|x| x.as_str()).unwrap_or("").to_string();
        let sha1 = info.and_then(|i| i.get("sha1")).and_then(|x| x.as_str()).unwrap_or("").to_string();
        if !url.is_empty() {
            Some((url, sha1))
        } else {
            None
        }
    } else {
        None
    };

    // Collect libraries (Fabric + Mojang)
    let libs_root = game_dir.join("libraries");
    let mut cp: Vec<String> = Vec::new();
    let mut seen: HashSet<String> = HashSet::new();
    let mut missing_libs: Vec<(String, PathBuf, String)> = Vec::new();

    for lib in fabric.get("libraries").and_then(|x| x.as_array()).into_iter().flatten() {
        let coord = lib.get("name").and_then(|x| x.as_str()).unwrap_or("");
        let rel = maven_to_path(coord);
        if rel.is_empty() {
            continue;
        }
        let dest = safe_join_relpath(&libs_root, &rel)?;
        let base_url = lib.get("url").and_then(|x| x.as_str()).unwrap_or("https://maven.fabricmc.net/");
        if !base_url.starts_with("https://") {
            return Err(format!("Небезопасный Maven-источник: {}", base_url));
        }
        if !is_non_empty_file(&dest) {
            let url = format!("{}/{}", base_url.trim_end_matches('/'), rel);
            missing_libs.push((url, dest.clone(), String::new()));
        }
        seen.insert(lib_dedup_key(coord));
        cp.push(dest.to_string_lossy().to_string());
    }

    for lib in mojang.get("libraries").and_then(|x| x.as_array()).into_iter().flatten() {
        let coord = lib.get("name").and_then(|x| x.as_str()).unwrap_or("");
        if !is_classifier_for_current_arch(coord) {
            continue;
        }
        let key = lib_dedup_key(coord);
        if seen.contains(&key) {
            continue;
        }
        if let Some(rules) = lib.get("rules").and_then(|x| x.as_array()) {
            let mut allow = false;
            for r in rules {
                let os_obj = r.get("os");
                let matches_os = os_obj
                    .and_then(|o| o.get("name"))
                    .and_then(|n| n.as_str())
                    .map(|n| n == if cfg!(windows) { "windows" } else if cfg!(target_os = "macos") { "osx" } else { "linux" })
                    .unwrap_or(true);
                let matches_arch = os_obj
                    .and_then(|o| o.get("arch"))
                    .and_then(|a| a.as_str())
                    .map(|a| match a {
                        "x86" => cfg!(target_arch = "x86"),
                        "x64" | "amd64" | "x86_64" => cfg!(target_arch = "x86_64"),
                        "arm64" | "aarch64" => cfg!(target_arch = "aarch64"),
                        _ => false,
                    })
                    .unwrap_or(true);
                if matches_os && matches_arch {
                    allow = r.get("action").and_then(|x| x.as_str()) == Some("allow");
                }
            }
            if !allow {
                continue;
            }
        }
        if let Some(art) = lib.get("downloads").and_then(|d| d.get("artifact")) {
            let rel = art.get("path").and_then(|x| x.as_str()).unwrap_or("");
            let url = art.get("url").and_then(|x| x.as_str()).unwrap_or("");
            let sha1 = art.get("sha1").and_then(|x| x.as_str()).unwrap_or("");
            if !rel.is_empty() && !url.is_empty() {
                let dest = safe_join_relpath(&libs_root, rel)?;
                if !is_non_empty_file(&dest) {
                    missing_libs.push((url.to_string(), dest.clone(), sha1.to_string()));
                }
                seen.insert(key);
                cp.push(dest.to_string_lossy().to_string());
            }
        }
    }

    let idx_job = if let Some(ai) = mojang.get("assetIndex") {
        let id = ai.get("id").and_then(|x| x.as_str()).unwrap_or("36").to_string();
        if !is_safe_id(&id) {
            return Err("Некорректный идентификатор индекса ресурсов.".into());
        }
        let idx_path = game_dir.join("assets").join("indexes").join(format!("{}.json", id));
        let url = ai.get("url").and_then(|x| x.as_str()).unwrap_or("").to_string();
        let sha1 = ai.get("sha1").and_then(|x| x.as_str()).unwrap_or("").to_string();
        Some((id, idx_path, url, sha1))
    } else {
        None
    };

    let client_fut = async {
        if let Some((url, sha1)) = client_dl {
            console.info("mc", format!("Загрузка client.jar ({})…", mc_version));
            api.download_file(&url, &client_jar, "", &sha1, |dl, tot, mbps, pct| {
                console.emit_event(
                    "update_progress",
                    serde_json::json!({
                        "active": true, "pct": pct, "speedMbps": mbps,
                        "downloadedMb": (dl as f64 / 1048576.0 * 10.0).round() / 10.0,
                        "totalMb": (tot as f64 / 1048576.0 * 10.0).round() / 10.0,
                        "filename": format!("{}.jar", mc_version), "version": mc_version
                    }),
                );
            })
            .await?;
        }
        Ok::<(), String>(())
    };

    let libs_fut = async {
        if !missing_libs.is_empty() {
            use futures_util::stream::{self, StreamExt as _};
            let lib_total = missing_libs.len();
            let lib_done = Arc::new(std::sync::atomic::AtomicUsize::new(0));
            let lib_bytes = Arc::new(std::sync::atomic::AtomicU64::new(0));
            let started = Instant::now();
            console.info("mc", format!("Загрузка библиотек ({}) в 20 потоков…", lib_total));
            let results: Vec<Result<(), String>> = stream::iter(missing_libs.into_iter().map(|(url, dest, sha1)| {
                let api = api.clone();
                let lib_done = lib_done.clone();
                let lib_bytes = lib_bytes.clone();
                let console = console.clone();
                async move {
                    let (sz, _, _) = api.download_file(&url, &dest, "", &sha1, |_, _, _, _| {}).await?;
                    let d = lib_done.fetch_add(1, std::sync::atomic::Ordering::Relaxed) + 1;
                    let b = lib_bytes.fetch_add(sz, std::sync::atomic::Ordering::Relaxed) + sz;
                    if d % 4 == 0 || d == lib_total {
                        let secs = started.elapsed().as_secs_f64().max(0.05);
                        let mbps = (b as f64 / secs) / 1048576.0;
                        console.emit_event(
                            "update_progress",
                            serde_json::json!({
                                "active": true,
                                "pct": (d as f64 * 100.0 / lib_total.max(1) as f64).round(),
                                "speedMbps": (mbps * 10.0).round() / 10.0,
                                "downloadedMb": (b as f64 / 1048576.0 * 10.0).round() / 10.0,
                                "totalMb": 0.0,
                                "filename": format!("Библиотеки ({}/{})", d, lib_total),
                                "version": mc_version
                            }),
                        );
                    }
                    Ok(())
                }
            }))
            .buffer_unordered(20)
            .collect()
            .await;
            for r in results {
                r?;
            }
        }
        Ok::<(), String>(())
    };

    let idx_fut = async {
        if let Some((_, ref idx_path, ref url, ref sha1)) = idx_job {
            if !idx_path.exists() && !url.is_empty() {
                api.download_file(url, idx_path, "", sha1, |_, _, _, _| {}).await?;
            }
        }
        Ok::<(), String>(())
    };

    tokio::try_join!(client_fut, libs_fut, idx_fut)?;

    // 3. Assets index — skip stat-ing 4,000+ objects when this exact asset index already verified!
    if let Some((id, idx_path, _, _)) = idx_job {
        let idx_sig = file_sig(&idx_path);
        let marker = game_dir
            .join("assets")
            .join(format!(".cm_verified_{}.json", id));
        let already_ok = if let Some((sz, mt)) = idx_sig {
            let m = read_json_map(&marker);
            m.get("size").and_then(|x| x.as_u64()) == Some(sz)
                && m.get("mtime").and_then(|x| x.as_str()) == Some(mt.to_string().as_str())
        } else {
            false
        };
        if !already_ok {
            if let Ok(raw) = fs::read_to_string(&idx_path) {
                if let Ok(parsed) = serde_json::from_str::<serde_json::Value>(&raw) {
                    if let Some(objs) = parsed.get("objects").and_then(|x| x.as_object()) {
                        let mut total_expected_bytes: u64 = 0;
                        let missing: Vec<(String, PathBuf, u64)> = objs
                            .values()
                            .filter_map(|m| {
                                let h = m.get("hash").and_then(|x| x.as_str())?;
                                if !is_hex_sha1(h) {
                                    return None;
                                }
                                let h_low = h.to_ascii_lowercase();
                                let sz = m.get("size").and_then(|x| x.as_u64()).unwrap_or(0);
                                let p = game_dir.join("assets").join("objects").join(&h_low[..2]).join(&h_low);
                                if is_non_empty_file(&p) {
                                    None
                                } else {
                                    total_expected_bytes += sz;
                                    Some((h_low, p, sz))
                                }
                            })
                            .collect();
                        let total = missing.len();
                        if total > 0 {
                            use futures_util::stream::{self, StreamExt as _};
                            let done_cnt = Arc::new(std::sync::atomic::AtomicUsize::new(0));
                            let done_bytes = Arc::new(std::sync::atomic::AtomicU64::new(0));
                            let started = Instant::now();
                            console.info("mc", format!("Загрузка ресурсов ({} файлов, {:.1} МБ) в 32 потока…", total, total_expected_bytes as f64 / 1048576.0));
                            let asset_results: Vec<Result<(), String>> = stream::iter(missing.into_iter().map(|(h, p, _sz)| {
                                let api = api.clone();
                                let done_cnt = done_cnt.clone();
                                let done_bytes = done_bytes.clone();
                                let console = console.clone();
                                let id_s = id.clone();
                                async move {
                                    let url = format!("{}/{}/{}", MOJANG_RESOURCES_URL, &h[..2], h);
                                    let mut got_res = Err(String::new());
                                    for attempt in 0..2 {
                                        match api.download_file(&url, &p, "", &h, |_, _, _, _| {}).await {
                                            Ok((bytes, _, _)) => {
                                                got_res = Ok(bytes);
                                                break;
                                            }
                                            Err(e) => {
                                                got_res = Err(e);
                                                if attempt == 0 {
                                                    tokio::time::sleep(Duration::from_millis(200)).await;
                                                }
                                            }
                                        }
                                    }
                                    let got = got_res.map_err(|e| format!("Ошибка ресурса {}: {}", &h[..8], e))?;
                                    let d = done_cnt.fetch_add(1, std::sync::atomic::Ordering::Relaxed) + 1;
                                    let b = done_bytes.fetch_add(got, std::sync::atomic::Ordering::Relaxed) + got;
                                    if d % 24 == 0 || d == total {
                                        let secs = started.elapsed().as_secs_f64().max(0.05);
                                        let mbps = (b as f64 / secs) / 1048576.0;
                                        let pct = if total_expected_bytes > 0 {
                                            (b as f64 * 100.0 / total_expected_bytes as f64).min(100.0)
                                        } else {
                                            (d as f64 * 100.0 / total.max(1) as f64).min(100.0)
                                        };
                                        console.emit_event(
                                            "update_progress",
                                            serde_json::json!({
                                                "active": true,
                                                "pct": pct.round(),
                                                "speedMbps": (mbps * 10.0).round() / 10.0,
                                                "downloadedMb": (b as f64 / 1048576.0 * 10.0).round() / 10.0,
                                                "totalMb": (total_expected_bytes as f64 / 1048576.0 * 10.0).round() / 10.0,
                                                "filename": format!("Ресурсы ({}/{})", d, total),
                                                "version": id_s
                                            }),
                                        );
                                    }
                                    Ok(())
                                }
                            }))
                            .buffer_unordered(32)
                            .collect()
                            .await;
                            let mut failed_assets = 0usize;
                            let mut first_err = String::new();
                            for r in asset_results {
                                if let Err(e) = r {
                                    failed_assets += 1;
                                    if first_err.is_empty() {
                                        first_err = e;
                                    }
                                }
                            }
                            if failed_assets > 0 {
                                return Err(format!("Не удалось загрузить {} файл(ов) ресурсов ({}).", failed_assets, first_err));
                            }
                        }
                        if let Some((sz, mt)) = idx_sig {
                            write_json_value(
                                &marker,
                                &serde_json::json!({ "size": sz, "mtime": mt.to_string(), "count": objs.len() }),
                            );
                        }
                    }
                }
            }
        }
    }

    console.emit_event("update_progress", serde_json::json!({ "active": false }));
    cp.push(client_jar.to_string_lossy().to_string());
    Ok(cp.join(if cfg!(windows) { ";" } else { ":" }))
}

/// Include the Maven classifier in the dedup key so LWJGL 3.4+ `:natives-windows` JARs
/// are NOT dropped when the base Java JAR with the same `group:artifact` appears first.
fn lib_dedup_key(coord: &str) -> String {
    let parts: Vec<&str> = coord.split(':').collect();
    if parts.len() >= 4 && !parts[3].is_empty() {
        format!("{}:{}:{}", parts[0], parts[1], parts[3])
    } else if parts.len() >= 2 {
        format!("{}:{}", parts[0], parts[1])
    } else {
        coord.to_string()
    }
}

fn is_classifier_for_current_arch(coord: &str) -> bool {
    let parts: Vec<&str> = coord.split(':').collect();
    if parts.len() < 4 {
        return true;
    }
    let cls = parts[3].to_ascii_lowercase();
    if !cls.starts_with("natives-") {
        return true;
    }
    if cfg!(windows) {
        if !cls.starts_with("natives-windows") {
            return false;
        }
        if cls.ends_with("-arm64") {
            return cfg!(target_arch = "aarch64");
        }
        if cls.ends_with("-x86") {
            return cfg!(target_arch = "x86");
        }
        // Plain `natives-windows` is x86_64 in Mojang 26.x manifests.
        return cfg!(target_arch = "x86_64");
    }
    true
}

fn write_options_atomic(path: &Path, content: &str) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("create game dir: {e}"))?;
    }
    let tmp = path.with_extension("txt.cm_tmp");
    fs::write(&tmp, content).map_err(|e| format!("write options tmp: {e}"))?;
    if fs::rename(&tmp, path).is_err() {
        if let Err(e) = fs::copy(&tmp, path) {
            let _ = fs::remove_file(&tmp);
            return Err(format!("replace options.txt: {e}"));
        }
        let _ = fs::remove_file(&tmp);
    }
    Ok(())
}

/// Ensures Minecraft starts in Russian (`lang:ru_ru`) on the player's very first launch
/// without ever overwriting an existing non-empty `lang:` choice.
pub fn ensure_default_russian_lang(game_dir: &Path) -> Result<bool, String> {
    let options_path = game_dir.join("options.txt");
    if !options_path.exists() {
        write_options_atomic(&options_path, "lang:ru_ru\n")?;
        return Ok(true);
    }
    let raw = fs::read_to_string(&options_path).map_err(|e| format!("read options.txt: {e}"))?;
    let eol = if raw.contains("\r\n") { "\r\n" } else { "\n" };
    let ends_with_nl = raw.ends_with('\n');
    let mut found = false;
    let mut changed = false;
    let mut lines: Vec<String> = Vec::new();
    for line in raw.lines() {
        if let Some(rest) = line.strip_prefix("lang:") {
            found = true;
            if rest.trim().is_empty() {
                lines.push("lang:ru_ru".to_string());
                changed = true;
            } else {
                // Respect any existing player language selection verbatim.
                return Ok(false);
            }
        } else {
            lines.push(line.to_string());
        }
    }
    if !found {
        lines.push("lang:ru_ru".to_string());
        changed = true;
    }
    if !changed {
        return Ok(false);
    }
    let mut out = lines.join(eol);
    if ends_with_nl || out.is_empty() {
        out.push_str(eol);
    }
    write_options_atomic(&options_path, &out)?;
    Ok(true)
}

/// Ensures Minecraft uses GUI scale 2 on the player's very first launch
/// without ever overwriting a non-Auto (`!= 0`) player choice.
pub fn ensure_default_gui_scale(game_dir: &Path) -> Result<bool, String> {
    let options_path = game_dir.join("options.txt");
    if !options_path.exists() {
        write_options_atomic(&options_path, "guiScale:2\n")?;
        return Ok(true);
    }
    let raw = fs::read_to_string(&options_path).map_err(|e| format!("read options.txt: {e}"))?;
    let eol = if raw.contains("\r\n") { "\r\n" } else { "\n" };
    let ends_with_nl = raw.ends_with('\n');
    let mut found = false;
    let mut changed = false;
    let mut lines: Vec<String> = Vec::new();
    for line in raw.lines() {
        if let Some(rest) = line.strip_prefix("guiScale:") {
            found = true;
            let trimmed = rest.trim();
            if trimmed.is_empty() || trimmed == "0" {
                lines.push("guiScale:2".to_string());
                changed = true;
            } else {
                // Respect any non-Auto player selection verbatim.
                return Ok(false);
            }
        } else {
            lines.push(line.to_string());
        }
    }
    if !found {
        lines.push("guiScale:2".to_string());
        changed = true;
    }
    if !changed {
        return Ok(false);
    }
    let mut out = lines.join(eol);
    if ends_with_nl || out.is_empty() {
        out.push_str(eol);
    }
    write_options_atomic(&options_path, &out)?;
    Ok(true)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dedup_key_keeps_native_classifier_distinct_from_java_jar() {
        let base = lib_dedup_key("org.lwjgl:lwjgl:3.4.3-mojang");
        let nat = lib_dedup_key("org.lwjgl:lwjgl:3.4.3-mojang:natives-windows");
        let arm = lib_dedup_key("org.lwjgl:lwjgl:3.4.3-mojang:natives-windows-arm64");
        assert_eq!(base, "org.lwjgl:lwjgl");
        assert_eq!(nat, "org.lwjgl:lwjgl:natives-windows");
        assert_ne!(base, nat);
        assert_ne!(nat, arm);
        // Fabric overrides of plain Java libs still share the same key.
        assert_eq!(
            lib_dedup_key("org.ow2.asm:asm:9.10"),
            lib_dedup_key("org.ow2.asm:asm:9.8")
        );
    }

    #[cfg(all(windows, target_arch = "x86_64"))]
    #[test]
    fn classifier_filter_selects_only_windows_x64_natives() {
        assert!(is_classifier_for_current_arch("org.lwjgl:lwjgl:3.4.3-mojang"));
        assert!(is_classifier_for_current_arch("org.lwjgl:lwjgl:3.4.3-mojang:natives-windows"));
        assert!(!is_classifier_for_current_arch("org.lwjgl:lwjgl:3.4.3-mojang:natives-windows-arm64"));
        assert!(!is_classifier_for_current_arch("org.lwjgl:lwjgl:3.4.3-mojang:natives-windows-x86"));
        assert!(!is_classifier_for_current_arch("org.lwjgl:lwjgl:3.4.3-mojang:natives-linux"));
        assert!(!is_classifier_for_current_arch("org.lwjgl:lwjgl:3.4.3-mojang:natives-macos-arm64"));
    }

    #[test]
    fn default_russian_lang_respects_existing_choice_and_initializes_fresh_dir() {
        let base = std::env::temp_dir().join(format!("cm_lang_test_{}", uuid::Uuid::new_v4()));
        let fresh = base.join("fresh");
        assert_eq!(ensure_default_russian_lang(&fresh).unwrap(), true);
        assert_eq!(fs::read_to_string(fresh.join("options.txt")).unwrap(), "lang:ru_ru\n");

        let keep_en = base.join("keep_en");
        fs::create_dir_all(&keep_en).unwrap();
        let en_txt = "renderDistance:12\nlang:en_us\nsoundCategory_master:0.5\n";
        fs::write(keep_en.join("options.txt"), en_txt).unwrap();
        assert_eq!(ensure_default_russian_lang(&keep_en).unwrap(), false);
        assert_eq!(fs::read_to_string(keep_en.join("options.txt")).unwrap(), en_txt);

        let missing_key = base.join("missing_key");
        fs::create_dir_all(&missing_key).unwrap();
        fs::write(missing_key.join("options.txt"), "renderDistance:8\r\nfov:0.0\r\n").unwrap();
        assert_eq!(ensure_default_russian_lang(&missing_key).unwrap(), true);
        assert_eq!(
            fs::read_to_string(missing_key.join("options.txt")).unwrap(),
            "renderDistance:8\r\nfov:0.0\r\nlang:ru_ru\r\n"
        );

        let empty_key = base.join("empty_key");
        fs::create_dir_all(&empty_key).unwrap();
        fs::write(empty_key.join("options.txt"), "lang:  \nrenderDistance:10\n").unwrap();
        assert_eq!(ensure_default_russian_lang(&empty_key).unwrap(), true);
        assert_eq!(
            fs::read_to_string(empty_key.join("options.txt")).unwrap(),
            "lang:ru_ru\nrenderDistance:10\n"
        );

        let _ = fs::remove_dir_all(&base);
    }

    #[test]
    fn default_gui_scale_sets_2_once_and_respects_existing_choice() {
        let base = std::env::temp_dir().join(format!("cm_guiscale_test_{}", uuid::Uuid::new_v4()));

        let fresh = base.join("fresh");
        assert_eq!(ensure_default_gui_scale(&fresh).unwrap(), true);
        assert_eq!(fs::read_to_string(fresh.join("options.txt")).unwrap(), "guiScale:2\n");

        let auto_dir = base.join("auto");
        fs::create_dir_all(&auto_dir).unwrap();
        fs::write(auto_dir.join("options.txt"), "renderDistance:12\nguiScale:0\nlang:ru_ru\n").unwrap();
        assert_eq!(ensure_default_gui_scale(&auto_dir).unwrap(), true);
        assert_eq!(
            fs::read_to_string(auto_dir.join("options.txt")).unwrap(),
            "renderDistance:12\nguiScale:2\nlang:ru_ru\n"
        );

        let keep_3 = base.join("keep3");
        fs::create_dir_all(&keep_3).unwrap();
        let custom = "renderDistance:12\nguiScale:3\nlang:ru_ru\n";
        fs::write(keep_3.join("options.txt"), custom).unwrap();
        assert_eq!(ensure_default_gui_scale(&keep_3).unwrap(), false);
        assert_eq!(fs::read_to_string(keep_3.join("options.txt")).unwrap(), custom);

        let missing_key = base.join("missing");
        fs::create_dir_all(&missing_key).unwrap();
        fs::write(missing_key.join("options.txt"), "renderDistance:8\r\nfov:0.0\r\n").unwrap();
        assert_eq!(ensure_default_gui_scale(&missing_key).unwrap(), true);
        assert_eq!(
            fs::read_to_string(missing_key.join("options.txt")).unwrap(),
            "renderDistance:8\r\nfov:0.0\r\nguiScale:2\r\n"
        );

        let both = base.join("both");
        assert_eq!(ensure_default_russian_lang(&both).unwrap(), true);
        assert_eq!(ensure_default_gui_scale(&both).unwrap(), true);
        assert_eq!(
            fs::read_to_string(both.join("options.txt")).unwrap(),
            "lang:ru_ru\nguiScale:2\n"
        );

        let _ = fs::remove_dir_all(&base);
    }
}
