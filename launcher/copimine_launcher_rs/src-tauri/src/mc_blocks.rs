use std::collections::HashMap;
use std::fs::File;
use std::io::Read;
use std::path::{Path, PathBuf};
use zip::ZipArchive;

use crate::api::encode_base64;

const PNG_MAGIC: &[u8; 8] = b"\x89PNG\r\n\x1a\n";
const MAX_TEXTURE_BYTES: u64 = 64 * 1024;

const BLOCK_TEXTURES: &[(&str, &str)] = &[
    ("grass_block_top", "assets/minecraft/textures/block/grass_block_top.png"),
    ("grass_block_side", "assets/minecraft/textures/block/grass_block_side.png"),
    (
        "grass_block_side_overlay",
        "assets/minecraft/textures/block/grass_block_side_overlay.png",
    ),
    ("grass_block_snow", "assets/minecraft/textures/block/grass_block_snow.png"),
    ("snow", "assets/minecraft/textures/block/snow.png"),
    ("podzol_top", "assets/minecraft/textures/block/podzol_top.png"),
    ("podzol_side", "assets/minecraft/textures/block/podzol_side.png"),
    ("pink_petals", "assets/minecraft/textures/block/pink_petals.png"),
    ("pumpkin_top", "assets/minecraft/textures/block/pumpkin_top.png"),
    ("pumpkin_side", "assets/minecraft/textures/block/pumpkin_side.png"),
    ("jack_o_lantern", "assets/minecraft/textures/block/jack_o_lantern.png"),
    ("crying_obsidian", "assets/minecraft/textures/block/crying_obsidian.png"),
];

fn is_safe_version_segment(v: &str) -> bool {
    !v.is_empty()
        && v.len() <= 64
        && !v.contains("..")
        && !v.contains('/')
        && !v.contains('\\')
        && v.bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'-' | b'_' | b'+'))
}

pub fn find_client_jar(game_dir: &Path, mc_version: &str) -> Option<PathBuf> {
    let versions_dir = game_dir.join("versions");
    if is_safe_version_segment(mc_version) {
        let exact = versions_dir.join(mc_version).join(format!("{mc_version}.jar"));
        if exact.is_file() {
            return Some(exact);
        }
    }
    let Ok(entries) = std::fs::read_dir(&versions_dir) else {
        return None;
    };
    let mut candidates: Vec<(std::time::SystemTime, PathBuf)> = Vec::new();
    for entry in entries.flatten() {
        let dir_path = entry.path();
        if !dir_path.is_dir() {
            continue;
        }
        let Some(name) = dir_path.file_name().and_then(|s| s.to_str()) else {
            continue;
        };
        if !is_safe_version_segment(name) {
            continue;
        }
        let jar = dir_path.join(format!("{name}.jar"));
        if jar.is_file() {
            let modified = std::fs::metadata(&jar)
                .and_then(|m| m.modified())
                .unwrap_or(std::time::UNIX_EPOCH);
            candidates.push((modified, jar));
        }
    }
    candidates.sort_by(|a, b| b.0.cmp(&a.0));
    candidates.into_iter().next().map(|(_, p)| p)
}

pub fn extract_block_textures_from_jar(jar_path: &Path) -> Result<HashMap<String, String>, String> {
    let file = File::open(jar_path).map_err(|e| format!("open jar: {e}"))?;
    let mut archive = ZipArchive::new(file).map_err(|e| format!("read zip: {e}"))?;
    let mut out = HashMap::new();
    for (key, zip_entry_name) in BLOCK_TEXTURES {
        let Ok(mut entry) = archive.by_name(zip_entry_name) else {
            continue;
        };
        if entry.size() > MAX_TEXTURE_BYTES || entry.size() < PNG_MAGIC.len() as u64 {
            continue;
        }
        let mut buf = Vec::with_capacity(entry.size() as usize);
        if entry.read_to_end(&mut buf).is_err() {
            continue;
        }
        if buf.len() >= PNG_MAGIC.len() && &buf[..PNG_MAGIC.len()] == PNG_MAGIC {
            out.insert(
                (*key).to_string(),
                format!("data:image/png;base64,{}", encode_base64(&buf)),
            );
        }
    }
    if out.contains_key("grass_block_top") && out.contains_key("grass_block_side") {
        Ok(out)
    } else {
        Err("core grass_block textures missing in client jar".to_string())
    }
}

pub fn load_mc_block_textures_json(game_dir: &Path, mc_version: &str) -> serde_json::Value {
    let Some(jar_path) = find_client_jar(game_dir, mc_version) else {
        return serde_json::json!({
            "ok": false,
            "reason": "client_jar_missing"
        });
    };
    let resolved_ver = jar_path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or(mc_version)
        .to_string();
    match extract_block_textures_from_jar(&jar_path) {
        Ok(textures) => serde_json::json!({
            "ok": true,
            "mcVersion": resolved_ver,
            "textures": textures
        }),
        Err(reason) => serde_json::json!({
            "ok": false,
            "reason": reason
        }),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use zip::write::SimpleFileOptions;

    fn tiny_png() -> Vec<u8> {
        let mut v = PNG_MAGIC.to_vec();
        v.extend_from_slice(&[0u8, 0, 0, 13, b'I', b'H', b'D', b'R', 0, 0, 0, 16, 0, 0, 0, 16]);
        v
    }

    #[test]
    fn rejects_unsafe_version_segments() {
        assert!(!is_safe_version_segment(""));
        assert!(!is_safe_version_segment("../26.4"));
        assert!(!is_safe_version_segment("26.4/evil"));
        assert!(!is_safe_version_segment("26.4\\evil"));
        assert!(is_safe_version_segment("26.4"));
        assert!(is_safe_version_segment("1.21.4-rc1"));
    }

    #[test]
    fn extracts_valid_pngs_and_ignores_corrupt_entries() {
        let tmp = std::env::temp_dir().join(format!("cm_blocks_test_{}", uuid::Uuid::new_v4()));
        let jar_dir = tmp.join("versions").join("26.4");
        std::fs::create_dir_all(&jar_dir).unwrap();
        let jar_path = jar_dir.join("26.4.jar");

        let f = File::create(&jar_path).unwrap();
        let mut zw = zip::ZipWriter::new(f);
        let opts = SimpleFileOptions::default();
        zw.start_file("assets/minecraft/textures/block/grass_block_top.png", opts)
            .unwrap();
        zw.write_all(&tiny_png()).unwrap();
        zw.start_file("assets/minecraft/textures/block/grass_block_side.png", opts)
            .unwrap();
        zw.write_all(&tiny_png()).unwrap();
        zw.start_file("assets/minecraft/textures/block/snow.png", opts)
            .unwrap();
        zw.write_all(b"NOT_A_PNG_AT_ALL").unwrap();
        zw.finish().unwrap();

        let res = load_mc_block_textures_json(&tmp, "26.4");
        let _ = std::fs::remove_dir_all(&tmp);

        assert_eq!(res.get("ok").and_then(|v| v.as_bool()), Some(true));
        let tex = res.get("textures").and_then(|v| v.as_object()).unwrap();
        assert!(tex["grass_block_top"]
            .as_str()
            .unwrap()
            .starts_with("data:image/png;base64,"));
        assert!(tex.contains_key("grass_block_side"));
        assert!(!tex.contains_key("snow"));
    }

    #[test]
    fn returns_ok_false_when_jar_absent() {
        let tmp = std::env::temp_dir().join(format!("cm_blocks_miss_{}", uuid::Uuid::new_v4()));
        let res = load_mc_block_textures_json(&tmp, "26.4");
        assert_eq!(res.get("ok").and_then(|v| v.as_bool()), Some(false));
        assert_eq!(
            res.get("reason").and_then(|v| v.as_str()),
            Some("client_jar_missing")
        );
    }
}
