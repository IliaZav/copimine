#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use std::path::PathBuf;

fn acquire_single_instance() -> bool {
    #[cfg(windows)]
    unsafe {
        #[link(name = "kernel32")]
        extern "system" {
            fn CreateMutexW(
                lp_mutex_attributes: *const std::ffi::c_void,
                b_initial_owner: i32,
                lp_name: *const u16,
            ) -> *mut std::ffi::c_void;
            fn GetLastError() -> u32;
        }
        let name: Vec<u16> = "Local\\CopiMineRustLauncherSingleInstance\0"
            .encode_utf16()
            .collect();
        let h = CreateMutexW(std::ptr::null(), 0, name.as_ptr());
        if !h.is_null() && GetLastError() == 183 {
            return false;
        }
    }
    true
}

fn is_installer_invocation(args: &[String]) -> bool {
    if args.iter().any(|a| a == "--setup" || a == "--install" || a == "--uninstall" || a == "--quiet" || a == "--headless-install-test" || a == "--headless-uninstall-test") {
        return true;
    }
    let exe_name = std::env::current_exe()
        .ok()
        .and_then(|p| p.file_name().map(|n| n.to_string_lossy().to_ascii_lowercase()))
        .unwrap_or_default();
    exe_name.contains("uninstall") || exe_name.contains("uninst") || exe_name.contains("setup") || exe_name.contains("install")
}

fn main() {
    let args: Vec<String> = std::env::args().collect();
    // Pre-flight self-test flag invoked by the updater before swapping the binary.
    if args.iter().any(|a| a == "--cm-verify") {
        let ok = copimine_launcher_lib::run_preflight_self_check();
        std::process::exit(if ok { 0 } else { 3 });
    }
    // Detached transactional updater helper (v2 JSON job file).
    if let Some(pos) = args.iter().position(|a| a == "--apply-update-job") {
        if let Some(job_path) = args.get(pos + 1) {
            let ok = copimine_launcher_lib::run_update_job(&PathBuf::from(job_path));
            std::process::exit(if ok { 0 } else { 1 });
        }
        std::process::exit(2);
    }
    // Legacy self-update invocation kept for seamless upgrades from v2.0.0–v2.0.2.
    if let Some(pos) = args.iter().position(|a| a == "--apply-update") {
        if args.len() > pos + 3 {
            let pid = args[pos + 1].parse::<u32>().unwrap_or(0);
            let src = PathBuf::from(&args[pos + 2]);
            let dst = PathBuf::from(&args[pos + 3]);
            let ok = copimine_launcher_lib::run_legacy_apply_update(pid, src, dst);
            std::process::exit(if ok { 0 } else { 1 });
        }
    }
    if let Some(pos) = args.iter().position(|a| a == "--headless-install-test") {
        if let Some(dir) = args.get(pos + 1) {
            match copimine_launcher_lib::run_headless_install_test(&PathBuf::from(dir)) {
                Ok(_) => std::process::exit(0),
                Err(_) => std::process::exit(2),
            }
        }
    }
    if let Some(pos) = args.iter().position(|a| a == "--headless-uninstall-test") {
        if let Some(dir) = args.get(pos + 1) {
            match copimine_launcher_lib::run_headless_uninstall_test(&PathBuf::from(dir)) {
                Ok(_) => std::process::exit(0),
                Err(_) => std::process::exit(2),
            }
        }
    }
    // Support silent uninstall when invoked from Windows Apps QuietUninstallString
    if args.iter().any(|a| a == "--quiet") {
        if let Ok(exe) = std::env::current_exe() {
            let exe_name = exe.file_name().map(|n| n.to_string_lossy().to_ascii_lowercase()).unwrap_or_default();
            if exe_name.contains("uninstall") || exe_name.contains("uninst") || args.iter().any(|a| a == "--uninstall") {
                let dir = exe.parent().map(PathBuf::from).unwrap_or_default();
                let ok = copimine_launcher_lib::run_quiet_uninstall(&dir);
                std::process::exit(if ok { 0 } else { 1 });
            }
        }
    }
    let no_mutex = args.iter().any(|a| a == "--no-mutex") || is_installer_invocation(&args);
    if !no_mutex && !acquire_single_instance() {
        return;
    }
    copimine_launcher_lib::run();
}
