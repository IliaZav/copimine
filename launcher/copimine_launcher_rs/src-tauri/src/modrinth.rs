use crate::anticheat::{inspect_mod_jar, is_blacklisted_text};
use crate::api::ApiClient;
use crate::config::TARGET_MC_VERSION;
use crate::console::DevConsole;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha512};
use std::collections::{HashMap, HashSet, VecDeque};
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};
use zip::ZipArchive;

const ARMOR_CONFIG: &str = "shadowhunter22s-config-library";
const ARMOR_PROJECT: &str = "vDRbR4L9";
const ARMOR_VERSION: &str = "JZ83qfHv";

const IGNORED_RUNTIME_MODS: &[&str] = &[
    "fabricloader",
    "minecraft",
    "java",
    "mixinextras",
    "fabric-loader",
];

fn mod_id_to_modrinth_alias(mod_id: &str) -> Option<&'static str> {
    match mod_id.to_ascii_lowercase().as_str() {
        "yet_another_config_lib_v3" | "yet-another-config-lib" | "yacl" => Some("1eAoo2KR"),
        "fabric" | "fabric-api" => Some("P7dR8mSH"),
        "fabric-language-kotlin" => Some("Ha28R6CL"),
        "cloth-config" | "cloth-config2" => Some("9s6osm5g"),
        "architectury" | "architectury-api" => Some("lhGA9TYQ"),
        "modmenu" => Some("mOgUt4GM"),
        "forgeconfigapiport" => Some("ohNO6lps"),
        "owo" | "owo-lib" => Some("ccKDOlHs"),
        "midnightlib" => Some("codAaoxh"),
        "cardinal-components" | "cardinal-components-api" => Some("K01OU20C"),
        "geckolib" => Some("8BmcQJ2H"),
        "trinkets" => Some("5aaWibi9"),
        "placeholder-api" => Some("eXts2L7r"),
        _ => None,
    }
}

fn is_ignored_runtime_dep(dep_id: &str) -> bool {
    let low = dep_id.to_ascii_lowercase();
    IGNORED_RUNTIME_MODS.iter().any(|x| *x == low)
}

fn read_fmj_from_archive<R: Read + std::io::Seek>(
    archive: &mut ZipArchive<R>,
    provided: &mut HashSet<String>,
    depends: Option<&mut HashSet<String>>,
    depth: u8,
) {
    let mut nested_paths: Vec<String> = Vec::new();
    let fmj_text = match archive.by_name("fabric.mod.json") {
        Ok(entry) => {
            let mut txt = String::new();
            if entry.take(256 * 1024).read_to_string(&mut txt).is_ok() {
                Some(txt)
            } else {
                None
            }
        }
        Err(_) => None,
    };

    if let Some(txt) = fmj_text {
        if let Ok(v) = serde_json::from_str::<serde_json::Value>(&txt) {
            if let Some(id) = v.get("id").and_then(|x| x.as_str()) {
                let id_low = id.trim().to_ascii_lowercase();
                if !id_low.is_empty() {
                    if id_low == "fabric-api" {
                        provided.insert("fabric".into());
                    }
                    provided.insert(id_low);
                }
            }
            if let Some(arr) = v.get("provides").and_then(|x| x.as_array()) {
                for item in arr {
                    if let Some(p) = item.as_str() {
                        let pl = p.trim().to_ascii_lowercase();
                        if !pl.is_empty() {
                            provided.insert(pl);
                        }
                    }
                }
            }
            if let Some(deps_out) = depends {
                // Armor Indicator 13.0.1 uses a Modrinth version ID in recommends.
                // Other recommendations stay optional and never trigger auto-install.
                if v["id"].as_str() == Some("armor-indicator")
                    && v["recommends"].get(ARMOR_CONFIG).is_some()
                {
                    deps_out.insert(ARMOR_CONFIG.into());
                }
                if let Some(map) = v.get("depends").and_then(|x| x.as_object()) {
                    for k in map.keys() {
                        let kl = k.trim().to_ascii_lowercase();
                        if !kl.is_empty() && !is_ignored_runtime_dep(&kl) {
                            deps_out.insert(kl);
                        }
                    }
                }
            }
            if depth < 2 {
                if let Some(jars) = v.get("jars").and_then(|x| x.as_array()) {
                    for j in jars.iter().take(128) {
                        if let Some(fp) = j.get("file").and_then(|x| x.as_str()) {
                            nested_paths.push(fp.to_string());
                        }
                    }
                }
            }
        }
    }

    if depth < 2 {
        for np in nested_paths {
            let buf = match archive.by_name(&np) {
                Ok(entry) => {
                    let mut b = Vec::new();
                    if entry.take(16 * 1024 * 1024).read_to_end(&mut b).is_ok() {
                        Some(b)
                    } else {
                        None
                    }
                }
                Err(_) => None,
            };
            if let Some(bytes) = buf {
                if let Ok(mut nested) = ZipArchive::new(std::io::Cursor::new(bytes)) {
                    read_fmj_from_archive(&mut nested, provided, None, depth + 1);
                }
            }
        }
    }
}

/// Reads mod `id`, `provides`, nested `META-INF/jars/*.jar` IDs, and top-level `depends` keys.
pub fn read_mod_meta(path: &Path) -> (HashSet<String>, HashSet<String>) {
    let mut provided = HashSet::new();
    let mut depends = HashSet::new();
    let Ok(f) = fs::File::open(path) else {
        return (provided, depends);
    };
    let Ok(mut archive) = ZipArchive::new(f) else {
        return (provided, depends);
    };
    read_fmj_from_archive(&mut archive, &mut provided, Some(&mut depends), 0);
    (provided, depends)
}

fn scan_installed_mod_graph(mods_dir: &Path) -> (HashSet<String>, HashSet<String>, Vec<(PathBuf, HashSet<String>)>) {
    let mut all_provided: HashSet<String> = HashSet::new();
    let mut all_depends: HashSet<String> = HashSet::new();
    let mut user_jars: Vec<(PathBuf, HashSet<String>)> = Vec::new();

    if let Ok(entries) = fs::read_dir(mods_dir) {
        for ent in entries.flatten() {
            let p = ent.path();
            if !p.is_file() {
                continue;
            }
            let ext_low = p.extension().and_then(|x| x.to_str()).unwrap_or("").to_ascii_lowercase();
            if ext_low != "jar" {
                continue;
            }
            let fname = p.file_name().and_then(|x| x.to_str()).unwrap_or("");
            let (prov, deps) = read_mod_meta(&p);
            all_provided.extend(prov);
            all_depends.extend(deps.clone());
            // Server-managed core jars don't need Modrinth dependency lookups
            if !fname.starts_with("CopiMine-") && !fname.starts_with("voicechat-") && !deps.is_empty() {
                user_jars.push((p, deps));
            }
        }
    }
    (all_provided, all_depends, user_jars)
}

fn is_single_safe_filename(filename: &str) -> bool {
    let mut comps = std::path::Path::new(filename).components();
    let single_normal = matches!((comps.next(), comps.next()), (Some(std::path::Component::Normal(_)), None));
    single_normal
        && !filename.contains(':')
        && !filename.contains('/')
        && !filename.contains('\\')
        && !filename.contains('\0')
}

fn version_supports_fabric_mc(v: &serde_json::Value) -> bool {
    let loader_ok = v
        .get("loaders")
        .and_then(|l| l.as_array())
        .map(|arr| arr.iter().any(|x| x.as_str() == Some("fabric")))
        .unwrap_or(true);
    let mc_ok = v
        .get("game_versions")
        .and_then(|gv| gv.as_array())
        .map(|arr| arr.iter().any(|x| x.as_str() == Some(TARGET_MC_VERSION)))
        .unwrap_or(false);
    loader_ok && mc_ok
}

async fn fetch_modrinth_version_by_id(
    api: &ApiClient,
    version_id: &str,
) -> Option<serde_json::Value> {
    let url = format!("https://api.modrinth.com/v2/version/{}", urlencoding::encode(version_id));
    let resp = api
        .http()
        .get(&url)
        .header("User-Agent", "CopiMineLauncher/2.0 (copimine.ru)")
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let v: serde_json::Value = resp.json().await.ok()?;
    if version_supports_fabric_mc(&v) {
        Some(v)
    } else {
        None
    }
}

async fn fetch_modrinth_best_version(
    api: &ApiClient,
    project_id_or_slug: &str,
    ptype: &str,
) -> Result<Option<serde_json::Value>, String> {
    let qs = if ptype == "mod" || ptype == "modpack" {
        format!(
            "?loaders={}&game_versions={}",
            urlencoding::encode("[\"fabric\"]"),
            urlencoding::encode(&format!("[\"{}\"]", TARGET_MC_VERSION))
        )
    } else {
        String::new()
    };
    let ver_url = format!(
        "https://api.modrinth.com/v2/project/{}/version{}",
        urlencoding::encode(project_id_or_slug),
        qs
    );
    let resp = api
        .http()
        .get(&ver_url)
        .header("User-Agent", "CopiMineLauncher/2.0 (copimine.ru)")
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if resp.status().as_u16() == 404 {
        return Ok(None);
    }
    if !resp.status().is_success() {
        return Err(format!("Modrinth HTTP {} для {}", resp.status(), project_id_or_slug));
    }
    let mut versions: Vec<serde_json::Value> = resp.json().await.map_err(|e| e.to_string())?;
    if versions.is_empty() && ptype != "mod" {
        // Fallback for shaders/resourcepacks without exact MC tag
        let fallback_url = format!(
            "https://api.modrinth.com/v2/project/{}/version",
            urlencoding::encode(project_id_or_slug)
        );
        if let Ok(fr) = api
            .http()
            .get(&fallback_url)
            .header("User-Agent", "CopiMineLauncher/2.0 (copimine.ru)")
            .send()
            .await
        {
            if fr.status().is_success() {
                if let Ok(fv) = fr.json::<Vec<serde_json::Value>>().await {
                    versions = fv;
                }
            }
        }
    }
    if versions.is_empty() {
        return Ok(None);
    }
    let chosen = versions
        .iter()
        .find(|v| {
            v.get("game_versions")
                .and_then(|gv| gv.as_array())
                .map(|arr| arr.iter().any(|x| x.as_str() == Some(TARGET_MC_VERSION)))
                .unwrap_or(false)
        })
        .or_else(|| if ptype == "mod" { None } else { versions.first() })
        .cloned();
    Ok(chosen)
}

async fn download_and_commit_version(
    api: &ApiClient,
    dest_dir: &Path,
    console: &DevConsole,
    project_id: &str,
    ptype: &str,
    chosen: &serde_json::Value,
    required_mod_id: Option<&str>,
    is_dep: bool,
) -> Result<(String, u64, HashSet<String>), String> {
    let file_obj = chosen
        .get("files")
        .and_then(|f| f.as_array())
        .and_then(|arr| {
            arr.iter()
                .find(|f| f.get("primary").and_then(|x| x.as_bool()) == Some(true))
                .or_else(|| arr.first())
        })
        .ok_or_else(|| "У версии нет файла для загрузки.".to_string())?;

    let filename = file_obj
        .get("filename")
        .and_then(|x| x.as_str())
        .ok_or_else(|| "Некорректное имя файла.".to_string())?;
    let dl_url = file_obj
        .get("url")
        .and_then(|x| x.as_str())
        .ok_or_else(|| "Отсутствует ссылка на скачивание.".to_string())?;
    let expected_sha512 = file_obj
        .get("hashes")
        .and_then(|h| h.get("sha512"))
        .and_then(|x| x.as_str())
        .unwrap_or("");

    if let Some(hit) = is_blacklisted_text(filename) {
        return Err(format!("Загрузка отклонена античитом ({}).", hit));
    }
    if !is_single_safe_filename(filename) {
        return Err("Недопустимое имя файла.".into());
    }

    fs::create_dir_all(dest_dir).map_err(|e| e.to_string())?;
    let dest_path = dest_dir.join(filename);
    if dest_path.is_file() && ptype == "mod" {
        let (prov, _) = read_mod_meta(&dest_path);
        if required_mod_id.map(|id| prov.contains(&id.to_ascii_lowercase())).unwrap_or(true) {
            return Ok((filename.to_string(), fs::metadata(&dest_path).map(|m| m.len()).unwrap_or(0), prov));
        }
    }

    let tmp_path = crate::api::safe_download_temp_path(&dest_path);
    let label = if is_dep { "библиотека" } else { ptype };
    console.info("library", format!("Установка ({}): {}", label, filename));
    let (bytes, _s256, _s1) = api
        .download_file(dl_url, &tmp_path, "", "", |_dl, _tot, mbps, pct| {
            console.emit_event(
                "library_progress",
                serde_json::json!({
                    "projectId": project_id,
                    "filename": filename,
                    "pct": pct,
                    "speedMbps": mbps,
                    "isDependency": is_dep,
                }),
            );
        })
        .await?;

    if !expected_sha512.is_empty() {
        let actual_512 = sha512_file(&tmp_path).map_err(|e| {
            let _ = fs::remove_file(&tmp_path);
            e.to_string()
        })?;
        if actual_512 != expected_sha512.to_ascii_lowercase() {
            let _ = fs::remove_file(&tmp_path);
            return Err("Библиотека скачалась с ошибкой и была удалена. Попробуйте ещё раз.".into());
        }
    }

    let provided = if ptype == "mod" {
        if let Some(reason) = inspect_mod_jar(&tmp_path) {
            let _ = fs::remove_file(&tmp_path);
            console.anticheat(format!("Библиотека отклонила файл {} ({})", filename, reason));
            return Err(format!("Файл отклонён античитом: {}", reason));
        }
        let (prov, _) = read_mod_meta(&tmp_path);
        if let Some(req_id) = required_mod_id {
            if !prov.contains(&req_id.to_ascii_lowercase()) {
                let _ = fs::remove_file(&tmp_path);
                return Err(format!("Файл {} не содержит мод {}", filename, req_id));
            }
        }
        prov
    } else if ptype == "resourcepack" {
        if let Some((reason, _sev)) = crate::anticheat::inspect_resourcepack(&tmp_path) {
            let _ = fs::remove_file(&tmp_path);
            console.anticheat(format!("Библиотека отклонила ресурспак {} ({})", filename, reason));
            return Err(format!("Файл отклонён античитом: {}", reason));
        }
        HashSet::new()
    } else {
        HashSet::new()
    };

    fs::rename(&tmp_path, &dest_path).map_err(|e| {
        let _ = fs::remove_file(&tmp_path);
        e.to_string()
    })?;
    console.info("library", format!("Установлено ({}): {} ({} байт)", label, filename, bytes));
    Ok((filename.to_string(), bytes, provided))
}

fn required_deps_from_version(v: &serde_json::Value) -> Vec<(String, Option<String>)> {
    let mut out = Vec::new();
    if let Some(arr) = v.get("dependencies").and_then(|x| x.as_array()) {
        for d in arr {
            if d.get("dependency_type").and_then(|x| x.as_str()) != Some("required") {
                continue;
            }
            let pid = d.get("project_id").and_then(|x| x.as_str()).unwrap_or("").trim();
            let vid = d
                .get("version_id")
                .and_then(|x| x.as_str())
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty());
            if !pid.is_empty() || vid.is_some() {
                out.push((pid.to_string(), vid));
            }
        }
    }
    out
}

/// Recursively resolves and installs required Fabric dependencies declared on Modrinth.
async fn install_required_deps_bfs(
    api: &ApiClient,
    mods_dir: &Path,
    console: &DevConsole,
    initial_deps: Vec<(String, Option<String>)>,
    visited_projects: &mut HashSet<String>,
    provided_ids: &mut HashSet<String>,
) -> Vec<String> {
    const MAX_DEPS: usize = 16;
    const MAX_DEPTH: u8 = 4;
    let mut queue: VecDeque<(String, Option<String>, u8)> = VecDeque::new();
    for (pid, vid) in initial_deps {
        queue.push_back((pid, vid, 1));
    }
    let mut installed_files: Vec<String> = Vec::new();

    while let Some((pid, vid, depth)) = queue.pop_front() {
        if installed_files.len() >= MAX_DEPS || depth > MAX_DEPTH {
            break;
        }
        let visit_key = if !pid.is_empty() {
            pid.to_ascii_lowercase()
        } else {
            format!("ver:{}", vid.as_deref().unwrap_or(""))
        };
        if !visited_projects.insert(visit_key) {
            continue;
        }

        // Fast skip when well-known project ID is already provided by an installed JAR
        let already_mod_id = match pid.as_str() {
            "P7dR8mSH" => Some("fabric-api"),
            "1eAoo2KR" => Some("yet_another_config_lib_v3"),
            "Ha28R6CL" => Some("fabric-language-kotlin"),
            "mOgUt4GM" => Some("modmenu"),
            _ => None,
        };
        if let Some(mid) = already_mod_id {
            if provided_ids.contains(mid) {
                continue;
            }
        }

        let dep_ver = if let Some(ref v_id) = vid {
            match fetch_modrinth_version_by_id(api, v_id).await {
                Some(v) => Some(v),
                None if !pid.is_empty() => fetch_modrinth_best_version(api, &pid, "mod").await.ok().flatten(),
                None => None,
            }
        } else if !pid.is_empty() {
            fetch_modrinth_best_version(api, &pid, "mod").await.ok().flatten()
        } else {
            None
        };

        let Some(chosen) = dep_ver else {
            // Skip dependencies without a Fabric build for TARGET_MC_VERSION (e.g. KotlinLangForge)
            console.info("library", format!("Пропуск зависимости {} (нет Fabric {})", pid, TARGET_MC_VERSION));
            continue;
        };

        let dep_pid = chosen
            .get("project_id")
            .and_then(|x| x.as_str())
            .unwrap_or(&pid)
            .to_string();
        if !dep_pid.is_empty() {
            visited_projects.insert(dep_pid.to_ascii_lowercase());
        }

        // Check if this dependency's filename is already present in mods/
        let dep_fname = chosen
            .get("files")
            .and_then(|f| f.as_array())
            .and_then(|arr| arr.iter().find(|f| f.get("primary").and_then(|x| x.as_bool()) == Some(true)).or_else(|| arr.first()))
            .and_then(|f| f.get("filename"))
            .and_then(|x| x.as_str())
            .unwrap_or("");
        if !dep_fname.is_empty() && is_single_safe_filename(dep_fname) && mods_dir.join(dep_fname).is_file() {
            let (prov, _) = read_mod_meta(&mods_dir.join(dep_fname));
            provided_ids.extend(prov);
            continue;
        }

        match download_and_commit_version(api, mods_dir, console, &dep_pid, "mod", &chosen, None, true).await {
            Ok((fname, _bytes, prov)) => {
                provided_ids.extend(prov);
                installed_files.push(fname);
                let sub = required_deps_from_version(&chosen);
                for (sp, sv) in sub {
                    queue.push_back((sp, sv, depth + 1));
                }
            }
            Err(err) => {
                console.warn("library", format!("Не удалось поставить зависимость {}: {}", dep_pid, err));
            }
        }
    }

    installed_files
}

async fn resolve_mod_id_fallback(
    api: &ApiClient,
    mods_dir: &Path,
    console: &DevConsole,
    dep_id: &str,
    visited_projects: &mut HashSet<String>,
    provided_ids: &mut HashSet<String>,
) -> Option<Vec<String>> {
    if dep_id == ARMOR_CONFIG {
        let version = fetch_modrinth_version_by_id(api, ARMOR_VERSION).await?;
        if version["project_id"].as_str() != Some(ARMOR_PROJECT)
            || version["id"].as_str() != Some(ARMOR_VERSION)
            || !version["files"].as_array()?.iter().find(|f| f["primary"] == true)?
                ["hashes"]["sha512"].as_str()?.eq_ignore_ascii_case(
                    "7b99497b512dafd2567a7f38142aa805e02c386d55d4533a76aea88eb2b80e76bfc78ec904fece665268eddd01f257d8e7165ea98d14adb626f6c26cc749cd56"
                ) {
            return None;
        }
        let (file, _, provided) = download_and_commit_version(
            api, mods_dir, console, ARMOR_PROJECT, "mod", &version, Some(ARMOR_CONFIG), true,
        ).await.ok()?;
        provided_ids.extend(provided);
        visited_projects.insert(ARMOR_PROJECT.to_ascii_lowercase());
        return Some(vec![file]);
    }
    let mut candidates: Vec<String> = Vec::new();
    if let Some(alias) = mod_id_to_modrinth_alias(dep_id) {
        candidates.push(alias.to_string());
    }
    candidates.push(dep_id.to_string());
    let dashed = dep_id.replace('_', "-");
    if dashed != dep_id {
        candidates.push(dashed);
    }

    for cand in candidates {
        if let Ok(Some(chosen)) = fetch_modrinth_best_version(api, &cand, "mod").await {
            let pid = chosen.get("project_id").and_then(|x| x.as_str()).unwrap_or(&cand).to_string();
            if let Ok((fname, _b, prov)) =
                download_and_commit_version(api, mods_dir, console, &pid, "mod", &chosen, Some(dep_id), true).await
            {
                provided_ids.extend(prov);
                visited_projects.insert(pid.to_ascii_lowercase());
                let mut added = vec![fname];
                let sub = required_deps_from_version(&chosen);
                if !sub.is_empty() {
                    added.extend(install_required_deps_bfs(api, mods_dir, console, sub, visited_projects, provided_ids).await);
                }
                return Some(added);
            }
        }
    }

    // Last resort: search Modrinth for Fabric + TARGET_MC_VERSION and verify fabric.mod.json matches dep_id
    let facets_json = serde_json::to_string(&vec![
        vec!["project_type:mod".to_string()],
        vec!["categories:fabric".to_string()],
        vec![format!("versions:{}", TARGET_MC_VERSION)],
    ])
    .unwrap_or_else(|_| "[]".into());
    let url = format!(
        "https://api.modrinth.com/v2/search?query={}&limit=4&facets={}",
        urlencoding::encode(dep_id),
        urlencoding::encode(&facets_json)
    );
    let resp = api
        .http()
        .get(&url)
        .header("User-Agent", "CopiMineLauncher/2.0 (copimine.ru)")
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let data: serde_json::Value = resp.json().await.ok()?;
    let hits = data.get("hits").and_then(|x| x.as_array())?;
    for h in hits {
        let Some(pid) = h.get("project_id").and_then(|x| x.as_str()) else {
            continue;
        };
        if let Ok(Some(chosen)) = fetch_modrinth_best_version(api, pid, "mod").await {
            if let Ok((fname, _b, prov)) =
                download_and_commit_version(api, mods_dir, console, pid, "mod", &chosen, Some(dep_id), true).await
            {
                provided_ids.extend(prov);
                visited_projects.insert(pid.to_ascii_lowercase());
                let mut added = vec![fname];
                let sub = required_deps_from_version(&chosen);
                if !sub.is_empty() {
                    added.extend(install_required_deps_bfs(api, mods_dir, console, sub, visited_projects, provided_ids).await);
                }
                return Some(added);
            }
        }
    }
    None
}

/// Checks already-installed user mods in `mods/` for missing required Fabric libraries and installs them.
pub async fn ensure_missing_dependencies(
    api: &ApiClient,
    game_dir: &Path,
    console: &DevConsole,
) -> Result<Vec<String>, String> {
    let mods_dir = game_dir.join("mods");
    if !mods_dir.is_dir() {
        return Ok(Vec::new());
    }
    let (mut provided_ids, all_depends, user_jars) = scan_installed_mod_graph(&mods_dir);
    let initial_missing: Vec<String> = all_depends
        .iter()
        .filter(|d| !provided_ids.contains(*d))
        .cloned()
        .collect();
    if initial_missing.is_empty() {
        return Ok(Vec::new());
    }

    console.info(
        "library",
        format!("Не хватает библиотек для модов: {}", initial_missing.join(", ")),
    );

    let mut installed_all: Vec<String> = Vec::new();
    let mut visited_projects: HashSet<String> = HashSet::new();

    // 1. Batch-lookup installed user JARs with missing deps via Modrinth SHA-512 hash API (exact deps!)
    let mut sha_to_lookup: Vec<String> = Vec::new();
    for (jar_path, deps) in &user_jars {
        if deps.iter().any(|d| !provided_ids.contains(d)) {
            if let Ok(h) = sha512_file(jar_path) {
                sha_to_lookup.push(h);
            }
        }
    }
    if !sha_to_lookup.is_empty() {
        let body = serde_json::json!({
            "hashes": sha_to_lookup,
            "algorithm": "sha512",
        });
        if let Ok(resp) = api
            .http()
            .post("https://api.modrinth.com/v2/version_files")
            .header("User-Agent", "CopiMineLauncher/2.0 (copimine.ru)")
            .json(&body)
            .send()
            .await
        {
            if resp.status().is_success() {
                if let Ok(map) = resp.json::<serde_json::Map<String, serde_json::Value>>().await {
                    let mut dep_queue: Vec<(String, Option<String>)> = Vec::new();
                    for (_hash, ver_json) in map {
                        if let Some(pid) = ver_json.get("project_id").and_then(|x| x.as_str()) {
                            visited_projects.insert(pid.to_ascii_lowercase());
                        }
                        dep_queue.extend(required_deps_from_version(&ver_json));
                    }
                    if !dep_queue.is_empty() {
                        installed_all.extend(
                            install_required_deps_bfs(
                                api,
                                &mods_dir,
                                console,
                                dep_queue,
                                &mut visited_projects,
                                &mut provided_ids,
                            )
                            .await,
                        );
                    }
                }
            }
        }
    }

    // 2. Fallback alias / slug / search resolution for any dependency still missing (e.g., manual JARs)
    let still_missing: Vec<String> = all_depends
        .iter()
        .filter(|d| !provided_ids.contains(*d))
        .cloned()
        .collect();
    for dep_id in still_missing {
        if provided_ids.contains(&dep_id) {
            continue;
        }
        if let Some(added) = resolve_mod_id_fallback(
            api,
            &mods_dir,
            console,
            &dep_id,
            &mut visited_projects,
            &mut provided_ids,
        )
        .await
        {
            installed_all.extend(added);
        } else {
            console.warn(
                "library",
                format!("Не удалось найти библиотеку {} для Fabric {}", dep_id, TARGET_MC_VERSION),
            );
        }
    }

    if all_depends.contains(ARMOR_CONFIG) && !provided_ids.contains(ARMOR_CONFIG) {
        return Err("Не удалось получить библиотеку Armor Indicator. Проверим её при следующем запуске.".into());
    }
    Ok(installed_all)
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LibraryItem {
    pub id: String,
    pub slug: String,
    pub source: String,
    pub title: String,
    pub description: String,
    pub author: String,
    pub icon_url: String,
    pub downloads: u64,
    pub project_type: String,
    pub installed_file: Option<String>,
    pub blocked: bool,
    pub blocked_reason: String,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct InstalledItem {
    pub project_type: String,
    pub filename: String,
    pub size_bytes: u64,
    pub display_name: Option<String>,
    pub icon_data_url: Option<String>,
    pub icon_url: Option<String>,
    pub project_id: Option<String>,
    pub slug: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct InstalledMetaCacheEntry {
    size_bytes: u64,
    mtime_ms: u64,
    sha512: String,
    #[serde(default)]
    project_id: Option<String>,
    #[serde(default)]
    slug: Option<String>,
    #[serde(default)]
    display_name: Option<String>,
    #[serde(default)]
    icon_url: Option<String>,
    #[serde(default)]
    checked_at_unix: u64,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
struct InstalledMetaCache {
    #[serde(default)]
    entries: HashMap<String, InstalledMetaCacheEntry>,
}

const ALL_PROJECT_TYPES: &[&str] = &["mod", "shader", "resourcepack", "modpack"];
const MISS_RECHECK_SECS: u64 = 7 * 24 * 3600;

fn now_unix_secs() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

fn file_mtime_ms(meta: &fs::Metadata) -> u64 {
    meta.modified()
        .ok()
        .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

fn installed_cache_path() -> PathBuf {
    crate::config::app_data_dir().join("installed_meta_cache.json")
}

fn load_installed_cache() -> InstalledMetaCache {
    let p = installed_cache_path();
    fs::read_to_string(p)
        .ok()
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default()
}

fn save_installed_cache(cache: &InstalledMetaCache) {
    let p = installed_cache_path();
    if let Some(parent) = p.parent() {
        let _ = fs::create_dir_all(parent);
    }
    if let Ok(json) = serde_json::to_string_pretty(cache) {
        let tmp = p.with_extension("json.tmp");
        if fs::write(&tmp, json).is_ok() {
            let _ = fs::rename(&tmp, &p);
        }
    }
}

fn cache_key(ptype: &str, filename: &str) -> String {
    format!("{}/{}", ptype, filename)
}

fn normalize_alnum(s: &str) -> String {
    s.chars()
        .filter(|c| c.is_ascii_alphanumeric())
        .map(|c| c.to_ascii_lowercase())
        .collect()
}

pub fn folder_for_type(game_dir: &Path, project_type: &str) -> PathBuf {
    match project_type {
        "shader" => game_dir.join("shaderpacks"),
        "resourcepack" => game_dir.join("resourcepacks"),
        "modpack" => game_dir.join("modpacks"),
        _ => game_dir.join("mods"),
    }
}

fn sha512_file(path: &Path) -> std::io::Result<String> {
    use std::io::Read;
    let mut f = fs::File::open(path)?;
    let mut hasher = Sha512::new();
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

pub async fn search_modrinth(
    api: &ApiClient,
    game_dir: &Path,
    project_type: &str,
    query: &str,
    offset: u32,
    curseforge_key: &str,
) -> Result<serde_json::Value, String> {
    let ptype = match project_type {
        "shader" | "resourcepack" | "modpack" | "mod" => project_type,
        _ => "mod",
    };

    let mut facets: Vec<Vec<String>> = vec![vec![format!("project_type:{}", ptype)]];
    if ptype == "mod" || ptype == "modpack" {
        facets.push(vec!["categories:fabric".to_string()]);
    }
    // Note: some shaders/resourcepacks aren't tagged 26.4 yet, so filter by game version primarily for mods
    if ptype == "mod" {
        facets.push(vec![format!("versions:{}", TARGET_MC_VERSION)]);
    }

    let facets_json = serde_json::to_string(&facets).unwrap_or_else(|_| "[]".into());
    let url = format!(
        "https://api.modrinth.com/v2/search?query={}&limit=20&offset={}&facets={}",
        urlencoding::encode(query.trim()),
        offset,
        urlencoding::encode(&facets_json)
    );

    let resp = api
        .http()
        .get(&url)
        .header("User-Agent", "CopiMineLauncher/2.0 (copimine.ru)")
        .send()
        .await
        .map_err(|e| format!("Ошибка Modrinth API: {}", e))?;

    if !resp.status().is_success() {
        return Err(format!("Modrinth API вернул HTTP {}", resp.status()));
    }

    let data: serde_json::Value = resp.json().await.map_err(|e| e.to_string())?;
    let target_dir = folder_for_type(game_dir, ptype);
    let existing_files: Vec<String> = fs::read_dir(&target_dir)
        .ok()
        .map(|rd| {
            rd.flatten()
                .filter_map(|e| e.file_name().to_str().map(|s| s.to_string()))
                .collect()
        })
        .unwrap_or_default();
    let meta_cache = load_installed_cache();
    let existing_set: HashSet<String> = existing_files.iter().cloned().collect();
    let mut by_project_id: HashMap<String, String> = HashMap::new();
    let mut by_slug: HashMap<String, String> = HashMap::new();
    for fname in &existing_files {
        if let Some(ent) = meta_cache.entries.get(&cache_key(ptype, fname)) {
            if let Some(pid) = &ent.project_id {
                by_project_id.insert(pid.to_ascii_lowercase(), fname.clone());
            }
            if let Some(sl) = &ent.slug {
                by_slug.insert(sl.to_ascii_lowercase(), fname.clone());
            }
        }
    }
    let existing_norm: Vec<(String, String)> = existing_files
        .iter()
        .map(|f| (f.clone(), normalize_alnum(f)))
        .collect();

    let mut items: Vec<LibraryItem> = Vec::new();
    if let Some(hits) = data.get("hits").and_then(|x| x.as_array()) {
        for h in hits {
            let slug = h.get("slug").and_then(|x| x.as_str()).unwrap_or("").to_string();
            let title = h.get("title").and_then(|x| x.as_str()).unwrap_or(&slug).to_string();
            let desc = h.get("description").and_then(|x| x.as_str()).unwrap_or("").to_string();
            let id = h.get("project_id").and_then(|x| x.as_str()).unwrap_or(&slug).to_string();
            let author = h.get("author").and_then(|x| x.as_str()).unwrap_or("").to_string();
            let icon_url = h.get("icon_url").and_then(|x| x.as_str()).unwrap_or("").to_string();
            let downloads = h.get("downloads").and_then(|x| x.as_u64()).unwrap_or(0);

            let check_str = format!("{} {}", slug, title);
            let blocked_hit = if ptype == "mod" || ptype == "resourcepack" {
                is_blacklisted_text(&check_str)
            } else {
                None
            };

            let id_low = id.to_ascii_lowercase();
            let slug_low = slug.to_ascii_lowercase();
            let slug_norm = normalize_alnum(&slug);
            let title_norm = normalize_alnum(&title);
            let installed_file = by_project_id
                .get(&id_low)
                .filter(|f| existing_set.contains(*f))
                .cloned()
                .or_else(|| {
                    by_slug
                        .get(&slug_low)
                        .filter(|f| existing_set.contains(*f))
                        .cloned()
                })
                .or_else(|| {
                    existing_files
                        .iter()
                        .find(|f| f.to_ascii_lowercase().contains(&slug_low))
                        .cloned()
                })
                .or_else(|| {
                    if slug_norm.len() >= 4 {
                        existing_norm
                            .iter()
                            .find(|(_, nf)| nf.contains(&slug_norm))
                            .map(|(f, _)| f.clone())
                    } else {
                        None
                    }
                })
                .or_else(|| {
                    if title_norm.len() >= 5 {
                        existing_norm
                            .iter()
                            .find(|(_, nf)| nf.contains(&title_norm))
                            .map(|(f, _)| f.clone())
                    } else {
                        None
                    }
                });

            items.push(LibraryItem {
                id,
                slug,
                source: "modrinth".into(),
                title,
                description: desc,
                author,
                icon_url,
                downloads,
                project_type: ptype.into(),
                installed_file,
                blocked: blocked_hit.is_some(),
                blocked_reason: blocked_hit
                    .map(|b| format!("Запрещённая категория ({})", b))
                    .unwrap_or_default(),
            });
        }
    }

    // Optional CurseForge enrichment on first page only when user supplies an API key in Settings
    let cf_enabled = !curseforge_key.trim().is_empty();
    let raw_modrinth_hits = data.get("hits").and_then(|x| x.as_array()).map(|a| a.len()).unwrap_or(0);
    if cf_enabled && offset == 0 && items.len() < 16 {
        let class_id = match ptype {
            "shader" => 6552,
            "resourcepack" => 12,
            "modpack" => 4471,
            _ => 6,
        };
        let cf_url = format!(
            "https://api.curseforge.com/v1/mods/search?gameId=432&classId={}&searchFilter={}&pageSize=10",
            class_id,
            urlencoding::encode(query.trim())
        );
        if let Ok(cf_resp) = api
            .http()
            .get(&cf_url)
            .header("x-api-key", curseforge_key.trim())
            .send()
            .await
        {
            if cf_resp.status().is_success() {
                if let Ok(cf_json) = cf_resp.json::<serde_json::Value>().await {
                    if let Some(arr) = cf_json.get("data").and_then(|x| x.as_array()) {
                        for m in arr {
                            let slug = m.get("slug").and_then(|x| x.as_str()).unwrap_or("").to_string();
                            let title = m.get("name").and_then(|x| x.as_str()).unwrap_or(&slug).to_string();
                            let id = m.get("id").and_then(|x| x.as_u64()).unwrap_or(0).to_string();
                            let desc = m.get("summary").and_then(|x| x.as_str()).unwrap_or("").to_string();
                            let author = m
                                .get("authors")
                                .and_then(|a| a.as_array())
                                .and_then(|a| a.first())
                                .and_then(|x| x.get("name"))
                                .and_then(|x| x.as_str())
                                .unwrap_or("")
                                .to_string();
                            let icon_url = m
                                .get("logo")
                                .and_then(|l| l.get("thumbnailUrl"))
                                .and_then(|x| x.as_str())
                                .unwrap_or("")
                                .to_string();
                            let downloads = m.get("downloadCount").and_then(|x| x.as_u64()).unwrap_or(0);
                            let check_str = format!("{} {}", slug, title);
                            let blocked_hit = is_blacklisted_text(&check_str);
                            items.push(LibraryItem {
                                id,
                                slug,
                                source: "curseforge".into(),
                                title,
                                description: desc,
                                author,
                                icon_url,
                                downloads,
                                project_type: ptype.into(),
                                installed_file: None,
                                blocked: blocked_hit.is_some(),
                                blocked_reason: blocked_hit
                                    .map(|b| format!("Запрещённая категория ({})", b))
                                    .unwrap_or_default(),
                            });
                        }
                    }
                }
            }
        }
    }

    let total_hits = data.get("total_hits").and_then(|x| x.as_u64()).unwrap_or(items.len() as u64);
    let next_offset = (offset as u64) + (raw_modrinth_hits as u64);
    let has_more = raw_modrinth_hits > 0 && next_offset < total_hits;
    Ok(serde_json::json!({
        "ok": true,
        "items": items,
        "totalHits": total_hits,
        "offset": offset,
        "nextOffset": next_offset,
        "hasMore": has_more,
        "mcVersion": TARGET_MC_VERSION,
        "curseforgeEnabled": cf_enabled,
    }))
}

pub async fn install_modrinth_project(
    api: &ApiClient,
    game_dir: &Path,
    console: &DevConsole,
    project_id: &str,
    project_type: &str,
) -> Result<serde_json::Value, String> {
    let ptype = match project_type {
        "shader" | "resourcepack" | "modpack" | "mod" => project_type,
        _ => "mod",
    };

    let chosen = fetch_modrinth_best_version(api, project_id, ptype)
        .await?
        .ok_or_else(|| format!("Нет версии для Minecraft {} (Fabric).", TARGET_MC_VERSION))?;

    let dest_dir = folder_for_type(game_dir, ptype);
    let (filename, bytes, main_prov) =
        download_and_commit_version(api, &dest_dir, console, project_id, ptype, &chosen, None, false).await?;

    let mut deps_installed: Vec<String> = Vec::new();
    if ptype == "mod" {
        let (mut provided_ids, all_depends, _) = scan_installed_mod_graph(&dest_dir);
        provided_ids.extend(main_prov);

        let mut visited_projects: HashSet<String> = HashSet::new();
        visited_projects.insert(project_id.to_ascii_lowercase());
        if let Some(pid) = chosen.get("project_id").and_then(|x| x.as_str()) {
            visited_projects.insert(pid.to_ascii_lowercase());
        }

        // 1. Download all required dependencies declared by Modrinth (recursive BFS)
        let req_deps = required_deps_from_version(&chosen);
        if !req_deps.is_empty() {
            deps_installed.extend(
                install_required_deps_bfs(
                    api,
                    &dest_dir,
                    console,
                    req_deps,
                    &mut visited_projects,
                    &mut provided_ids,
                )
                .await,
            );
        }

        // 2. Fallback: verify fabric.mod.json `depends` in case Modrinth metadata missed a library
        let main_path = dest_dir.join(&filename);
        let (_, main_deps) = read_mod_meta(&main_path);
        for dep_id in main_deps.into_iter().chain(all_depends.into_iter()) {
            if provided_ids.contains(&dep_id) {
                continue;
            }
            if let Some(added) = resolve_mod_id_fallback(
                api,
                &dest_dir,
                console,
                &dep_id,
                &mut visited_projects,
                &mut provided_ids,
            )
            .await
            {
                deps_installed.extend(added);
            }
        }
        if !deps_installed.is_empty() {
            console.info(
                "library",
                format!("Доустановлены библиотеки для {}: {}", filename, deps_installed.join(", ")),
            );
        }
    }

    Ok(serde_json::json!({
        "ok": true,
        "filename": filename,
        "path": dest_dir.join(&filename).to_string_lossy(),
        "projectType": ptype,
        "bytes": bytes,
        "dependenciesInstalled": deps_installed,
    }))
}

fn read_zip_entry_capped(
    archive: &mut zip::ZipArchive<fs::File>,
    entry_name: &str,
    max_bytes: u64,
) -> Option<Vec<u8>> {
    use std::io::Read;
    let clean = entry_name.trim_start_matches("./").trim_start_matches('/');
    if let Ok(f) = archive.by_name(clean) {
        let mut buf = Vec::new();
        f.take(max_bytes + 1).read_to_end(&mut buf).ok()?;
        if buf.len() as u64 <= max_bytes {
            return Some(buf);
        }
        return None;
    }
    // Case-insensitive fallback for zips/jars with different capitalization
    let target_low = clean.to_ascii_lowercase();
    let mut matched_idx = None;
    for i in 0..archive.len() {
        if let Ok(entry) = archive.by_index(i) {
            if entry.name().trim_start_matches("./").trim_start_matches('/').to_ascii_lowercase() == target_low {
                matched_idx = Some(i);
                break;
            }
        }
    }
    let idx = matched_idx?;
    let f = archive.by_index(idx).ok()?;
    let mut buf = Vec::new();
    f.take(max_bytes + 1).read_to_end(&mut buf).ok()?;
    if buf.len() as u64 > max_bytes {
        return None;
    }
    Some(buf)
}

fn image_icon_data_url(bytes: &[u8]) -> Option<String> {
    if bytes.len() < 16 || bytes.len() > 512 * 1024 {
        return None;
    }
    let mime = if bytes.len() >= 33 && bytes.starts_with(b"\x89PNG\r\n\x1a\n") {
        "image/png"
    } else if bytes.starts_with(&[0xFF, 0xD8, 0xFF]) {
        "image/jpeg"
    } else if bytes.len() >= 12 && &bytes[0..4] == b"RIFF" && &bytes[8..12] == b"WEBP" {
        "image/webp"
    } else {
        return None;
    };
    Some(format!("data:{};base64,{}", mime, crate::api::encode_base64(bytes)))
}

fn read_installed_visual(path: &Path) -> (Option<String>, Option<String>) {
    let ext = path
        .extension()
        .and_then(|e| e.to_str())
        .map(|s| s.to_ascii_lowercase())
        .unwrap_or_default();
    if ext != "jar" && ext != "zip" {
        return (None, None);
    }
    let Ok(file) = fs::File::open(path) else {
        return (None, None);
    };
    let Ok(mut archive) = zip::ZipArchive::new(file) else {
        return (None, None);
    };
    if ext == "jar" {
        if let Some(meta_bytes) = read_zip_entry_capped(&mut archive, "fabric.mod.json", 256 * 1024) {
            if let Ok(meta) = serde_json::from_slice::<serde_json::Value>(&meta_bytes) {
                let display_name = meta
                    .get("name")
                    .and_then(|x| x.as_str())
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(|s| s.to_string());
                let icon_path = match meta.get("icon") {
                    Some(serde_json::Value::String(s)) => Some(s.as_str()),
                    Some(serde_json::Value::Object(map)) => ["128", "96", "64", "48", "32", "256"]
                        .iter()
                        .find_map(|k| map.get(*k).and_then(|v| v.as_str()))
                        .or_else(|| map.values().find_map(|v| v.as_str())),
                    _ => None,
                };
                let icon_data_url = icon_path
                    .and_then(|ip| read_zip_entry_capped(&mut archive, ip, 512 * 1024))
                    .and_then(|b| image_icon_data_url(&b))
                    .or_else(|| {
                        read_zip_entry_capped(&mut archive, "icon.png", 512 * 1024)
                            .and_then(|b| image_icon_data_url(&b))
                    })
                    .or_else(|| {
                        read_zip_entry_capped(&mut archive, "pack.png", 512 * 1024)
                            .and_then(|b| image_icon_data_url(&b))
                    });
                return (display_name, icon_data_url);
            }
        }
        let fallback = read_zip_entry_capped(&mut archive, "icon.png", 512 * 1024)
            .and_then(|b| image_icon_data_url(&b));
        return (None, fallback);
    }
    // Resourcepacks / shaderpacks / modpacks may ship pack.png or icon.png
    let icon_data_url = read_zip_entry_capped(&mut archive, "pack.png", 512 * 1024)
        .and_then(|b| image_icon_data_url(&b))
        .or_else(|| {
            read_zip_entry_capped(&mut archive, "icon.png", 512 * 1024)
                .and_then(|b| image_icon_data_url(&b))
        });
    (None, icon_data_url)
}

#[cfg(test)]
fn list_installed_for_types(game_dir: &Path, types: &[&str]) -> Vec<InstalledItem> {
    let mut out = Vec::new();
    for ptype in types {
        let dir = folder_for_type(game_dir, ptype);
        if let Ok(entries) = fs::read_dir(&dir) {
            for ent in entries.flatten() {
                let p = ent.path();
                if p.is_file() {
                    let filename = ent.file_name().to_string_lossy().to_string();
                    let size_bytes = ent.metadata().map(|m| m.len()).unwrap_or(0);
                    let (display_name, icon_data_url) = read_installed_visual(&p);
                    out.push(InstalledItem {
                        project_type: (*ptype).into(),
                        filename,
                        size_bytes,
                        display_name,
                        icon_data_url,
                        icon_url: None,
                        project_id: None,
                        slug: None,
                    });
                }
            }
        }
    }
    out.sort_by(|a, b| {
        let ord_a = ALL_PROJECT_TYPES.iter().position(|t| *t == a.project_type).unwrap_or(9);
        let ord_b = ALL_PROJECT_TYPES.iter().position(|t| *t == b.project_type).unwrap_or(9);
        ord_a
            .cmp(&ord_b)
            .then_with(|| a.filename.to_ascii_lowercase().cmp(&b.filename.to_ascii_lowercase()))
    });
    out
}

#[cfg(test)]
pub fn list_installed(game_dir: &Path, project_type: &str) -> Vec<InstalledItem> {
    if project_type == "all" || project_type.trim().is_empty() {
        list_installed_for_types(game_dir, ALL_PROJECT_TYPES)
    } else {
        list_installed_for_types(game_dir, &[project_type])
    }
}

/// Scans installed files (single category or `"all"`) and enriches official Modrinth titles & icons
/// via cached SHA-512 hash lookup (single batch API call for uncached files, instant thereafter).
pub async fn list_installed_enriched(
    api: &ApiClient,
    game_dir: &Path,
    project_type: &str,
) -> (Vec<InstalledItem>, serde_json::Value) {
    let gdir = game_dir.to_path_buf();
    let ptype_owned = if project_type.trim().is_empty() {
        "all".to_string()
    } else {
        project_type.to_string()
    };

    let scan = tokio::task::spawn_blocking(move || {
        let types: Vec<&str> = if ptype_owned == "all" {
            ALL_PROJECT_TYPES.to_vec()
        } else {
            vec![match ptype_owned.as_str() {
                "shader" => "shader",
                "resourcepack" => "resourcepack",
                "modpack" => "modpack",
                _ => "mod",
            }]
        };
        let cache = load_installed_cache();
        let now = now_unix_secs();
        let mut items: Vec<InstalledItem> = Vec::new();
        let mut pending_hashes: Vec<(usize, String, u64, u64, String)> = Vec::new();

        for pt in &types {
            let dir = folder_for_type(&gdir, pt);
            let Ok(rd) = fs::read_dir(&dir) else {
                continue;
            };
            for ent in rd.flatten() {
                let p = ent.path();
                if !p.is_file() {
                    continue;
                }
                let filename = ent.file_name().to_string_lossy().to_string();
                let meta = ent.metadata().ok();
                let size_bytes = meta.as_ref().map(|m| m.len()).unwrap_or(0);
                let mtime_ms = meta.as_ref().map(file_mtime_ms).unwrap_or(0);
                let (emb_name, icon_data_url) = read_installed_visual(&p);
                let ckey = cache_key(pt, &filename);

                let mut display_name = emb_name;
                let mut icon_url = None;
                let mut project_id = None;
                let mut slug = None;
                let mut need_lookup = !filename.to_ascii_lowercase().contains("copimine");

                if let Some(ce) = cache.entries.get(&ckey) {
                    if ce.size_bytes == size_bytes && ce.mtime_ms == mtime_ms {
                        if ce.project_id.is_some() {
                            if ce.display_name.is_some() {
                                display_name = ce.display_name.clone();
                            }
                            icon_url = ce.icon_url.clone();
                            project_id = ce.project_id.clone();
                            slug = ce.slug.clone();
                            need_lookup = false;
                        } else if now.saturating_sub(ce.checked_at_unix) < MISS_RECHECK_SECS {
                            need_lookup = false;
                        }
                    }
                }

                let idx = items.len();
                items.push(InstalledItem {
                    project_type: (*pt).into(),
                    filename: filename.clone(),
                    size_bytes,
                    display_name,
                    icon_data_url,
                    icon_url,
                    project_id,
                    slug,
                });

                if need_lookup {
                    if let Ok(h) = sha512_file(&p) {
                        pending_hashes.push((idx, ckey, size_bytes, mtime_ms, h));
                    }
                }
            }
        }

        // Compute per-category counts across all 4 folders so tabs always show accurate totals
        let mut counts = serde_json::Map::new();
        let mut total_all = 0usize;
        for pt in ALL_PROJECT_TYPES {
            let dir = folder_for_type(&gdir, pt);
            let cnt = fs::read_dir(&dir)
                .ok()
                .map(|rd| rd.flatten().filter(|e| e.path().is_file()).count())
                .unwrap_or(0);
            total_all += cnt;
            counts.insert((*pt).to_string(), serde_json::json!(cnt));
        }
        counts.insert("all".to_string(), serde_json::json!(total_all));

        (items, pending_hashes, cache, serde_json::Value::Object(counts))
    })
    .await;

    let Ok((mut items, pending_hashes, mut cache, counts)) = scan else {
        return (Vec::new(), serde_json::json!({"all":0,"mod":0,"shader":0,"resourcepack":0,"modpack":0}));
    };

    if !pending_hashes.is_empty() {
        let hashes: Vec<String> = pending_hashes.iter().map(|x| x.4.clone()).collect();
        let lookup_res = tokio::time::timeout(std::time::Duration::from_secs(5), async {
            let body = serde_json::json!({
                "hashes": hashes,
                "algorithm": "sha512",
            });
            let resp = api
                .http()
                .post("https://api.modrinth.com/v2/version_files")
                .header("User-Agent", "CopiMineLauncher/2.0 (copimine.ru)")
                .json(&body)
                .send()
                .await
                .ok()?;
            if !resp.status().is_success() {
                return None;
            }
            let ver_map = resp.json::<serde_json::Map<String, serde_json::Value>>().await.ok()?;
            let mut pids: Vec<String> = ver_map
                .values()
                .filter_map(|v| v.get("project_id").and_then(|x| x.as_str()).map(|s| s.to_string()))
                .collect();
            pids.sort();
            pids.dedup();
            let mut proj_map: HashMap<String, serde_json::Value> = HashMap::new();
            if !pids.is_empty() {
                let ids_json = serde_json::to_string(&pids).ok()?;
                let url = format!(
                    "https://api.modrinth.com/v2/projects?ids={}",
                    urlencoding::encode(&ids_json)
                );
                if let Ok(pr) = api
                    .http()
                    .get(&url)
                    .header("User-Agent", "CopiMineLauncher/2.0 (copimine.ru)")
                    .send()
                    .await
                {
                    if pr.status().is_success() {
                        if let Ok(arr) = pr.json::<Vec<serde_json::Value>>().await {
                            for p in arr {
                                if let Some(id) = p.get("id").and_then(|x| x.as_str()) {
                                    proj_map.insert(id.to_string(), p);
                                }
                            }
                        }
                    }
                }
            }
            Some((ver_map, proj_map))
        })
        .await;

        if let Ok(Some((ver_map, proj_map))) = lookup_res {
            let now = now_unix_secs();
            for (idx, ckey, size_bytes, mtime_ms, sha) in pending_hashes {
                let (pid, slug, title, icon_url) = if let Some(ver) = ver_map.get(&sha) {
                    let pid = ver.get("project_id").and_then(|x| x.as_str()).map(|s| s.to_string());
                    let proj = pid.as_deref().and_then(|id| proj_map.get(id));
                    let slug = proj
                        .and_then(|p| p.get("slug"))
                        .and_then(|x| x.as_str())
                        .map(|s| s.to_string());
                    let title = proj
                        .and_then(|p| p.get("title"))
                        .and_then(|x| x.as_str())
                        .map(str::trim)
                        .filter(|s| !s.is_empty())
                        .map(|s| s.to_string());
                    let icon = proj
                        .and_then(|p| p.get("icon_url"))
                        .and_then(|x| x.as_str())
                        .map(str::trim)
                        .filter(|s| s.starts_with("https://"))
                        .map(|s| s.to_string());
                    (pid, slug, title, icon)
                } else {
                    (None, None, None, None)
                };

                if let Some(item) = items.get_mut(idx) {
                    if let Some(t) = &title {
                        item.display_name = Some(t.clone());
                    }
                    if let Some(ic) = &icon_url {
                        item.icon_url = Some(ic.clone());
                    }
                    item.project_id = pid.clone();
                    item.slug = slug.clone();
                }

                cache.entries.insert(
                    ckey,
                    InstalledMetaCacheEntry {
                        size_bytes,
                        mtime_ms,
                        sha512: sha,
                        project_id: pid,
                        slug,
                        display_name: title,
                        icon_url,
                        checked_at_unix: now,
                    },
                );
            }
            let _ = tokio::task::spawn_blocking(move || save_installed_cache(&cache)).await;
        }
    }

    items.sort_by(|a, b| {
        let ord_a = ALL_PROJECT_TYPES.iter().position(|t| *t == a.project_type).unwrap_or(9);
        let ord_b = ALL_PROJECT_TYPES.iter().position(|t| *t == b.project_type).unwrap_or(9);
        ord_a
            .cmp(&ord_b)
            .then_with(|| {
                let na = a.display_name.as_deref().unwrap_or(&a.filename).to_ascii_lowercase();
                let nb = b.display_name.as_deref().unwrap_or(&b.filename).to_ascii_lowercase();
                na.cmp(&nb)
            })
    });

    (items, counts)
}

pub fn remove_installed(game_dir: &Path, project_type: &str, filename: &str) -> Result<(), String> {
    if filename.contains('/') || filename.contains('\\') || filename.contains("..") {
        return Err("Некорректное имя файла.".into());
    }
    let path = folder_for_type(game_dir, project_type).join(filename);
    if path.exists() {
        fs::remove_file(&path).map_err(|e| e.to_string())?;
    }
    let mut cache = load_installed_cache();
    if cache.entries.remove(&cache_key(project_type, filename)).is_some() {
        save_installed_cache(&cache);
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use zip::write::SimpleFileOptions;

    #[test]
    fn only_armor_indicator_requests_its_config_library() {
        for (id, expected) in [("armor-indicator", true), ("other", false)] {
            let buf = std::io::Cursor::new(Vec::new());
            let mut writer = zip::ZipWriter::new(buf);
            writer.start_file("fabric.mod.json", SimpleFileOptions::default()).unwrap();
            let meta = serde_json::json!({"id":id, "recommends":{
                "shadowhunter22s-config-library":">=JZ83qfHv", "unrelated":"*"}});
            writer.write_all(meta.to_string().as_bytes()).unwrap();
            let mut archive = ZipArchive::new(writer.finish().unwrap()).unwrap();
            let mut deps = HashSet::new();
            read_fmj_from_archive(&mut archive, &mut HashSet::new(), Some(&mut deps), 0);
            assert_eq!(deps.contains(ARMOR_CONFIG), expected);
            assert!(!deps.contains("unrelated"));
        }
    }

    #[test]
    #[ignore = "requires official Armor Indicator and configuration library jars in CM_ARMOR_TEST_DIR"]
    fn check_fabric_armor_pair() {
        let dir = PathBuf::from(std::env::var_os("CM_ARMOR_TEST_DIR").unwrap());
        let (provided, requested, _) = scan_installed_mod_graph(&dir);
        assert!(provided.contains("armor-indicator") && provided.contains(ARMOR_CONFIG));
        assert!(requested.contains(ARMOR_CONFIG));
        for file in fs::read_dir(dir).unwrap().flatten() {
            assert_eq!(inspect_mod_jar(&file.path()), None);
        }
    }

    #[test]
    fn resolves_known_mod_id_aliases() {
        assert_eq!(mod_id_to_modrinth_alias("yet_another_config_lib_v3"), Some("1eAoo2KR"));
        assert_eq!(mod_id_to_modrinth_alias("fabric"), Some("P7dR8mSH"));
        assert_eq!(mod_id_to_modrinth_alias("fabric-api"), Some("P7dR8mSH"));
        assert_eq!(mod_id_to_modrinth_alias("fabric-language-kotlin"), Some("Ha28R6CL"));
        assert_eq!(mod_id_to_modrinth_alias("unknown_custom_mod_xyz"), None);
    }

    #[test]
    fn extracts_only_required_dependencies_from_version_json() {
        let v = serde_json::json!({
            "dependencies": [
                {"project_id": "1eAoo2KR", "version_id": null, "dependency_type": "required"},
                {"project_id": "mOgUt4GM", "version_id": null, "dependency_type": "optional"},
                {"project_id": "P7dR8mSH", "version_id": "abc123", "dependency_type": "required"},
                {"project_id": "bad", "version_id": null, "dependency_type": "incompatible"}
            ]
        });
        let req = required_deps_from_version(&v);
        assert_eq!(
            req,
            vec![
                ("1eAoo2KR".to_string(), None),
                ("P7dR8mSH".to_string(), Some("abc123".to_string())),
            ]
        );
    }

    #[test]
    fn reads_nested_jars_and_provides_from_fabric_mod_json() {
        // Build inner nested jar bytes
        let mut inner_buf = Vec::new();
        {
            let mut zw = zip::ZipWriter::new(std::io::Cursor::new(&mut inner_buf));
            zw.start_file("fabric.mod.json", SimpleFileOptions::default()).unwrap();
            zw.write_all(br#"{"id":"fabric-screen-api-v1","provides":["screen-alias"]}"#).unwrap();
            zw.finish().unwrap();
        }
        // Build outer jar with depends + nested jar
        let tmp_dir = std::env::temp_dir().join(format!("cm_dep_test_{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&tmp_dir).unwrap();
        let jar_path = tmp_dir.join("outer.jar");
        {
            let f = fs::File::create(&jar_path).unwrap();
            let mut zw = zip::ZipWriter::new(f);
            zw.start_file("fabric.mod.json", SimpleFileOptions::default()).unwrap();
            zw.write_all(
                br#"{
                    "id":"zoomify",
                    "depends":{"yet_another_config_lib_v3":"*","fabricloader":">=0.19","minecraft":"26.4","java":">=25"},
                    "jars":[{"file":"META-INF/jars/inner.jar"}]
                }"#,
            )
            .unwrap();
            zw.start_file("META-INF/jars/inner.jar", SimpleFileOptions::default()).unwrap();
            zw.write_all(&inner_buf).unwrap();
            zw.finish().unwrap();
        }
        let (prov, deps) = read_mod_meta(&jar_path);
        let _ = fs::remove_dir_all(&tmp_dir);
        assert!(prov.contains("zoomify"));
        assert!(prov.contains("fabric-screen-api-v1"));
        assert!(prov.contains("screen-alias"));
        assert!(deps.contains("yet_another_config_lib_v3"));
        assert!(!deps.contains("fabricloader"));
        assert!(!deps.contains("minecraft"));
        assert!(!deps.contains("java"));
    }

    #[test]
    fn extracts_display_name_and_icon_from_installed_jar_and_zip() {
        let mut fake_png = vec![0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A];
        fake_png.extend_from_slice(&[0u8; 40]);

        let tmp_dir = std::env::temp_dir().join(format!("cm_icon_test_{}", uuid::Uuid::new_v4()));
        let mods_dir = tmp_dir.join("mods");
        let rp_dir = tmp_dir.join("resourcepacks");
        fs::create_dir_all(&mods_dir).unwrap();
        fs::create_dir_all(&rp_dir).unwrap();

        {
            let f = fs::File::create(mods_dir.join("cool.jar")).unwrap();
            let mut zw = zip::ZipWriter::new(f);
            zw.start_file("fabric.mod.json", SimpleFileOptions::default()).unwrap();
            zw.write_all(br#"{"id":"cool","name":"Cool Mod","icon":"assets/cool/icon.png"}"#).unwrap();
            zw.start_file("assets/cool/icon.png", SimpleFileOptions::default()).unwrap();
            zw.write_all(&fake_png).unwrap();
            zw.finish().unwrap();
        }
        {
            let f = fs::File::create(rp_dir.join("pack.zip")).unwrap();
            let mut zw = zip::ZipWriter::new(f);
            zw.start_file("pack.png", SimpleFileOptions::default()).unwrap();
            zw.write_all(&fake_png).unwrap();
            zw.finish().unwrap();
        }

        let mods = list_installed(&tmp_dir, "mod");
        let rps = list_installed(&tmp_dir, "resourcepack");
        let all = list_installed(&tmp_dir, "all");
        let _ = fs::remove_dir_all(&tmp_dir);

        assert_eq!(mods.len(), 1);
        assert_eq!(mods[0].display_name.as_deref(), Some("Cool Mod"));
        assert!(mods[0].icon_data_url.as_deref().unwrap_or("").starts_with("data:image/png;base64,"));
        assert_eq!(rps.len(), 1);
        assert!(rps[0].icon_data_url.as_deref().unwrap_or("").starts_with("data:image/png;base64,"));
        assert_eq!(all.len(), 2);
        assert_eq!(all[0].project_type, "mod");
        assert_eq!(all[1].project_type, "resourcepack");
    }

    #[test]
    fn normalizes_filenames_for_installed_matching() {
        assert_eq!(normalize_alnum("ComplementaryReimagined_r5.10.1.zip"), "complementaryreimaginedr5101zip");
        assert!(normalize_alnum("ComplementaryReimagined_r5.10.1.zip").contains(&normalize_alnum("complementary-reimagined")));
        assert!(normalize_alnum("Faithful 32x - 26.4.zip").contains(&normalize_alnum("faithful-32x")));
    }
}
