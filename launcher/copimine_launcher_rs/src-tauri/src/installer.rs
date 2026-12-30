use crate::config::{self, APP_VERSION};
use std::fs::{self, File};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::process::Command;
use tauri::{AppHandle, Emitter};

#[cfg(windows)]
use std::os::windows::process::CommandExt;

#[cfg(windows)]
const CREATE_NO_WINDOW: u32 = 0x08000000;

const UNINSTALL_REG_KEY: &str =
    r"HKCU\Software\Microsoft\Windows\CurrentVersion\Uninstall\CopiMineLauncher";
const SITE_URL: &str = "https://copimine.ru";
const SHORTCUT_NAME: &str = "CopiMine Launcher.lnk";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AppMode {
    Launcher,
    Setup,
    Uninstall,
}

pub fn detect_mode_from_parts(args: &[String], exe_name: &str) -> AppMode {
    if args.iter().any(|a| a == "--uninstall") {
        return AppMode::Uninstall;
    }
    if args.iter().any(|a| a == "--setup" || a == "--install") {
        return AppMode::Setup;
    }
    let lower = exe_name.to_ascii_lowercase();
    // Check "uninstall" before "install" because "uninstall" contains "install".
    if lower.contains("uninstall") || lower.contains("uninst") {
        AppMode::Uninstall
    } else if lower.contains("setup") || lower.contains("install") {
        AppMode::Setup
    } else {
        AppMode::Launcher
    }
}

pub fn detect_app_mode() -> AppMode {
    let args: Vec<String> = std::env::args().collect();
    let exe_name = std::env::current_exe()
        .ok()
        .and_then(|p| p.file_name().map(|n| n.to_string_lossy().to_string()))
        .unwrap_or_default();
    detect_mode_from_parts(&args, &exe_name)
}

pub fn default_install_dir() -> PathBuf {
    dirs::data_local_dir()
        .unwrap_or_else(|| PathBuf::from(r"C:\Program Files"))
        .join("Programs")
        .join("CopiMineLauncher")
}

pub fn normalize_picked_install_dir(picked: &Path) -> PathBuf {
    let name = picked
        .file_name()
        .map(|n| n.to_string_lossy().to_ascii_lowercase())
        .unwrap_or_default();
    if name.contains("copimine") {
        picked.to_path_buf()
    } else {
        picked.join("CopiMineLauncher")
    }
}

pub fn escape_ps_single(s: &str) -> String {
    s.replace('\'', "''")
}

pub fn safe_removable_dir(path: &Path) -> bool {
    let s = path.to_string_lossy().replace('/', "\\");
    let trimmed = s.trim_end_matches('\\');
    if trimmed.len() < 8 {
        return false;
    }
    // Never allow deleting a drive root or top-level system directories
    let lower = trimmed.to_ascii_lowercase();
    if lower.ends_with(':') || lower == r"c:\users" || lower == r"c:\windows" || lower == r"c:\program files" {
        return false;
    }
    let base_name = path
        .file_name()
        .and_then(|x| x.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    if base_name.starts_with("copiminelauncher") || base_name == "copimine" || base_name.starts_with("test-install") {
        return true;
    }
    path.join("CopimineLauncher.exe").exists() || path.join("Uninstall.exe").exists()
}

fn start_menu_shortcut_path() -> Option<PathBuf> {
    dirs::config_dir().map(|d| {
        d.join("Microsoft")
            .join("Windows")
            .join("Start Menu")
            .join("Programs")
            .join(SHORTCUT_NAME)
    })
}

fn desktop_shortcut_path() -> Option<PathBuf> {
    dirs::desktop_dir().map(|d| d.join(SHORTCUT_NAME))
}

fn reg_key_override() -> String {
    if let Ok(k) = std::env::var("COPIMINE_UNINSTALL_REG_KEY") {
        if !k.trim().is_empty() {
            return k.trim().to_string();
        }
    }
    UNINSTALL_REG_KEY.to_string()
}

fn emit_progress(app: &AppHandle, pct: u8, stage: &str, done_bytes: u64, total_bytes: u64) {
    let _ = app.emit(
        "cm://installer",
        serde_json::json!({
            "pct": pct.min(100),
            "stage": stage,
            "doneBytes": done_bytes,
            "totalBytes": total_bytes
        }),
    );
}

fn silent_cmd(program: &str) -> Command {
    let mut cmd = Command::new(program);
    #[cfg(windows)]
    {
        cmd.creation_flags(CREATE_NO_WINDOW);
    }
    cmd
}

fn kill_other_launcher_instances() {
    #[cfg(windows)]
    {
        let my_pid = std::process::id();
        let _ = silent_cmd("taskkill")
            .args([
                "/F",
                "/FI",
                &format!("PID ne {}", my_pid),
                "/IM",
                "CopimineLauncher.exe",
            ])
            .output();
    }
}

fn create_shortcut(lnk_path: &Path, target_exe: &Path, working_dir: &Path) -> Result<(), String> {
    if let Some(parent) = lnk_path.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("Не удалось создать папку ярлыков: {}", e))?;
    }
    let ps_script = format!(
        "$ws = New-Object -ComObject WScript.Shell; \
         $s = $ws.CreateShortcut('{}'); \
         $s.TargetPath = '{}'; \
         $s.WorkingDirectory = '{}'; \
         $s.IconLocation = '{},0'; \
         $s.Description = 'CopiMine Launcher — Minecraft 26.4 Fabric'; \
         $s.Save()",
        escape_ps_single(&lnk_path.to_string_lossy()),
        escape_ps_single(&target_exe.to_string_lossy()),
        escape_ps_single(&working_dir.to_string_lossy()),
        escape_ps_single(&target_exe.to_string_lossy()),
    );
    let out = silent_cmd("powershell")
        .args(["-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", &ps_script])
        .output()
        .map_err(|e| format!("Не удалось создать ярлык: {}", e))?;
    if !out.status.success() {
        return Err(format!(
            "Ошибка создания ярлыка: {}",
            String::from_utf8_lossy(&out.stderr).trim()
        ));
    }
    Ok(())
}

fn write_uninstall_registry(install_dir: &Path, exe_path: &Path, uninst_path: &Path, size_kb: u64) -> Result<(), String> {
    let key = reg_key_override();
    let entries: Vec<(&str, &str, String)> = vec![
        ("DisplayName", "REG_SZ", "CopiMine Launcher".to_string()),
        ("DisplayVersion", "REG_SZ", APP_VERSION.to_string()),
        ("Publisher", "REG_SZ", "CopiMine".to_string()),
        ("URLInfoAbout", "REG_SZ", SITE_URL.to_string()),
        ("InstallLocation", "REG_SZ", install_dir.to_string_lossy().to_string()),
        ("DisplayIcon", "REG_SZ", format!("{},0", exe_path.to_string_lossy())),
        ("UninstallString", "REG_SZ", format!("\"{}\"", uninst_path.to_string_lossy())),
        ("QuietUninstallString", "REG_SZ", format!("\"{}\" --quiet", uninst_path.to_string_lossy())),
        ("EstimatedSize", "REG_DWORD", size_kb.to_string()),
        ("NoModify", "REG_DWORD", "1".to_string()),
        ("NoRepair", "REG_DWORD", "1".to_string()),
    ];
    for (name, rtype, val) in entries {
        let out = silent_cmd("reg")
            .args(["add", &key, "/v", name, "/t", rtype, "/d", &val, "/f"])
            .output()
            .map_err(|e| format!("Ошибка записи реестра ({}): {}", name, e))?;
        if !out.status.success() {
            return Err(format!(
                "reg add {} failed: {}",
                name,
                String::from_utf8_lossy(&out.stderr).trim()
            ));
        }
    }
    Ok(())
}

fn delete_uninstall_registry() {
    let key = reg_key_override();
    let _ = silent_cmd("reg").args(["delete", &key, "/f"]).output();
}

fn copy_with_progress(
    app: &AppHandle,
    src: &Path,
    dst: &Path,
    stage: &str,
    base_bytes: u64,
    total_bytes: u64,
    pct_start: u8,
    pct_end: u8,
) -> Result<u64, String> {
    if src.canonicalize().ok() == dst.canonicalize().ok() && dst.exists() {
        emit_progress(app, pct_end, stage, base_bytes + src.metadata().map(|m| m.len()).unwrap_or(0), total_bytes);
        return Ok(src.metadata().map(|m| m.len()).unwrap_or(0));
    }
    let tmp = dst.with_extension("exe.tmp");
    let mut reader = File::open(src).map_err(|e| format!("Не удалось прочитать исходный файл: {}", e))?;
    let mut writer = File::create(&tmp).map_err(|e| format!("Не удалось записать файл {}: {}", dst.display(), e))?;
    let file_len = src.metadata().map(|m| m.len()).unwrap_or(1).max(1);
    let mut buf = [0u8; 256 * 1024];
    let mut copied: u64 = 0;
    loop {
        let n = reader.read(&mut buf).map_err(|e| format!("Ошибка чтения: {}", e))?;
        if n == 0 {
            break;
        }
        writer.write_all(&buf[..n]).map_err(|e| format!("Ошибка записи: {}", e))?;
        copied += n as u64;
        let frac = (copied as f64 / file_len as f64).min(1.0);
        let pct = pct_start as f64 + (pct_end as f64 - pct_start as f64) * frac;
        emit_progress(app, pct.round() as u8, stage, base_bytes + copied, total_bytes);
    }
    writer.flush().map_err(|e| format!("Ошибка сохранения: {}", e))?;
    drop(writer);
    if dst.exists() {
        let _ = fs::remove_file(dst);
    }
    fs::rename(&tmp, dst).map_err(|e| format!("Не удалось заменить файл {}: {}", dst.display(), e))?;
    Ok(copied)
}

fn dir_arg_override() -> Option<PathBuf> {
    let args: Vec<String> = std::env::args().collect();
    args.iter()
        .position(|a| a == "--dir")
        .and_then(|i| args.get(i + 1))
        .map(PathBuf::from)
}

#[tauri::command]
pub fn installer_get_info() -> serde_json::Value {
    let current_exe = std::env::current_exe().unwrap_or_default();
    let self_bytes = fs::metadata(&current_exe).map(|m| m.len()).unwrap_or(6_800_000);
    let total_install_bytes = self_bytes * 2;
    let default_dir = dir_arg_override().unwrap_or_else(default_install_dir);
    let install_dir = dir_arg_override().unwrap_or_else(|| {
        current_exe
            .parent()
            .map(Path::to_path_buf)
            .unwrap_or_else(default_install_dir)
    });
    let settings = config::ConfigStore::load().get();
    serde_json::json!({
        "ok": true,
        "appVersion": APP_VERSION,
        "currentExe": current_exe.to_string_lossy(),
        "defaultDir": default_dir.to_string_lossy(),
        "installDir": install_dir.to_string_lossy(),
        "appDataDir": config::app_data_dir().to_string_lossy(),
        "gameDir": settings.game_dir,
        "siteUrl": SITE_URL,
        "totalBytes": total_install_bytes,
        "totalMb": (total_install_bytes as f64 / 1048576.0 * 10.0).round() / 10.0,
    })
}

#[tauri::command]
pub fn installer_pick_dir(current: String) -> serde_json::Value {
    let mut dlg = rfd::FileDialog::new();
    let p = PathBuf::from(current.trim());
    if p.exists() {
        dlg = dlg.set_directory(p);
    } else if let Some(parent) = p.parent() {
        if parent.exists() {
            dlg = dlg.set_directory(parent);
        }
    }
    if let Some(picked) = dlg.pick_folder() {
        let dest = normalize_picked_install_dir(&picked);
        return serde_json::json!({ "ok": true, "path": dest.to_string_lossy() });
    }
    serde_json::json!({ "ok": false, "cancelled": true })
}

pub fn perform_install(
    install_dir: &Path,
    create_desktop: bool,
    create_startmenu: bool,
    skip_shortcuts_and_reg: bool,
    app: Option<&AppHandle>,
) -> Result<serde_json::Value, String> {
    let current_exe = std::env::current_exe().map_err(|e| e.to_string())?;
    let self_len = fs::metadata(&current_exe).map(|m| m.len()).unwrap_or(1).max(1);
    let total_bytes = self_len * 2;

    if let Some(a) = app {
        emit_progress(a, 5, "Подготовка папки установки…", 0, total_bytes);
    }
    kill_other_launcher_instances();
    std::thread::sleep(std::time::Duration::from_millis(250));

    fs::create_dir_all(install_dir)
        .map_err(|e| format!("Нет прав на создание папки {}: {}", install_dir.display(), e))?;

    let launcher_exe = install_dir.join("CopimineLauncher.exe");
    let uninst_exe = install_dir.join("Uninstall.exe");

    let copied_1 = if let Some(a) = app {
        copy_with_progress(a, &current_exe, &launcher_exe, "Копирование CopimineLauncher.exe…", 0, total_bytes, 10, 52)?
    } else {
        fs::copy(&current_exe, &launcher_exe).map_err(|e| e.to_string())?
    };

    let _copied_2 = if let Some(a) = app {
        copy_with_progress(a, &current_exe, &uninst_exe, "Создание деинсталлятора Uninstall.exe…", copied_1, total_bytes, 52, 82)?
    } else {
        fs::copy(&current_exe, &uninst_exe).map_err(|e| e.to_string())?
    };

    if !skip_shortcuts_and_reg {
        if let Some(a) = app {
            emit_progress(a, 88, "Создание ярлыков…", total_bytes, total_bytes);
        }
        if create_startmenu {
            if let Some(sm) = start_menu_shortcut_path() {
                create_shortcut(&sm, &launcher_exe, install_dir)?;
            }
        }
        if create_desktop {
            if let Some(dt) = desktop_shortcut_path() {
                create_shortcut(&dt, &launcher_exe, install_dir)?;
            }
        }
        if let Some(a) = app {
            emit_progress(a, 95, "Регистрация в системе…", total_bytes, total_bytes);
        }
        write_uninstall_registry(install_dir, &launcher_exe, &uninst_exe, total_bytes / 1024)?;
    }

    if let Some(a) = app {
        emit_progress(a, 100, "Установка завершена!", total_bytes, total_bytes);
    }
    Ok(serde_json::json!({
        "ok": true,
        "installDir": install_dir.to_string_lossy(),
        "launcherExe": launcher_exe.to_string_lossy(),
        "uninstallExe": uninst_exe.to_string_lossy(),
        "bytes": total_bytes,
    }))
}

#[tauri::command]
pub async fn installer_run(
    app: AppHandle,
    install_dir: String,
    create_desktop: bool,
    create_startmenu: bool,
) -> Result<serde_json::Value, String> {
    let dest = PathBuf::from(install_dir.trim());
    if install_dir.trim().is_empty() {
        return Err("Укажите папку установки.".into());
    }
    let handle = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        perform_install(&dest, create_desktop, create_startmenu, false, Some(&handle))
    })
    .await
    .map_err(|e| e.to_string())?
}

#[tauri::command]
pub fn installer_finish(app: AppHandle, install_dir: String, launch_after: bool, open_site: bool) -> serde_json::Value {
    if open_site {
        let _ = open::that(SITE_URL);
    }
    if launch_after {
        let exe = PathBuf::from(install_dir.trim()).join("CopimineLauncher.exe");
        if exe.exists() {
            let mut command=Command::new(&exe);
            command.current_dir(exe.parent().unwrap_or_else(||Path::new(".")));
            if let Some(token)=crate::oauth::activation_token(){command.arg("--cm-activation").arg(token);}
            let _=command.spawn();
        }
    }
    app.exit(0);
    serde_json::json!({ "ok": true })
}

pub fn perform_uninstall(
    install_dir: &Path,
    purge_appdata: bool,
    purge_gamedir: bool,
    skip_shortcuts_and_reg: bool,
    app: Option<&AppHandle>,
) -> Result<serde_json::Value, String> {
    if !safe_removable_dir(install_dir) {
        return Err("Небезопасный путь удаления. Отменено для защиты файлов.".into());
    }
    if let Some(a) = app {
        emit_progress(a, 15, "Остановка лаунчера…", 0, 100);
    }
    kill_other_launcher_instances();
    std::thread::sleep(std::time::Duration::from_millis(250));

    let saved_game_dir = PathBuf::from(config::ConfigStore::load().get().game_dir);

    if !skip_shortcuts_and_reg {
        if let Some(a) = app {
            emit_progress(a, 35, "Удаление ярлыков и записи реестра…", 35, 100);
        }
        delete_uninstall_registry();
        if let Some(dt) = desktop_shortcut_path() {
            let _ = fs::remove_file(dt);
        }
        if let Some(sm) = start_menu_shortcut_path() {
            let _ = fs::remove_file(sm);
        }
    }

    if let Some(a) = app {
        emit_progress(a, 58, "Удаление файлов программы…", 58, 100);
    }
    let launcher_exe = install_dir.join("CopimineLauncher.exe");
    if launcher_exe.exists() {
        let _ = fs::remove_file(&launcher_exe);
    }

    if purge_appdata {
        if let Some(a) = app {
            emit_progress(a, 74, "Очистка настроек и логов…", 74, 100);
        }
        let ad = config::app_data_dir();
        if safe_removable_dir(&ad) && ad.exists() {
            let _ = fs::remove_dir_all(&ad);
        }
    }

    if purge_gamedir {
        if let Some(a) = app {
            emit_progress(a, 88, "Удаление папки игры…", 88, 100);
        }
        if safe_removable_dir(&saved_game_dir) && saved_game_dir.exists() {
            let _ = fs::remove_dir_all(&saved_game_dir);
        }
    }

    let current_exe = std::env::current_exe().unwrap_or_default();
    let self_inside = current_exe.parent().and_then(|p| p.canonicalize().ok())
        == install_dir.canonicalize().ok();
    let uninst_exe = install_dir.join("Uninstall.exe");

    if self_inside {
        // Schedule detached retry cleanup from TEMP so neither exe handle nor CWD locks install_dir
        #[cfg(windows)]
        {
            let temp_dir = std::env::temp_dir();
            let bat_path = temp_dir.join(format!("cm_uninst_{}.cmd", std::process::id()));
            let exe_s = current_exe.to_string_lossy();
            let dir_s = install_dir.to_string_lossy();
            let bat_body = "@echo off\r\n\
                 setlocal DisableDelayedExpansion\r\n\
                 chcp 65001 >nul\r\n\
                 cd /d \"%TEMP%\"\r\n\
                 for /L %%i in (1,1,10) do (\r\n\
                   ping -n 2 127.0.0.1 >nul\r\n\
                   if exist \"%CM_UNINST_EXE%\" del /f /q \"%CM_UNINST_EXE%\" >nul 2>&1\r\n\
                   if not exist \"%CM_UNINST_EXE%\" (\r\n\
                     rmdir \"%CM_UNINST_DIR%\" >nul 2>&1\r\n\
                     goto done\r\n\
                   )\r\n\
                 )\r\n\
                 :done\r\n\
                 del /f /q \"%~f0\" >nul 2>&1\r\n";
            let _ = fs::write(&bat_path, bat_body);
            let mut cmd = silent_cmd("cmd");
            cmd.current_dir(&temp_dir)
                .env("CM_UNINST_EXE", exe_s.as_ref())
                .env("CM_UNINST_DIR", dir_s.as_ref())
                .raw_arg(format!("/d /c \"\"{}\"\"" , bat_path.to_string_lossy()));
            let _ = cmd.spawn();
        }
    } else {
        if uninst_exe.exists() {
            let _ = fs::remove_file(&uninst_exe);
        }
        let _ = fs::remove_dir(install_dir);
    }

    if let Some(a) = app {
        emit_progress(a, 100, "Удаление завершено!", 100, 100);
    }
    Ok(serde_json::json!({
        "ok": true,
        "removedDir": install_dir.to_string_lossy(),
        "selfDeleteScheduled": self_inside,
    }))
}

#[tauri::command]
pub async fn uninstaller_run(
    app: AppHandle,
    install_dir: String,
    purge_appdata: bool,
    purge_gamedir: bool,
) -> Result<serde_json::Value, String> {
    let dest = PathBuf::from(install_dir.trim());
    let handle = app.clone();
    tauri::async_runtime::spawn_blocking(move || {
        perform_uninstall(&dest, purge_appdata, purge_gamedir, false, Some(&handle))
    })
    .await
    .map_err(|e| e.to_string())?
}

#[tauri::command]
pub fn installer_open_site() -> serde_json::Value {
    match open::that(SITE_URL) {
        Ok(_) => serde_json::json!({ "ok": true }),
        Err(e) => serde_json::json!({ "ok": false, "error": e.to_string() }),
    }
}

#[tauri::command]
pub fn installer_minimize(app: AppHandle) {
    if let Some(w) = tauri::Manager::get_webview_window(&app, "main") {
        let _ = w.minimize();
    }
}

#[tauri::command]
pub fn installer_close(app: AppHandle) {
    app.exit(0);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn mode_detection_checks_uninstall_before_install() {
        assert_eq!(detect_mode_from_parts(&[], "CopimineLauncher.exe"), AppMode::Launcher);
        assert_eq!(detect_mode_from_parts(&[], "CopimineSetup-x64.exe"), AppMode::Setup);
        assert_eq!(detect_mode_from_parts(&[], "Uninstall.exe"), AppMode::Uninstall);
        assert_eq!(detect_mode_from_parts(&[], "CopimineUninstaller.exe"), AppMode::Uninstall);
        assert_eq!(
            detect_mode_from_parts(&["exe".into(), "--setup".into()], "CopimineLauncher.exe"),
            AppMode::Setup
        );
        assert_eq!(
            detect_mode_from_parts(&["exe".into(), "--uninstall".into()], "CopimineSetup-x64.exe"),
            AppMode::Uninstall
        );
    }

    #[test]
    fn ps_single_quote_escaping_is_safe() {
        assert_eq!(escape_ps_single(r"C:\Users\O'Brien\CopiMine"), r"C:\Users\O''Brien\CopiMine");
    }

    #[test]
    fn safe_removable_dir_blocks_system_roots() {
        assert!(!safe_removable_dir(Path::new(r"C:\")));
        assert!(!safe_removable_dir(Path::new(r"D:\")));
        assert!(!safe_removable_dir(Path::new(r"C:\Users")));
        assert!(!safe_removable_dir(Path::new(r"C:\Windows")));
        assert!(safe_removable_dir(Path::new(r"C:\Users\Test\AppData\Local\Programs\CopiMineLauncher")));
        assert!(safe_removable_dir(Path::new(r"D:\dev-cache\test-install")));
    }

    #[test]
    fn normalize_picked_install_dir_appends_folder_name() {
        assert_eq!(
            normalize_picked_install_dir(Path::new(r"D:\Games")),
            PathBuf::from(r"D:\Games\CopiMineLauncher")
        );
        assert_eq!(
            normalize_picked_install_dir(Path::new(r"D:\Games\CopiMineLauncher")),
            PathBuf::from(r"D:\Games\CopiMineLauncher")
        );
    }
}
