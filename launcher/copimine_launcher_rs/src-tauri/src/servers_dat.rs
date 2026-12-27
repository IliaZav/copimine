//! Ensures Minecraft's `servers.dat` always lists the official CopiMine server
//! with its green 64x64 emblem while preserving every other user-added server.

use std::fs;
use std::path::Path;

pub const OFFICIAL_SERVER_NAME: &str = "CopiMine Официальный";
pub const DEFAULT_SERVER_ADDR: &str = "copimine.ru";
pub const SERVER_ICON_B64: &str = include_str!("assets/server_icon_64.b64");

const TAG_END: u8 = 0;
const TAG_BYTE: u8 = 1;
const TAG_SHORT: u8 = 2;
const TAG_INT: u8 = 3;
const TAG_LONG: u8 = 4;
const TAG_FLOAT: u8 = 5;
const TAG_DOUBLE: u8 = 6;
const TAG_BYTE_ARRAY: u8 = 7;
const TAG_STRING: u8 = 8;
const TAG_LIST: u8 = 9;
const TAG_COMPOUND: u8 = 10;
const TAG_INT_ARRAY: u8 = 11;
const TAG_LONG_ARRAY: u8 = 12;

const MAX_DEPTH: usize = 32;
const MAX_COLLECTION_LEN: usize = 100_000;

#[derive(Debug, Clone, PartialEq)]
enum Tag {
    Byte(i8),
    Short(i16),
    Int(i32),
    Long(i64),
    Float(f32),
    Double(f64),
    ByteArray(Vec<i8>),
    String(String),
    List(u8, Vec<Tag>),
    Compound(Vec<(String, Tag)>),
    IntArray(Vec<i32>),
    LongArray(Vec<i64>),
}

impl Tag {
    fn id(&self) -> u8 {
        match self {
            Tag::Byte(_) => TAG_BYTE,
            Tag::Short(_) => TAG_SHORT,
            Tag::Int(_) => TAG_INT,
            Tag::Long(_) => TAG_LONG,
            Tag::Float(_) => TAG_FLOAT,
            Tag::Double(_) => TAG_DOUBLE,
            Tag::ByteArray(_) => TAG_BYTE_ARRAY,
            Tag::String(_) => TAG_STRING,
            Tag::List(_, _) => TAG_LIST,
            Tag::Compound(_) => TAG_COMPOUND,
            Tag::IntArray(_) => TAG_INT_ARRAY,
            Tag::LongArray(_) => TAG_LONG_ARRAY,
        }
    }
}

struct Reader<'a> {
    buf: &'a [u8],
    pos: usize,
}

impl<'a> Reader<'a> {
    fn read_bytes(&mut self, n: usize) -> Result<&'a [u8], String> {
        let end = self.pos.checked_add(n).ok_or("NBT overflow")?;
        if end > self.buf.len() {
            return Err("NBT unexpected EOF".into());
        }
        let slice = &self.buf[self.pos..end];
        self.pos = end;
        Ok(slice)
    }
    fn read_u8(&mut self) -> Result<u8, String> {
        Ok(self.read_bytes(1)?[0])
    }
    fn read_i8(&mut self) -> Result<i8, String> {
        Ok(self.read_u8()? as i8)
    }
    fn read_i16(&mut self) -> Result<i16, String> {
        let b = self.read_bytes(2)?;
        Ok(i16::from_be_bytes([b[0], b[1]]))
    }
    fn read_u16(&mut self) -> Result<u16, String> {
        let b = self.read_bytes(2)?;
        Ok(u16::from_be_bytes([b[0], b[1]]))
    }
    fn read_i32(&mut self) -> Result<i32, String> {
        let b = self.read_bytes(4)?;
        Ok(i32::from_be_bytes([b[0], b[1], b[2], b[3]]))
    }
    fn read_i64(&mut self) -> Result<i64, String> {
        let b = self.read_bytes(8)?;
        Ok(i64::from_be_bytes(b.try_into().unwrap()))
    }
    fn read_string(&mut self) -> Result<String, String> {
        let len = self.read_u16()? as usize;
        let bytes = self.read_bytes(len)?;
        String::from_utf8(bytes.to_vec()).map_err(|e| format!("NBT UTF-8: {}", e))
    }
    fn read_payload(&mut self, tag_id: u8, depth: usize) -> Result<Tag, String> {
        if depth > MAX_DEPTH {
            return Err("NBT max depth exceeded".into());
        }
        match tag_id {
            TAG_BYTE => Ok(Tag::Byte(self.read_i8()?)),
            TAG_SHORT => Ok(Tag::Short(self.read_i16()?)),
            TAG_INT => Ok(Tag::Int(self.read_i32()?)),
            TAG_LONG => Ok(Tag::Long(self.read_i64()?)),
            TAG_FLOAT => {
                let b = self.read_bytes(4)?;
                Ok(Tag::Float(f32::from_be_bytes([b[0], b[1], b[2], b[3]])))
            }
            TAG_DOUBLE => {
                let b = self.read_bytes(8)?;
                Ok(Tag::Double(f64::from_be_bytes(b.try_into().unwrap())))
            }
            TAG_BYTE_ARRAY => {
                let n = self.read_i32()?;
                if n < 0 || n as usize > MAX_COLLECTION_LEN {
                    return Err("NBT invalid byte array length".into());
                }
                let raw = self.read_bytes(n as usize)?;
                Ok(Tag::ByteArray(raw.iter().map(|&b| b as i8).collect()))
            }
            TAG_STRING => Ok(Tag::String(self.read_string()?)),
            TAG_LIST => {
                let elem_id = self.read_u8()?;
                let n = self.read_i32()?;
                if n < 0 || n as usize > MAX_COLLECTION_LEN {
                    return Err("NBT invalid list length".into());
                }
                let mut items = Vec::with_capacity((n as usize).min(256));
                for _ in 0..n {
                    items.push(self.read_payload(elem_id, depth + 1)?);
                }
                Ok(Tag::List(elem_id, items))
            }
            TAG_COMPOUND => {
                let mut fields = Vec::new();
                loop {
                    let id = self.read_u8()?;
                    if id == TAG_END {
                        break;
                    }
                    let name = self.read_string()?;
                    let val = self.read_payload(id, depth + 1)?;
                    fields.push((name, val));
                }
                Ok(Tag::Compound(fields))
            }
            TAG_INT_ARRAY => {
                let n = self.read_i32()?;
                if n < 0 || n as usize > MAX_COLLECTION_LEN {
                    return Err("NBT invalid int array length".into());
                }
                let mut out = Vec::with_capacity((n as usize).min(256));
                for _ in 0..n {
                    out.push(self.read_i32()?);
                }
                Ok(Tag::IntArray(out))
            }
            TAG_LONG_ARRAY => {
                let n = self.read_i32()?;
                if n < 0 || n as usize > MAX_COLLECTION_LEN {
                    return Err("NBT invalid long array length".into());
                }
                let mut out = Vec::with_capacity((n as usize).min(256));
                for _ in 0..n {
                    out.push(self.read_i64()?);
                }
                Ok(Tag::LongArray(out))
            }
            other => Err(format!("NBT unknown tag id {}", other)),
        }
    }
}

fn write_string(out: &mut Vec<u8>, s: &str) -> Result<(), String> {
    let bytes = s.as_bytes();
    if bytes.len() > u16::MAX as usize {
        return Err("NBT string exceeds u16 length".into());
    }
    out.extend_from_slice(&(bytes.len() as u16).to_be_bytes());
    out.extend_from_slice(bytes);
    Ok(())
}

fn write_payload(out: &mut Vec<u8>, tag: &Tag) -> Result<(), String> {
    match tag {
        Tag::Byte(v) => out.push(*v as u8),
        Tag::Short(v) => out.extend_from_slice(&v.to_be_bytes()),
        Tag::Int(v) => out.extend_from_slice(&v.to_be_bytes()),
        Tag::Long(v) => out.extend_from_slice(&v.to_be_bytes()),
        Tag::Float(v) => out.extend_from_slice(&v.to_be_bytes()),
        Tag::Double(v) => out.extend_from_slice(&v.to_be_bytes()),
        Tag::ByteArray(arr) => {
            out.extend_from_slice(&(arr.len() as i32).to_be_bytes());
            out.extend(arr.iter().map(|&b| b as u8));
        }
        Tag::String(s) => write_string(out, s)?,
        Tag::List(elem_id, items) => {
            let actual_id = if items.is_empty() { *elem_id } else { items[0].id() };
            out.push(actual_id);
            out.extend_from_slice(&(items.len() as i32).to_be_bytes());
            for item in items {
                write_payload(out, item)?;
            }
        }
        Tag::Compound(fields) => {
            for (name, val) in fields {
                out.push(val.id());
                write_string(out, name)?;
                write_payload(out, val)?;
            }
            out.push(TAG_END);
        }
        Tag::IntArray(arr) => {
            out.extend_from_slice(&(arr.len() as i32).to_be_bytes());
            for v in arr {
                out.extend_from_slice(&v.to_be_bytes());
            }
        }
        Tag::LongArray(arr) => {
            out.extend_from_slice(&(arr.len() as i32).to_be_bytes());
            for v in arr {
                out.extend_from_slice(&v.to_be_bytes());
            }
        }
    }
    Ok(())
}

fn parse_root(bytes: &[u8]) -> Result<(String, Vec<(String, Tag)>), String> {
    let mut r = Reader { buf: bytes, pos: 0 };
    let root_id = r.read_u8()?;
    if root_id != TAG_COMPOUND {
        return Err(format!("NBT root tag is {}, expected Compound", root_id));
    }
    let root_name = r.read_string()?;
    match r.read_payload(TAG_COMPOUND, 0)? {
        Tag::Compound(fields) => Ok((root_name, fields)),
        _ => unreachable!(),
    }
}

fn serialize_root(root_name: &str, fields: &[(String, Tag)]) -> Result<Vec<u8>, String> {
    let mut out = Vec::with_capacity(4096);
    out.push(TAG_COMPOUND);
    write_string(&mut out, root_name)?;
    write_payload(&mut out, &Tag::Compound(fields.to_vec()))?;
    Ok(out)
}

fn normalize_addr(addr: &str) -> String {
    let trimmed = addr.trim().to_ascii_lowercase();
    trimmed.strip_suffix(":25565").unwrap_or(&trimmed).to_string()
}

fn get_string_field<'a>(fields: &'a [(String, Tag)], key: &str) -> Option<&'a str> {
    fields.iter().find_map(|(k, v)| match v {
        Tag::String(s) if k == key => Some(s.as_str()),
        _ => None,
    })
}

fn set_string_field(fields: &mut Vec<(String, Tag)>, key: &str, value: String) -> bool {
    if let Some((_, existing)) = fields.iter_mut().find(|(k, _)| k == key) {
        if let Tag::String(s) = existing {
            if *s == value {
                return false;
            }
        }
        *existing = Tag::String(value);
        true
    } else {
        fields.push((key.to_string(), Tag::String(value)));
        true
    }
}

fn set_byte_field(fields: &mut Vec<(String, Tag)>, key: &str, value: i8) -> bool {
    if let Some((_, existing)) = fields.iter_mut().find(|(k, _)| k == key) {
        if let Tag::Byte(b) = existing {
            if *b == value {
                return false;
            }
        }
        *existing = Tag::Byte(value);
        true
    } else {
        fields.push((key.to_string(), Tag::Byte(value)));
        true
    }
}

/// Ensures `<game_dir>/servers.dat` contains the official CopiMine server with its green icon.
/// Returns `Ok(true)` if the file was created or updated, `Ok(false)` if already up to date.
pub fn ensure_official_server(game_dir: &Path, raw_addr: &str) -> Result<bool, String> {
    let addr = {
        let t = raw_addr.trim();
        if t.is_empty() { DEFAULT_SERVER_ADDR } else { t }
    };
    let target_norm = normalize_addr(addr);
    let icon_b64 = SERVER_ICON_B64.trim();

    let path = game_dir.join("servers.dat");
    let (root_name, mut root_fields, backed_up) = if path.is_file() {
        match fs::read(&path).ok().and_then(|b| parse_root(&b).ok()) {
            Some((name, fields)) => (name, fields, false),
            None => {
                let bak = game_dir.join("servers.dat.bak");
                if !bak.exists() {
                    fs::copy(&path, &bak).ok();
                }
                (String::new(), Vec::new(), true)
            }
        }
    } else {
        (String::new(), Vec::new(), false)
    };

    let servers_slot = root_fields.iter().position(|(k, _)| k == "servers");
    let mut entries: Vec<Tag> = match servers_slot {
        Some(idx) => match &root_fields[idx].1 {
            Tag::List(_, list) => list.clone(),
            _ => Vec::new(),
        },
        None => Vec::new(),
    };

    let mut changed = backed_up;
    let mut found = false;
    for entry in &mut entries {
        if let Tag::Compound(fields) = entry {
            let ip_norm = get_string_field(fields, "ip")
                .map(normalize_addr)
                .unwrap_or_default();
            if ip_norm == target_norm {
                found = true;
                if get_string_field(fields, "name").map(str::trim).unwrap_or("").is_empty() {
                    changed |= set_string_field(fields, "name", OFFICIAL_SERVER_NAME.to_string());
                }
                if set_string_field(fields, "icon", icon_b64.to_string()) {
                    changed = true;
                }
                if set_byte_field(fields, "acceptTextures", 1) {
                    changed = true;
                }
                break;
            }
        }
    }

    if !found {
        entries.insert(
            0,
            Tag::Compound(vec![
                ("name".to_string(), Tag::String(OFFICIAL_SERVER_NAME.to_string())),
                ("ip".to_string(), Tag::String(addr.to_string())),
                ("icon".to_string(), Tag::String(icon_b64.to_string())),
                ("acceptTextures".to_string(), Tag::Byte(1)),
            ]),
        );
        changed = true;
    }

    if !changed {
        return Ok(false);
    }

    let list_tag = Tag::List(TAG_COMPOUND, entries);
    if let Some(idx) = servers_slot {
        root_fields[idx].1 = list_tag;
    } else {
        root_fields.push(("servers".to_string(), list_tag));
    }

    let bytes = serialize_root(&root_name, &root_fields)?;
    fs::create_dir_all(game_dir).map_err(|e| format!("Не удалось создать папку игры: {}", e))?;
    let tmp = game_dir.join("servers.dat.tmp");
    fs::write(&tmp, &bytes).map_err(|e| format!("Не удалось записать servers.dat.tmp: {}", e))?;
    fs::rename(&tmp, &path).map_err(|e| {
        let _ = fs::remove_file(&tmp);
        format!("Не удалось обновить servers.dat: {}", e)
    })?;
    Ok(true)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_dir(tag: &str) -> std::path::PathBuf {
        let d = std::env::temp_dir().join(format!(
            "cm_servers_dat_{}_{}",
            tag,
            uuid::Uuid::new_v4().simple()
        ));
        fs::create_dir_all(&d).unwrap();
        d
    }

    #[test]
    fn creates_fresh_servers_dat_with_icon_and_is_idempotent() {
        let dir = temp_dir("fresh");
        assert!(ensure_official_server(&dir, "copimine.ru").unwrap());
        assert!(!ensure_official_server(&dir, "copimine.ru").unwrap());

        let raw = fs::read(dir.join("servers.dat")).unwrap();
        let (root_name, fields) = parse_root(&raw).unwrap();
        assert_eq!(root_name, "");
        let list = match &fields.iter().find(|(k, _)| k == "servers").unwrap().1 {
            Tag::List(id, items) => {
                assert_eq!(*id, TAG_COMPOUND);
                items
            }
            _ => panic!("expected list"),
        };
        assert_eq!(list.len(), 1);
        if let Tag::Compound(s) = &list[0] {
            assert_eq!(get_string_field(s, "name"), Some(OFFICIAL_SERVER_NAME));
            assert_eq!(get_string_field(s, "ip"), Some("copimine.ru"));
            assert_eq!(get_string_field(s, "icon"), Some(SERVER_ICON_B64.trim()));
            assert!(s.iter().any(|(k, v)| k == "acceptTextures" && *v == Tag::Byte(1)));
        } else {
            panic!("expected compound");
        }
        assert!(SERVER_ICON_B64.trim().len() > 500);
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn preserves_other_servers_and_extra_tags() {
        let dir = temp_dir("preserve");
        let existing = vec![(
            "servers".to_string(),
            Tag::List(
                TAG_COMPOUND,
                vec![Tag::Compound(vec![
                    ("name".to_string(), Tag::String("Friend".to_string())),
                    ("ip".to_string(), Tag::String("play.example.org:25566".to_string())),
                    ("acceptTextures".to_string(), Tag::Byte(1)),
                    ("hidden".to_string(), Tag::Byte(0)),
                    ("custom".to_string(), Tag::IntArray(vec![1, 2, 3])),
                ])],
            ),
        )];
        fs::write(dir.join("servers.dat"), serialize_root("", &existing).unwrap()).unwrap();

        assert!(ensure_official_server(&dir, "copimine.ru").unwrap());
        let (_, fields) = parse_root(&fs::read(dir.join("servers.dat")).unwrap()).unwrap();
        let Tag::List(_, list) = &fields[0].1 else { panic!() };
        assert_eq!(list.len(), 2);
        let Tag::Compound(first) = &list[0] else { panic!() };
        assert_eq!(get_string_field(first, "ip"), Some("copimine.ru"));
        let Tag::Compound(second) = &list[1] else { panic!() };
        assert_eq!(get_string_field(second, "ip"), Some("play.example.org:25566"));
        assert!(second.iter().any(|(k, v)| k == "acceptTextures" && *v == Tag::Byte(1)));
        assert!(second.iter().any(|(k, v)| k == "custom" && *v == Tag::IntArray(vec![1, 2, 3])));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn updates_existing_copimine_entry_without_duplicating() {
        let dir = temp_dir("dedup");
        let existing = vec![(
            "servers".to_string(),
            Tag::List(
                TAG_COMPOUND,
                vec![Tag::Compound(vec![
                    ("name".to_string(), Tag::String("Мой Копимайн".to_string())),
                    ("ip".to_string(), Tag::String("COPIMINE.RU:25565".to_string())),
                    ("acceptTextures".to_string(), Tag::Byte(1)),
                ])],
            ),
        )];
        fs::write(dir.join("servers.dat"), serialize_root("", &existing).unwrap()).unwrap();

        assert!(ensure_official_server(&dir, "copimine.ru").unwrap());
        assert!(!ensure_official_server(&dir, "copimine.ru").unwrap());
        let (_, fields) = parse_root(&fs::read(dir.join("servers.dat")).unwrap()).unwrap();
        let Tag::List(_, list) = &fields[0].1 else { panic!() };
        assert_eq!(list.len(), 1);
        let Tag::Compound(entry) = &list[0] else { panic!() };
        assert_eq!(get_string_field(entry, "name"), Some("Мой Копимайн"));
        assert_eq!(get_string_field(entry, "icon"), Some(SERVER_ICON_B64.trim()));
        assert!(entry.iter().any(|(k, v)| k == "acceptTextures" && *v == Tag::Byte(1)));
        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn backs_up_corrupt_servers_dat_and_rewrites() {
        let dir = temp_dir("corrupt");
        fs::write(dir.join("servers.dat"), b"not-valid-nbt").unwrap();
        assert!(ensure_official_server(&dir, "copimine.ru").unwrap());
        assert!(dir.join("servers.dat.bak").is_file());
        let (_, fields) = parse_root(&fs::read(dir.join("servers.dat")).unwrap()).unwrap();
        let Tag::List(_, list) = &fields[0].1 else { panic!() };
        assert_eq!(list.len(), 1);
        let _ = fs::remove_dir_all(&dir);
    }
}
