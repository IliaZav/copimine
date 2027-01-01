//! Safe, verified Minecraft directory inspection & TRUE move engine (NOT copy).
//!
//! Guarantees:
//! - Refuses moving while Minecraft is running (enforced by caller).
//! - Refuses identical paths, moving into a subdirectory of itself, drive roots,
//!   system directories, or non-empty unrelated target directories.
//! - Rejects symlinks / Windows reparse points inside the source tree so we never
//!   recurse infinitely or delete data outside `src`.
//! - Checks free disk space (`src_bytes + safety_margin`) and write permissions before copying.
//! - Same-drive fast-path uses atomic `fs::rename` with rollback if `settings.json` fails.
//! - Cross-drive (or staged) move copies to `<dst_parent>/.cm-move-tmp-<uuid>`, computes
//!   SHA-256 during copy, re-reads every destination file to verify size + SHA-256 + count,
//!   atomically swaps into `dst`, persists `settings.json`, and ONLY THEN deletes `src`.
//! - On any failure before commit, staging is removed and `src` + `settings.json` stay untouched.

use serde::Serialize;
use sha2::{Digest, Sha256};
use std::fs::{self, File};
use std::io::{Read, Write};
use std::path::{Component, Path, PathBuf};
use std::time::{Duration, Instant};

#[cfg(windows)]
use std::os::windows::fs::MetadataExt;

#[cfg(windows)]
const FILE_ATTRIBUTE_REPARSE_POINT: u32 = 0x0400;

const COPY_BUF_BYTES: usize = 256 * 1024;
const SMALL_TREE_THRESHOLD: u64 = 100 * 1024 * 1024;
const SMALL_MARGIN_BYTES: u64 = 16 * 1024 * 1024;
const LARGE_MARGIN_BYTES: u64 = 128 * 1024 * 1024;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GameDirInfo {
    pub path: String,
    pub exists: bool,
    pub has_files: bool,
    pub is_installed: bool,
    pub file_count: u64,
    pub total_bytes: u64,
    pub free_bytes: u64,
    pub drive_label: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InstallDirPreview {
    pub ok: bool,
    pub path: String,
    pub drive_label: String,
    pub free_bytes: u64,
    pub required_bytes: u64,
    pub has_enough_space: bool,
    pub existing_install: bool,
    pub suggested_subfolder: bool,
    pub error: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MovePreview {
    pub ok: bool,
    pub src: String,
    pub dst: String,
    pub suggested_subfolder: bool,
    pub same_drive: bool,
    pub file_count: u64,
    pub total_bytes: u64,
    pub required_bytes: u64,
    pub free_bytes: u64,
    pub has_enough_space: bool,
    pub error: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MoveProgress {
    pub active: bool,
    pub stage: String,
    pub pct: f64,
    pub files_done: u64,
    pub files_total: u64,
    pub bytes_done: u64,
    pub bytes_total: u64,
    pub speed_mbps: f64,
    pub current_file: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MoveResult {
    pub ok: bool,
    pub old_dir: String,
    pub new_dir: String,
    pub mode: String, // "empty" | "rename" | "verified_move"
    pub files_moved: u64,
    pub bytes_moved: u64,
    pub duration_ms: u64,
    pub warning: String,
    pub message: String,
}

struct FilePlanEntry {
    rel: PathBuf,
    size: u64,
}

/// Strips Windows extended-length prefix (`\\?\`) and normalizes separators for comparison/display.
pub fn strip_verbatim_prefix(path: &Path) -> PathBuf {
    let s = path.to_string_lossy();
    if let Some(rest) = s.strip_prefix(r"\\?\UNC\") {
        return PathBuf::from(format!(r"\\{}", rest));
    }
    if let Some(rest) = s.strip_prefix(r"\\?\") {
        return PathBuf::from(rest);
    }
    path.to_path_buf()
}

/// Resolves as much of `path` as already exists on disk (plus remaining trailing segments).
pub fn resolve_normalized(path: &Path) -> PathBuf {
    let mut abs = if path.is_absolute() {
        path.to_path_buf()
    } else {
        std::env::current_dir().unwrap_or_default().join(path)
    };
    let mut tail: Vec<std::ffi::OsString> = Vec::new();
    let base = loop {
        if abs.exists() {
            break strip_verbatim_prefix(&abs.canonicalize().unwrap_or_else(|_| abs.clone()));
        }
        match abs.file_name() {
            Some(name) => {
                tail.push(name.to_os_string());
                if !abs.pop() {
                    break strip_verbatim_prefix(&abs);
                }
            }
            None => break strip_verbatim_prefix(&abs),
        }
    };
    let mut out = base;
    for seg in tail.into_iter().rev() {
        out.push(seg);
    }
    out
}

fn comparable_key(path: &Path) -> String {
    let norm = resolve_normalized(path);
    let mut s = norm.to_string_lossy().replace('/', "\\");
    while s.len() > 3 && s.ends_with('\\') {
        s.pop();
    }
    if cfg!(windows) {
        s.to_lowercase()
    } else {
        s
    }
}

pub fn volume_root_key(path: &Path) -> String {
    let norm = resolve_normalized(path);
    let s = norm.to_string_lossy().replace('/', "\\");
    #[cfg(windows)]
    {
        let bytes = s.as_bytes();
        if bytes.len() >= 2 && bytes[1] == b':' {
            return format!("{}:\\", (bytes[0] as char).to_ascii_uppercase());
        }
        if let Some(rest) = s.strip_prefix(r"\\") {
            let parts: Vec<&str> = rest.split('\\').filter(|p| !p.is_empty()).collect();
            if parts.len() >= 2 {
                return format!(r"\\{}\{}", parts[0].to_ascii_lowercase(), parts[1].to_ascii_lowercase());
            }
        }
        return String::new();
    }
    #[cfg(not(windows))]
    {
        let _ = s;
        "/".to_string()
    }
}

pub fn same_volume(a: &Path, b: &Path) -> bool {
    let va = volume_root_key(a);
    let vb = volume_root_key(b);
    !va.is_empty() && va == vb
}

pub fn drive_label(path: &Path) -> String {
    let v = volume_root_key(path);
    if v.is_empty() {
        return "диск".to_string();
    }
    v.trim_end_matches('\\').to_string()
}

pub fn is_child_or_same(parent: &Path, candidate: &Path) -> bool {
    let pk = comparable_key(parent);
    let ck = comparable_key(candidate);
    if pk == ck {
        return true;
    }
    let sep = if cfg!(windows) { '\\' } else { '/' };
    let prefix = if pk.ends_with(sep) {
        pk
    } else {
        format!("{}{}", pk, sep)
    };
    ck.starts_with(&prefix)
}

pub fn is_forbidden_root(path: &Path) -> bool {
    let k = comparable_key(path);
    if k.is_empty() {
        return true;
    }
    if cfg!(windows) {
        let trimmed = k.trim_end_matches('\\');
        if trimmed.len() <= 2 && trimmed.ends_with(':') {
            return true;
        }
        if matches!(
            trimmed,
            r"c:\windows"
                | r"c:\users"
                | r"c:\program files"
                | r"c:\program files (x86)"
                | r"c:\programdata"
        ) {
            return true;
        }
    } else if k == "/" || k == "/home" || k == "/usr" || k == "/etc" {
        return true;
    }
    false
}

/// If the user picked an existing non-empty folder whose name doesn't mention CopiMine
/// (e.g. `E:\Games`), propose `<picked>\CopiMine` so we never touch unrelated files.
pub fn normalize_picked_move_target(picked: &Path) -> (PathBuf, bool) {
    let clean = strip_verbatim_prefix(picked);
    if is_forbidden_root(&clean) {
        return (clean.join("CopiMine"), true);
    }
    let name = clean
        .file_name()
        .map(|n| n.to_string_lossy().to_ascii_lowercase())
        .unwrap_or_default();
    if clean.exists() && is_dir_non_empty(&clean) && !name.contains("copimine") {
        return (clean.join("CopiMine"), true);
    }
    (clean, false)
}

pub fn is_dir_non_empty(path: &Path) -> bool {
    if !path.is_dir() {
        return false;
    }
    fs::read_dir(path)
        .ok()
        .and_then(|mut it| it.next())
        .is_some()
}

pub fn nearest_existing_ancestor(path: &Path) -> Option<PathBuf> {
    let mut cur = path.to_path_buf();
    loop {
        if cur.is_dir() {
            return Some(cur);
        }
        if !cur.pop() {
            return None;
        }
    }
}

/// Queries free disk bytes available to the current user for the volume holding `path`.
pub fn available_disk_bytes(path: &Path) -> u64 {
    #[cfg(windows)]
    unsafe {
        #[link(name = "kernel32")]
        extern "system" {
            fn GetDiskFreeSpaceExW(
                lp_directory_name: *const u16,
                lp_free_bytes_available_to_caller: *mut u64,
                lp_total_number_of_bytes: *mut u64,
                lp_total_number_of_free_bytes: *mut u64,
            ) -> i32;
        }
        let anchor = nearest_existing_ancestor(path).unwrap_or_else(|| path.to_path_buf());
        let mut wide: Vec<u16> = anchor.to_string_lossy().encode_utf16().collect();
        wide.push(0);
        let mut free_avail: u64 = 0;
        let mut total: u64 = 0;
        let mut total_free: u64 = 0;
        if GetDiskFreeSpaceExW(wide.as_ptr(), &mut free_avail, &mut total, &mut total_free) != 0 {
            return free_avail;
        }
        let vol = volume_root_key(path);
        if !vol.is_empty() {
            let mut vw: Vec<u16> = vol.encode_utf16().collect();
            vw.push(0);
            if GetDiskFreeSpaceExW(vw.as_ptr(), &mut free_avail, &mut total, &mut total_free) != 0 {
                return free_avail;
            }
        }
        0
    }
    #[cfg(not(windows))]
    {
        let _ = path;
        u64::MAX
    }
}

pub fn required_space_bytes(tree_bytes: u64, is_same_drive: bool) -> u64 {
    if is_same_drive || tree_bytes == 0 {
        return 0;
    }
    let margin = if tree_bytes < SMALL_TREE_THRESHOLD {
        SMALL_MARGIN_BYTES
    } else {
        LARGE_MARGIN_BYTES
    };
    tree_bytes.saturating_add(margin)
}

pub fn format_bytes_ru(bytes: u64) -> String {
    if bytes >= 1024 * 1024 * 1024 {
        let gb = bytes as f64 / (1024.0 * 1024.0 * 1024.0);
        format!("{:.2} ГБ", gb).replace('.', ",")
    } else if bytes >= 1024 * 1024 {
        let mb = bytes as f64 / (1024.0 * 1024.0);
        format!("{:.1} МБ", mb).replace('.', ",")
    } else if bytes >= 1024 {
        let kb = bytes as f64 / 1024.0;
        format!("{:.0} КБ", kb)
    } else {
        format!("{} Б", bytes)
    }
}

fn is_reparse_or_symlink(meta: &fs::Metadata) -> bool {
    if meta.file_type().is_symlink() {
        return true;
    }
    #[cfg(windows)]
    {
        if meta.file_attributes() & FILE_ATTRIBUTE_REPARSE_POINT != 0 {
            return true;
        }
    }
    false
}

/// Scans `root` recursively without following symlinks/junctions.
fn scan_tree(root: &Path) -> Result<(Vec<FilePlanEntry>, Vec<PathBuf>, u64), String> {
    if !root.exists() {
        return Ok((Vec::new(), Vec::new(), 0));
    }
    let mut files = Vec::new();
    let mut dirs = Vec::new();
    let mut total_bytes: u64 = 0;
    let mut stack = vec![root.to_path_buf()];

    while let Some(cur) = stack.pop() {
        let rd = fs::read_dir(&cur)
            .map_err(|e| format!("Не удалось прочитать папку {}: {}", cur.display(), e))?;
        for ent_res in rd {
            let ent = ent_res.map_err(|e| format!("Ошибка чтения папки {}: {}", cur.display(), e))?;
            let path = ent.path();
            let meta = fs::symlink_metadata(&path)
                .map_err(|e| format!("Не удалось получить свойства {}: {}", path.display(), e))?;
            if is_reparse_or_symlink(&meta) {
                return Err(format!(
                    "В папке игры найдена символьная ссылка ({}). Удалите её или перенесите папку вручную.",
                    path.display()
                ));
            }
            let rel = path
                .strip_prefix(root)
                .map(Path::to_path_buf)
                .map_err(|e| e.to_string())?;
            if meta.is_dir() {
                dirs.push(rel);
                stack.push(path);
            } else if meta.is_file() {
                let sz = meta.len();
                total_bytes = total_bytes.saturating_add(sz);
                files.push(FilePlanEntry { rel, size: sz });
            }
        }
    }
    Ok((files, dirs, total_bytes))
}

/// Returns true when `path` already looks like an installed CopiMine / Minecraft 26.4 directory
/// (e.g. player manually moved their game folder and pointed the launcher to it).
pub fn is_existing_copimine_dir(path: &Path) -> bool {
    if !path.is_dir() {
        return false;
    }
    if path.join("versions").join("26.4").join("26.4.jar").is_file() {
        return true;
    }
    if let Ok(rd) = fs::read_dir(path.join("mods")) {
        for ent in rd.flatten() {
            let fname = ent.file_name().to_string_lossy().to_ascii_lowercase();
            if fname.starts_with("copimine") && fname.ends_with(".jar") {
                return true;
            }
        }
    }
    false
}

// No directory creation while the user is still editing the path.
fn validate_install_target(path: &Path) -> Result<(), String> {
    if path.components().any(|c| matches!(c, Component::ParentDir)) {
        return Err("Укажите прямой путь к папке без «..».".into());
    }
    #[cfg(windows)]
    for component in path.components() {
        if let Component::Normal(name) = component {
            let text = name.to_string_lossy();
            let stem = text.split('.').next().unwrap_or("").trim_end().to_ascii_uppercase();
            if text.ends_with([' ', '.']) || text.contains([':', '*', '?', '"', '<', '>', '|'])
                || matches!(stem.as_str(), "CON" | "NUL" | "AUX" | "PRN")
                || ((stem.starts_with("COM") || stem.starts_with("LPT")) && stem.len() == 4
                    && stem.as_bytes()[3].is_ascii_digit()) {
                return Err(format!("Недопустимое имя папки «{}».", text));
            }
        }
    }
    for ancestor in path.ancestors() {
        if ancestor.exists() {
            if !ancestor.is_dir() {
                return Err(format!("По пути {} находится файл.", ancestor.display()));
            }
            return probe_dir_writable(ancestor);
        }
    }
    Err("Папка недоступна.".into())
}

/// Normalizes a folder picked for initial download or pointing to a manually moved game directory.
/// - If `picked` already contains a CopiMine installation, keeps it verbatim (never nests `\CopiMine`).
/// - Otherwise, if `picked` is a drive root or non-empty unrelated folder, suggests `<picked>\CopiMine`.
pub fn preview_install_dir(picked: &Path) -> InstallDirPreview {
    preview_install_dir_raw(&picked.to_string_lossy(), true)
}

/// Validates either a user-typed path (`auto_subfolder = false`, kept verbatim while typing)
/// or an Explorer-picked directory (`auto_subfolder = true`, appends `\CopiMine` for generic folders).
pub fn preview_install_dir_raw(raw: &str, auto_subfolder: bool) -> InstallDirPreview {
    const FRESH_INSTALL_REQUIRED_BYTES: u64 = 1800 * 1024 * 1024; // ~1.8 GB (MC 26.4 + assets + Java 25 + mods)
    let trimmed = raw.trim().trim_matches('"').trim();
    if trimmed.is_empty() {
        return InstallDirPreview {
            ok: false,
            path: String::new(),
            drive_label: "диск".into(),
            free_bytes: 0,
            required_bytes: FRESH_INSTALL_REQUIRED_BYTES,
            has_enough_space: false,
            existing_install: false,
            suggested_subfolder: false,
            error: "Укажите путь к папке установки, например C:\\Games\\CopiMine.".into(),
        };
    }
    let raw_path = PathBuf::from(trimmed);
    if !raw_path.is_absolute() {
        return InstallDirPreview {
            ok: false,
            path: trimmed.to_string(),
            drive_label: "диск".into(),
            free_bytes: 0,
            required_bytes: FRESH_INSTALL_REQUIRED_BYTES,
            has_enough_space: false,
            existing_install: false,
            suggested_subfolder: false,
            error: "Укажите полный путь с буквой диска, например C:\\Games\\CopiMine.".into(),
        };
    }
    let clean = strip_verbatim_prefix(&raw_path);
    #[cfg(windows)]
    {
        let vol = volume_root_key(&clean);
        if vol.is_empty() || !Path::new(&vol).exists() {
            let lbl = if vol.is_empty() { "Указанный диск".to_string() } else { format!("Диск {}", vol.trim_end_matches('\\')) };
            return InstallDirPreview {
                ok: false,
                path: clean.to_string_lossy().to_string(),
                drive_label: drive_label(&clean),
                free_bytes: 0,
                required_bytes: FRESH_INSTALL_REQUIRED_BYTES,
                has_enough_space: false,
                existing_install: false,
                suggested_subfolder: false,
                error: format!("{} не найден. Проверьте букву диска.", lbl),
            };
        }
    }
    let existing_direct = is_existing_copimine_dir(&clean);
    let (target, suggested_subfolder) = if existing_direct || !auto_subfolder {
        (clean, false)
    } else {
        normalize_picked_move_target(&clean)
    };
    let existing_install = existing_direct || is_existing_copimine_dir(&target);
    let target_str = strip_verbatim_prefix(&target).to_string_lossy().to_string();
    let free = available_disk_bytes(&target);
    let req = if existing_install { 0 } else { FRESH_INSTALL_REQUIRED_BYTES };
    let drv = drive_label(&target);

    if is_forbidden_root(&target) {
        return InstallDirPreview {
            ok: false,
            path: target_str,
            drive_label: drv,
            free_bytes: free,
            required_bytes: req,
            has_enough_space: false,
            existing_install,
            suggested_subfolder,
            error: "Выберите отдельную папку, например C:\\Games\\CopiMine.".into(),
        };
    }
    if let Err(err) = validate_install_target(&target) {
        return InstallDirPreview {
            ok: false,
            path: target_str,
            drive_label: drv,
            free_bytes: free,
            required_bytes: req,
            has_enough_space: free >= req,
            existing_install,
            suggested_subfolder,
            error: err,
        };
    }
    let has_space = existing_install || free == 0 || free >= req;
    let err = if has_space {
        String::new()
    } else {
        format!(
            "На диске {} недостаточно места: нужно около 1,8 ГБ.",
            drv
        )
    };
    InstallDirPreview {
        ok: has_space,
        path: target_str,
        drive_label: drv,
        free_bytes: free,
        required_bytes: req,
        has_enough_space: has_space,
        existing_install,
        suggested_subfolder,
        error: err,
    }
}

/// Fast metadata-only scan for Settings UI (`file_count`, `total_bytes`, `free_bytes`).
pub fn inspect_game_dir(path: &Path) -> GameDirInfo {
    let exists = path.is_dir();
    let is_installed = is_existing_copimine_dir(path);
    let (file_count, total_bytes) = if exists {
        let mut fc: u64 = 0;
        let mut tb: u64 = 0;
        let mut stack = vec![path.to_path_buf()];
        while let Some(cur) = stack.pop() {
            if let Ok(rd) = fs::read_dir(&cur) {
                for ent in rd.flatten() {
                    let p = ent.path();
                    let Ok(meta) = fs::symlink_metadata(&p) else {
                        continue;
                    };
                    if is_reparse_or_symlink(&meta) {
                        continue;
                    }
                    if meta.is_dir() {
                        stack.push(p);
                    } else if meta.is_file() {
                        fc = fc.saturating_add(1);
                        tb = tb.saturating_add(meta.len());
                    }
                }
            }
        }
        (fc, tb)
    } else {
        (0, 0)
    };
    GameDirInfo {
        path: strip_verbatim_prefix(path).to_string_lossy().to_string(),
        exists,
        has_files: file_count > 0,
        is_installed,
        file_count,
        total_bytes,
        free_bytes: available_disk_bytes(path),
        drive_label: drive_label(path),
    }
}

pub fn probe_dir_writable(dir: &Path) -> Result<(), String> {
    let existed = dir.exists();
    if !existed {
        fs::create_dir_all(dir)
            .map_err(|e| format!("Нет прав на создание папки {}: {}", dir.display(), e))?;
    }
    let probe = dir.join(format!(".cm-write-probe-{}.tmp", uuid::Uuid::new_v4().simple()));
    let write_res = File::create(&probe).and_then(|mut f| {
        f.write_all(b"cm-probe")?;
        f.flush()
    });
    let _ = fs::remove_file(&probe);
    if !existed {
        // Leave parent ready or remove empty leaf if it had nothing before
        let _ = fs::remove_dir(dir);
    }
    write_res.map_err(|e| format!("Папка недоступна для записи ({}): {}", dir.display(), e))
}

pub fn validate_move_paths(src: &Path, dst: &Path) -> Result<(), String> {
    if src.as_os_str().is_empty() || dst.as_os_str().is_empty() {
        return Err("Укажите исходную и целевую папки.".into());
    }
    if comparable_key(src) == comparable_key(dst) {
        return Err("Выбрана та же самая папка. Выберите другое место.".into());
    }
    if is_child_or_same(src, dst) {
        return Err("Нельзя перенести папку игры внутрь самой себя.".into());
    }
    if is_forbidden_root(dst) {
        return Err("Нельзя переносить игру в корень диска или системную папку. Выберите отдельную папку, например E:\\Games\\CopiMine.".into());
    }
    if src.exists() && is_forbidden_root(src) {
        return Err("Текущий путь указывает на корень диска или системную папку — перенос заблокирован.".into());
    }
    if dst.exists() && !dst.is_dir() {
        return Err("По выбранному пути уже находится файл, а не папка.".into());
    }
    if dst.exists() && is_dir_non_empty(dst) {
        return Err("Целевая папка не пуста. Выберите пустую или новую папку, чтобы не смешать файлы.".into());
    }
    // Reject relative traversal segments in raw target
    if dst.components().any(|c| matches!(c, Component::ParentDir)) {
        return Err("Некорректный путь назначения.".into());
    }
    Ok(())
}

pub fn preview_move(src: &Path, raw_dst: &Path) -> MovePreview {
    let (dst, suggested) = normalize_picked_move_target(raw_dst);
    let src_clean = strip_verbatim_prefix(src);
    let dst_clean = strip_verbatim_prefix(&dst);
    let same_drv = same_volume(&src_clean, &dst_clean);
    let free = available_disk_bytes(&dst_clean);

    let (file_count, total_bytes) = match scan_tree(&src_clean) {
        Ok((files, _, bytes)) => (files.len() as u64, bytes),
        Err(err) => {
            return MovePreview {
                ok: false,
                src: src_clean.to_string_lossy().to_string(),
                dst: dst_clean.to_string_lossy().to_string(),
                suggested_subfolder: suggested,
                same_drive: same_drv,
                file_count: 0,
                total_bytes: 0,
                required_bytes: 0,
                free_bytes: free,
                has_enough_space: false,
                error: err,
            };
        }
    };

    let required = required_space_bytes(total_bytes, same_drv);
    let enough = same_drv || total_bytes == 0 || free >= required;
    let validation_err = validate_move_paths(&src_clean, &dst_clean)
        .err()
        .or_else(|| {
            if !enough {
                Some(format!(
                    "Недостаточно места на {}. Нужно {}, свободно {}.",
                    drive_label(&dst_clean),
                    format_bytes_ru(required),
                    format_bytes_ru(free)
                ))
            } else {
                None
            }
        });

    MovePreview {
        ok: validation_err.is_none(),
        src: src_clean.to_string_lossy().to_string(),
        dst: dst_clean.to_string_lossy().to_string(),
        suggested_subfolder: suggested,
        same_drive: same_drv,
        file_count,
        total_bytes,
        required_bytes: required,
        free_bytes: free,
        has_enough_space: enough,
        error: validation_err.unwrap_or_default(),
    }
}

fn copy_and_hash(src: &Path, dst: &Path) -> Result<(u64, String), String> {
    let mut reader = File::open(src)
        .map_err(|e| format!("Не удалось прочитать {}: {}", src.display(), e))?;
    let mut writer = File::create(dst)
        .map_err(|e| format!("Не удалось записать {}: {}", dst.display(), e))?;
    let mut hasher = Sha256::new();
    let mut buf = vec![0u8; COPY_BUF_BYTES];
    let mut written: u64 = 0;
    loop {
        let n = reader
            .read(&mut buf)
            .map_err(|e| format!("Ошибка чтения {}: {}", src.display(), e))?;
        if n == 0 {
            break;
        }
        writer
            .write_all(&buf[..n])
            .map_err(|e| format!("Ошибка записи {}: {}", dst.display(), e))?;
        hasher.update(&buf[..n]);
        written += n as u64;
    }
    writer
        .flush()
        .map_err(|e| format!("Ошибка сброса файла {}: {}", dst.display(), e))?;
    Ok((written, hex::encode(hasher.finalize())))
}

fn hash_and_size(path: &Path) -> Result<(u64, String), String> {
    let mut f = File::open(path)
        .map_err(|e| format!("Не удалось перечитать {}: {}", path.display(), e))?;
    let mut hasher = Sha256::new();
    let mut buf = vec![0u8; COPY_BUF_BYTES];
    let mut total: u64 = 0;
    loop {
        let n = f
            .read(&mut buf)
            .map_err(|e| format!("Ошибка проверки {}: {}", path.display(), e))?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
        total += n as u64;
    }
    Ok((total, hex::encode(hasher.finalize())))
}

fn clear_readonly_recursive(dir: &Path) {
    let mut stack = vec![dir.to_path_buf()];
    while let Some(cur) = stack.pop() {
        if let Ok(rd) = fs::read_dir(&cur) {
            for ent in rd.flatten() {
                let p = ent.path();
                let Ok(meta) = fs::symlink_metadata(&p) else {
                    continue;
                };
                if is_reparse_or_symlink(&meta) {
                    continue;
                }
                let mut perms = meta.permissions();
                if perms.readonly() {
                    perms.set_readonly(false);
                    let _ = fs::set_permissions(&p, perms);
                }
                if meta.is_dir() {
                    stack.push(p);
                }
            }
        }
    }
}

fn remove_dir_all_with_retries(dir: &Path, attempts: usize) -> Result<(), String> {
    let mut last_err = String::new();
    for i in 0..attempts {
        if !dir.exists() {
            return Ok(());
        }
        match fs::remove_dir_all(dir) {
            Ok(()) => return Ok(()),
            Err(e) => {
                last_err = e.to_string();
                clear_readonly_recursive(dir);
                std::thread::sleep(Duration::from_millis(250 * (i as u64 + 1)));
            }
        }
    }
    Err(last_err)
}

/// Executes a TRUE safe move from `src` to `dst`, committing `persist_new_dir` BEFORE deleting `src`.
/// Set `force_staged = true` only in tests to exercise the full copy + SHA-256 verify + delete path on one drive.
pub fn execute_game_move<F, P>(
    src: &Path,
    dst: &Path,
    force_staged: bool,
    mut persist_new_dir: P,
    mut on_progress: F,
) -> Result<MoveResult, String>
where
    P: FnMut(&str) -> Result<(), String>,
    F: FnMut(MoveProgress),
{
    let started = Instant::now();
    let src_clean = strip_verbatim_prefix(src);
    let dst_clean = strip_verbatim_prefix(dst);

    validate_move_paths(&src_clean, &dst_clean)?;

    let parent = dst_clean
        .parent()
        .ok_or_else(|| "Не удалось определить родительскую папку назначения.".to_string())?;
    probe_dir_writable(parent)?;

    let dst_str = dst_clean.to_string_lossy().to_string();
    let src_str = src_clean.to_string_lossy().to_string();

    // Case A: Source folder missing or completely empty -> simply switch gameDir & remove empty source.
    let (files, dirs, total_bytes) = scan_tree(&src_clean)?;
    if !src_clean.exists() || (files.is_empty() && dirs.is_empty()) {
        fs::create_dir_all(&dst_clean)
            .map_err(|e| format!("Не удалось создать папку {}: {}", dst_clean.display(), e))?;
        probe_dir_writable(&dst_clean)?;
        persist_new_dir(&dst_str)?;
        if src_clean.exists() {
            let _ = fs::remove_dir(&src_clean);
        }
        on_progress(MoveProgress {
            active: false,
            stage: "Готово".into(),
            pct: 100.0,
            files_done: 0,
            files_total: 0,
            bytes_done: 0,
            bytes_total: 0,
            speed_mbps: 0.0,
            current_file: String::new(),
        });
        return Ok(MoveResult {
            ok: true,
            old_dir: src_str,
            new_dir: dst_str,
            mode: "empty".into(),
            files_moved: 0,
            bytes_moved: 0,
            duration_ms: started.elapsed().as_millis() as u64,
            warning: String::new(),
            message: "Папка игры обновлена. Старых файлов для переноса не было.".into(),
        });
    }

    let same_drv = same_volume(&src_clean, &dst_clean);
    let required = required_space_bytes(total_bytes, same_drv && !force_staged);
    let free = available_disk_bytes(&dst_clean);
    if (!same_drv || force_staged) && free < required {
        return Err(format!(
            "Недостаточно места на {}. Нужно {}, свободно {}.",
            drive_label(&dst_clean),
            format_bytes_ru(required),
            format_bytes_ru(free)
        ));
    }

    let total_files = files.len() as u64;

    // Case B: Same-drive atomic rename fast-path!
    if same_drv && !force_staged {
        on_progress(MoveProgress {
            active: true,
            stage: "Перенос на том же диске…".into(),
            pct: 35.0,
            files_done: 0,
            files_total: total_files,
            bytes_done: 0,
            bytes_total: total_bytes,
            speed_mbps: 0.0,
            current_file: String::new(),
        });
        if dst_clean.exists() {
            let _ = fs::remove_dir(&dst_clean);
        }
        if fs::rename(&src_clean, &dst_clean).is_ok() {
            if let Err(save_err) = persist_new_dir(&dst_str) {
                // Roll back atomic rename immediately!
                let _ = fs::rename(&dst_clean, &src_clean);
                return Err(format!("Перенос отменён: не удалось сохранить настройки ({}).", save_err));
            }
            on_progress(MoveProgress {
                active: false,
                stage: "Готово".into(),
                pct: 100.0,
                files_done: total_files,
                files_total: total_files,
                bytes_done: total_bytes,
                bytes_total: total_bytes,
                speed_mbps: 0.0,
                current_file: String::new(),
            });
            return Ok(MoveResult {
                ok: true,
                old_dir: src_str,
                new_dir: dst_str,
                mode: "rename".into(),
                files_moved: total_files,
                bytes_moved: total_bytes,
                duration_ms: started.elapsed().as_millis() as u64,
                warning: String::new(),
                message: format!(
                    "Перенесено {} ({} файлов). Старая папка удалена.",
                    format_bytes_ru(total_bytes),
                    total_files
                ),
            });
        }
        // If same-drive rename failed (e.g., transient lock / AV), fall through to staged verified move.
    }

    // Case C: Verified staged move (copy -> SHA-256 verify -> swap -> persist settings -> delete src).
    let staging = parent.join(format!(".cm-move-tmp-{}", uuid::Uuid::new_v4().simple()));
    fs::create_dir_all(&staging)
        .map_err(|e| format!("Не удалось создать временную папку переноса: {}", e))?;

    let staged_res = (|| -> Result<Vec<(PathBuf, u64, String)>, String> {
        // Recreate empty/nested directories first.
        for rel_dir in &dirs {
            fs::create_dir_all(staging.join(rel_dir))
                .map_err(|e| format!("Не удалось создать папку {}: {}", rel_dir.display(), e))?;
        }

        let mut expected: Vec<(PathBuf, u64, String)> = Vec::with_capacity(files.len());
        let mut bytes_done: u64 = 0;
        let mut last_emit = Instant::now();
        let copy_start = Instant::now();

        for (idx, entry) in files.iter().enumerate() {
            let s_file = src_clean.join(&entry.rel);
            let d_file = staging.join(&entry.rel);
            if let Some(p) = d_file.parent() {
                fs::create_dir_all(p)
                    .map_err(|e| format!("Не удалось создать папку {}: {}", p.display(), e))?;
            }
            let (copied_sz, sha) = copy_and_hash(&s_file, &d_file)?;
            if copied_sz != entry.size {
                return Err(format!(
                    "Файл {} изменился во время переноса. Закройте программы, использующие папку игры, и повторите.",
                    entry.rel.display()
                ));
            }
            bytes_done = bytes_done.saturating_add(copied_sz);
            expected.push((entry.rel.clone(), copied_sz, sha));

            let is_last = idx + 1 == files.len();
            if is_last || last_emit.elapsed() >= Duration::from_millis(120) {
                last_emit = Instant::now();
                let secs = copy_start.elapsed().as_secs_f64().max(0.05);
                let mbps = (bytes_done as f64 / secs) / (1024.0 * 1024.0);
                let frac = if total_bytes > 0 {
                    bytes_done as f64 / total_bytes as f64
                } else {
                    (idx + 1) as f64 / total_files.max(1) as f64
                };
                let pct = 5.0 + (frac.min(1.0) * 72.0);
                on_progress(MoveProgress {
                    active: true,
                    stage: "Перенос файлов…".into(),
                    pct: (pct * 10.0).round() / 10.0,
                    files_done: (idx + 1) as u64,
                    files_total: total_files,
                    bytes_done,
                    bytes_total: total_bytes,
                    speed_mbps: (mbps * 10.0).round() / 10.0,
                    current_file: entry.rel.to_string_lossy().to_string(),
                });
            }
        }

        // Full SHA-256 verification pass on staging!
        let mut verified_bytes: u64 = 0;
        let mut last_ver_emit = Instant::now();
        for (idx, (rel, exp_sz, exp_sha)) in expected.iter().enumerate() {
            let d_file = staging.join(rel);
            let (got_sz, got_sha) = hash_and_size(&d_file)?;
            if got_sz != *exp_sz || got_sha != *exp_sha {
                return Err(format!(
                    "Ошибка проверки целостности файла {}. Старая папка не тронута.",
                    rel.display()
                ));
            }
            verified_bytes = verified_bytes.saturating_add(got_sz);
            let is_last = idx + 1 == expected.len();
            if is_last || last_ver_emit.elapsed() >= Duration::from_millis(120) {
                last_ver_emit = Instant::now();
                let frac = if total_bytes > 0 {
                    verified_bytes as f64 / total_bytes as f64
                } else {
                    (idx + 1) as f64 / total_files.max(1) as f64
                };
                on_progress(MoveProgress {
                    active: true,
                    stage: "Проверка SHA-256…".into(),
                    pct: ((78.0 + frac.min(1.0) * 16.0) * 10.0).round() / 10.0,
                    files_done: (idx + 1) as u64,
                    files_total: total_files,
                    bytes_done: verified_bytes,
                    bytes_total: total_bytes,
                    speed_mbps: 0.0,
                    current_file: rel.to_string_lossy().to_string(),
                });
            }
        }

        if verified_bytes != total_bytes || expected.len() as u64 != total_files {
            return Err("Не совпал итоговый размер или число файлов после проверки. Старая папка не тронута.".into());
        }
        Ok(expected)
    })();

    if let Err(err) = staged_res {
        let _ = remove_dir_all_with_retries(&staging, 3);
        return Err(err);
    }

    // Swap staging into final target (same-drive atomic rename).
    if dst_clean.exists() {
        let _ = fs::remove_dir(&dst_clean);
    }
    if let Err(e) = fs::rename(&staging, &dst_clean) {
        let _ = remove_dir_all_with_retries(&staging, 3);
        return Err(format!(
            "Не удалось завершить перенос в {} ({}). Старая папка не тронута.",
            dst_clean.display(),
            e
        ));
    }

    // Commit settings.json BEFORE deleting the old directory!
    if let Err(save_err) = persist_new_dir(&dst_str) {
        // Revert cleanly so settings and disk stay consistent.
        let _ = remove_dir_all_with_retries(&dst_clean, 3);
        return Err(format!(
            "Не удалось сохранить новый путь в настройках ({}). Старая папка не тронута.",
            save_err
        ));
    }

    // Now delete old source directory (TRUE move, no leftover duplicate!).
    on_progress(MoveProgress {
        active: true,
        stage: "Удаление старой папки…".into(),
        pct: 96.0,
        files_done: total_files,
        files_total: total_files,
        bytes_done: total_bytes,
        bytes_total: total_bytes,
        speed_mbps: 0.0,
        current_file: String::new(),
    });

    let warning = match remove_dir_all_with_retries(&src_clean, 4) {
        Ok(()) => String::new(),
        Err(rm_err) => format!(
            "Файлы перенесены и проверены, но старую папку не удалось удалить целиком ({}). Удалите её вручную: {}",
            rm_err, src_str
        ),
    };

    on_progress(MoveProgress {
        active: false,
        stage: "Готово".into(),
        pct: 100.0,
        files_done: total_files,
        files_total: total_files,
        bytes_done: total_bytes,
        bytes_total: total_bytes,
        speed_mbps: 0.0,
        current_file: String::new(),
    });

    let message = if warning.is_empty() {
        format!(
            "Перенесено {} ({} файлов), проверено SHA-256. Старая папка удалена.",
            format_bytes_ru(total_bytes),
            total_files
        )
    } else {
        warning.clone()
    };

    Ok(MoveResult {
        ok: true,
        old_dir: src_str,
        new_dir: dst_str,
        mode: "verified_move".into(),
        files_moved: total_files,
        bytes_moved: total_bytes,
        duration_ms: started.elapsed().as_millis() as u64,
        warning,
        message,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn mk_tmp(label: &str) -> PathBuf {
        let p = std::env::temp_dir().join(format!("cm-move-test-{}-{}", label, uuid::Uuid::new_v4().simple()));
        fs::create_dir_all(&p).unwrap();
        p
    }

    #[test]
    fn validates_same_child_root_and_non_empty_targets() {
        let root = mk_tmp("val");
        let src = root.join("src");
        let nested = src.join("sub");
        let nonempty = root.join("nonempty");
        fs::create_dir_all(&nested).unwrap();
        fs::create_dir_all(&nonempty).unwrap();
        fs::write(nonempty.join("keep.txt"), b"hello").unwrap();

        assert!(validate_move_paths(&src, &src).is_err());
        assert!(validate_move_paths(&src, &nested).is_err());
        assert!(validate_move_paths(&src, &nonempty).is_err());
        if cfg!(windows) {
            assert!(validate_move_paths(&src, Path::new(r"C:\")).is_err());
            assert!(validate_move_paths(&src, Path::new(r"C:\Windows")).is_err());
        }
        let (suggested, flag) = normalize_picked_move_target(&nonempty);
        assert!(flag);
        assert_eq!(suggested, nonempty.join("CopiMine"));
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn same_drive_rename_moves_all_files_and_deletes_source() {
        let root = mk_tmp("rename");
        let src = root.join("old_mc");
        let dst = root.join("new_mc");
        fs::create_dir_all(src.join("mods")).unwrap();
        fs::write(src.join("mods").join("CopiMine.jar"), b"jar-payload-12345").unwrap();
        fs::write(src.join("options.txt"), b"lang:ru_ru\n").unwrap();

        let mut saved = String::new();
        let res = execute_game_move(&src, &dst, false, |p| {
            saved = p.to_string();
            Ok(())
        }, |_| {}).unwrap();

        assert_eq!(res.mode, "rename");
        assert!(!src.exists(), "source folder MUST be deleted on true move");
        assert!(dst.join("mods").join("CopiMine.jar").is_file());
        assert_eq!(fs::read(dst.join("options.txt")).unwrap(), b"lang:ru_ru\n");
        assert_eq!(resolve_normalized(Path::new(&saved)), resolve_normalized(&dst));
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn staged_verified_move_copies_verifies_updates_config_and_deletes_source() {
        let root = mk_tmp("staged");
        let src = root.join("old_mc");
        let dst = root.join("new_mc");
        fs::create_dir_all(src.join("saves").join("world")).unwrap();
        fs::create_dir_all(src.join("empty_dir")).unwrap();
        let payload = vec![42u8; 512 * 1024 + 17];
        fs::write(src.join("saves").join("world").join("level.dat"), &payload).unwrap();
        fs::write(src.join("options.txt"), b"fov:1.0\n").unwrap();

        let mut seen_stages = Vec::new();
        let mut saved = String::new();
        let res = execute_game_move(&src, &dst, true, |p| {
            saved = p.to_string();
            Ok(())
        }, |pr| {
            seen_stages.push(pr.stage);
        }).unwrap();

        assert_eq!(res.mode, "verified_move");
        assert_eq!(res.files_moved, 2);
        assert!(res.warning.is_empty(), "unexpected warning: {}", res.warning);
        assert!(!src.exists(), "old source MUST be completely deleted after verified move");
        assert_eq!(fs::read(dst.join("saves").join("world").join("level.dat")).unwrap(), payload);
        assert!(dst.join("empty_dir").is_dir());
        assert_eq!(resolve_normalized(Path::new(&saved)), resolve_normalized(&dst));
        assert!(seen_stages.iter().any(|s| s.contains("SHA-256")));
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn rollback_keeps_source_untouched_when_settings_write_fails() {
        let root = mk_tmp("rb");
        let src = root.join("old_mc");
        let dst = root.join("new_mc");
        fs::create_dir_all(src.join("mods")).unwrap();
        fs::write(src.join("mods").join("a.jar"), b"keep-me").unwrap();

        // Test both atomic rename rollback and staged rollback!
        let err1 = execute_game_move(&src, &dst, false, |_| Err("disk full".into()), |_| {});
        assert!(err1.is_err());
        assert!(src.join("mods").join("a.jar").is_file(), "source must survive rename rollback");
        assert!(!dst.exists(), "destination must not remain after rollback");

        let err2 = execute_game_move(&src, &dst, true, |_| Err("perm denied".into()), |_| {});
        assert!(err2.is_err());
        assert!(src.join("mods").join("a.jar").is_file(), "source must survive staged rollback");
        assert!(!dst.exists(), "destination must not remain after staged rollback");
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn empty_or_missing_source_updates_config_cleanly() {
        let root = mk_tmp("empty");
        let src = root.join("does_not_exist");
        let dst = root.join("fresh_mc");
        let mut saved = String::new();
        let res = execute_game_move(&src, &dst, false, |p| {
            saved = p.to_string();
            Ok(())
        }, |_| {}).unwrap();
        assert_eq!(res.mode, "empty");
        assert!(dst.is_dir());
        assert_eq!(resolve_normalized(Path::new(&saved)), resolve_normalized(&dst));
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn install_dir_preview_detects_moved_install_and_suggests_subfolder_for_generic_dirs() {
        let root = mk_tmp("inst");
        // 1. Non-empty generic folder -> suggests <folder>\CopiMine
        let generic = root.join("MyGames");
        fs::create_dir_all(&generic).unwrap();
        fs::write(generic.join("other.txt"), b"x").unwrap();
        let p1 = preview_install_dir(&generic);
        assert!(p1.ok);
        assert!(p1.suggested_subfolder);
        assert!(!p1.existing_install);
        assert!(p1.path.ends_with("CopiMine"));

        // 2. Folder containing an existing moved CopiMine installation -> reuses directly!
        let moved = root.join("CustomMC");
        fs::create_dir_all(moved.join("mods")).unwrap();
        fs::write(moved.join("mods").join("CopiMine-R130-26.4.jar"), b"jar").unwrap();
        let p2 = preview_install_dir(&moved);
        assert!(p2.ok);
        assert!(p2.existing_install);
        assert!(!p2.suggested_subfolder);
        assert_eq!(p2.required_bytes, 0);
        assert_eq!(resolve_normalized(Path::new(&p2.path)), resolve_normalized(&moved));
        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn typed_preview_leaves_no_folders_and_rejects_file_parents() {
        let root = mk_tmp("preview");
        let preview = |p: PathBuf| preview_install_dir_raw(&p.to_string_lossy(), false);
        assert!(preview(root.join("Игры на диске").join("Сборка")).ok);
        assert!(!root.join("Игры на диске").exists());
        assert!(!preview(root.join("a").join("..").join("b")).ok);
        fs::write(root.join("file"), b"keep").unwrap();
        assert!(!preview(root.join("file").join("child")).ok);
        #[cfg(windows)]
        for bad in ["NUL.txt", "name.", "xx:yy", "COM1"] {
            assert!(!preview(root.join(bad)).ok);
        }
        assert_eq!(fs::read_dir(&root).unwrap().count(), 1);
        fs::remove_dir_all(root).unwrap();
    }

    #[test]
    fn v2027_default_dir_is_on_c_and_typed_path_handles_quotes_and_validation() {
        let def = crate::config::default_game_dir();
        let def_str = def.to_string_lossy();
        assert!(
            def_str.to_ascii_lowercase().ends_with("copimine\\game") || def_str.to_ascii_lowercase().ends_with("copimine/game"),
            "default_game_dir should stay in local_data_dir/Game on C:, got: {}",
            def_str
        );

        let root = mk_tmp("typed");
        let target = root.join("CustomTypedDir");
        // Surrounding quotes from Windows "Copy as path" must be stripped cleanly
        let quoted = format!("  \"{}\"  ", target.to_string_lossy());
        let p_ok = preview_install_dir_raw(&quoted, false);
        assert!(p_ok.ok, "quoted absolute path must validate: {}", p_ok.error);
        assert!(!p_ok.suggested_subfolder, "typed path must stay verbatim while typing");
        assert_eq!(resolve_normalized(Path::new(&p_ok.path)), resolve_normalized(&target));

        // Relative or empty paths must be rejected clearly
        let p_rel = preview_install_dir_raw("Games\\CopiMine", false);
        assert!(!p_rel.ok);
        let p_empty = preview_install_dir_raw("   ", false);
        assert!(!p_empty.ok);

        // Forbidden root must be rejected
        #[cfg(windows)]
        {
            let p_root = preview_install_dir_raw("C:\\", false);
            assert!(!p_root.ok);
        }
        let _ = fs::remove_dir_all(&root);
    }
}
