use crate::config::{app_data_dir, is_allowed_base_url, APP_VERSION, DEFAULT_BASE_URL};
use futures_util::StreamExt;
use reqwest::{redirect, tls::Version, Client, Url};
use serde::{Deserialize, Serialize};
use sha1::Sha1;
use sha2::{Digest, Sha256};
use std::fs;
use std::io::Write;
use std::net::IpAddr;
use std::path::{Path, PathBuf};
use std::sync::RwLock;
use std::time::{Duration, Instant};

const MAX_AVATAR_BYTES: usize = 64 * 1024;
const MAX_DOWNLOAD_BLOCK_SIZE: u64 = 8 * 1024 * 1024;
const MAX_DOWNLOAD_TOTAL_BYTES: u64 = 512 * 1024 * 1024;

pub fn is_valid_semver(v: &str) -> bool {
    let s = v.trim();
    let s = s.strip_prefix('v').unwrap_or(s);
    let mut parts = s.split('.');
    let mut count = 0usize;
    for p in &mut parts {
        if p.is_empty() || p.len() > 6 || !p.bytes().all(|b| b.is_ascii_digit()) {
            return false;
        }
        count += 1;
    }
    count == 3
}

pub fn is_global_peer_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => {
            let o = v4.octets();
            let is_cgnat = o[0] == 100 && (64..=127).contains(&o[1]);
            let is_doc = (o[0] == 192 && o[1] == 0 && o[2] == 2)
                || (o[0] == 198 && o[1] == 51 && o[2] == 100)
                || (o[0] == 203 && o[1] == 0 && o[2] == 113);
            let is_bench = o[0] == 198 && (o[1] == 18 || o[1] == 19);
            let is_reserved = o[0] >= 240;
            !v4.is_loopback()
                && !v4.is_private()
                && !v4.is_link_local()
                && !v4.is_multicast()
                && !v4.is_broadcast()
                && !v4.is_unspecified()
                && !is_cgnat
                && !is_doc
                && !is_bench
                && !is_reserved
        }
        IpAddr::V6(v6) => {
            if let Some(mapped) = v6.to_ipv4_mapped() {
                return is_global_peer_ip(IpAddr::V4(mapped));
            }
            let seg0 = v6.segments()[0];
            let is_unique_local = (seg0 & 0xfe00) == 0xfc00;
            let is_link_local = (seg0 & 0xffc0) == 0xfe80;
            let is_doc = seg0 == 0x2001 && v6.segments()[1] == 0x0db8;
            !v6.is_loopback()
                && !v6.is_unspecified()
                && !v6.is_multicast()
                && !is_unique_local
                && !is_link_local
                && !is_doc
        }
    }
}

pub fn is_safe_download_url(raw: &str) -> bool {
    let Ok(parsed) = Url::parse(raw.trim()) else {
        return false;
    };
    if !parsed.username().is_empty() || parsed.password().is_some() {
        return false;
    }
    let host = parsed.host_str().unwrap_or("").to_ascii_lowercase();
    if host.is_empty() {
        return false;
    }
    #[cfg(any(debug_assertions, test))]
    if (parsed.scheme() == "http" || parsed.scheme() == "https")
        && (host == "127.0.0.1" || host == "localhost" || host == "::1")
    {
        return true;
    }
    if parsed.scheme() != "https" {
        return false;
    }
    if host == "localhost" || host.ends_with(".local") || host.ends_with(".internal") {
        return false;
    }
    let clean_ip = host.trim_start_matches('[').trim_end_matches(']');
    if let Ok(ip) = clean_ip.parse::<IpAddr>() {
        return is_global_peer_ip(ip);
    }
    true
}

pub fn safe_download_temp_path(dest: &Path) -> PathBuf {
    let name = dest
        .file_name()
        .and_then(|x| x.to_str())
        .unwrap_or("file");
    let pid = std::process::id();
    let suffix = uuid::Uuid::new_v4().simple();
    dest.with_file_name(format!("{}.{}.{}.download.tmp", name, pid, suffix))
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthTokens {
    pub access_token: String,
    pub refresh_token: String,
}

pub fn unwrap_me_account(v: serde_json::Value) -> serde_json::Value {
    if let Some(acct) = v.get("account") {
        if acct.is_object() {
            return acct.clone();
        }
    }
    v
}

pub fn encode_base64(input: &[u8]) -> String {
    const TABLE: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity((input.len() + 2) / 3 * 4);
    for chunk in input.chunks(3) {
        let b0 = chunk[0] as u32;
        let b1 = if chunk.len() > 1 { chunk[1] as u32 } else { 0 };
        let b2 = if chunk.len() > 2 { chunk[2] as u32 } else { 0 };
        let triple = (b0 << 16) | (b1 << 8) | b2;
        out.push(TABLE[((triple >> 18) & 0x3f) as usize] as char);
        out.push(TABLE[((triple >> 12) & 0x3f) as usize] as char);
        out.push(if chunk.len() > 1 { TABLE[((triple >> 6) & 0x3f) as usize] as char } else { '=' });
        out.push(if chunk.len() > 2 { TABLE[(triple & 0x3f) as usize] as char } else { '=' });
    }
    out
}

pub fn png_to_data_url(bytes: &[u8]) -> Option<String> {
    if bytes.len() < 33 || bytes.len() > 64 * 1024 || !bytes.starts_with(b"\x89PNG\r\n\x1a\n") {
        return None;
    }
    Some(format!("data:image/png;base64,{}", encode_base64(bytes)))
}

pub enum ManifestFetchResult {
    NotModified,
    Updated {
        manifest: serde_json::Value,
        etag: Option<String>,
    },
    Error(String),
}

#[derive(Clone)]
pub struct ApiClient {
    http: Client,
    base_url: std::sync::Arc<RwLock<String>>,
    tokens_path: PathBuf,
    queue_path: PathBuf,
    tokens: std::sync::Arc<RwLock<AuthTokens>>,
}

pub fn parse_semver(v: &str) -> Vec<u32> {
    v.trim()
        .trim_start_matches('v')
        .split('.')
        .map(|s| s.chars().take_while(|c| c.is_ascii_digit()).collect::<String>().parse::<u32>().unwrap_or(0))
        .collect()
}

pub fn is_newer_version(remote: &str, current: &str) -> bool {
    let r = parse_semver(remote);
    let c = parse_semver(current);
    let len = r.len().max(c.len());
    for i in 0..len {
        let rv = *r.get(i).unwrap_or(&0);
        let cv = *c.get(i).unwrap_or(&0);
        if rv != cv {
            return rv > cv;
        }
    }
    false
}

impl ApiClient {
    pub fn new(base_url: String) -> Self {
        let safe_redirects = redirect::Policy::custom(|attempt| {
            if attempt.previous().len() >= 5 {
                return attempt.error("Слишком много перенаправлений.");
            }
            if !is_safe_download_url(attempt.url().as_str()) {
                return attempt.error("Заблокировано небезопасное перенаправление.");
            }
            if let Some(prev) = attempt.previous().last() {
                if prev.scheme() == "https" && attempt.url().scheme() != "https" {
                    return attempt.error("Заблокировано понижение HTTPS до HTTP.");
                }
            }
            attempt.follow()
        });

        #[allow(unused_mut)]
        let mut builder = Client::builder()
            .user_agent(format!("CopiMineLauncher/{} (Rust/Tauri)", APP_VERSION))
            .min_tls_version(Version::TLS_1_2)
            .redirect(safe_redirects)
            .pool_max_idle_per_host(32)
            .pool_idle_timeout(Duration::from_secs(90))
            .tcp_nodelay(true)
            .connect_timeout(Duration::from_secs(10))
            .timeout(Duration::from_secs(60))
            .gzip(true);
        #[cfg(not(any(debug_assertions, test)))]
        {
            builder = builder.https_only(true);
        }
        let http = builder.build().expect("HTTP client initialization failed");

        let tokens_path = app_data_dir().join("session.json");
        let queue_path = app_data_dir().join("pending_telemetry.jsonl");
        let tokens = if tokens_path.exists() {
            fs::read_to_string(&tokens_path)
                .ok()
                .and_then(|s| serde_json::from_str::<AuthTokens>(&s).ok())
                .unwrap_or_default()
        } else {
            AuthTokens::default()
        };

        let cleaned = if is_allowed_base_url(&base_url) {
            base_url.trim().trim_end_matches('/').to_string()
        } else {
            DEFAULT_BASE_URL.to_string()
        };

        Self {
            http,
            base_url: std::sync::Arc::new(RwLock::new(cleaned)),
            tokens_path,
            queue_path,
            tokens: std::sync::Arc::new(RwLock::new(tokens)),
        }
    }

    pub fn http(&self) -> &Client {
        &self.http
    }

    pub fn set_base_url(&self, url: &str) {
        let cleaned = url.trim().trim_end_matches('/');
        if is_allowed_base_url(cleaned) {
            *self.base_url.write().unwrap() = cleaned.to_string();
        }
    }

    pub fn base_url(&self) -> String {
        self.base_url.read().unwrap().clone()
    }

    pub fn resolve_url(&self, path: &str) -> String {
        if path.starts_with("https://") || path.starts_with("http://") {
            return path.to_string();
        }
        format!("{}/{}", self.base_url(), path.trim_start_matches('/'))
    }

    pub async fn fetch_avatar_data_url(&self, url: &str) -> Option<String> {
        let parsed = Url::parse(url).ok()?;
        let base = Url::parse(&self.base_url()).ok()?;
        if parsed.scheme() != base.scheme()
            || parsed.host_str() != base.host_str()
            || parsed.port_or_known_default() != base.port_or_known_default()
        {
            return None;
        }
        let resp = self
            .http
            .get(parsed)
            .header("Accept", "image/png")
            .timeout(Duration::from_secs(8))
            .send()
            .await
            .ok()?;
        if !resp.status().is_success() {
            return None;
        }
        if resp.content_length().map(|l| l > MAX_AVATAR_BYTES as u64).unwrap_or(false) {
            return None;
        }
        let mut buf: Vec<u8> = Vec::with_capacity(8192);
        let mut stream = resp.bytes_stream();
        while let Some(chunk_res) = stream.next().await {
            let chunk = chunk_res.ok()?;
            if buf.len().saturating_add(chunk.len()) > MAX_AVATAR_BYTES {
                return None;
            }
            buf.extend_from_slice(&chunk);
        }
        png_to_data_url(&buf)
    }

    pub fn get_tokens(&self) -> AuthTokens {
        self.tokens.read().unwrap().clone()
    }

    pub fn save_tokens(&self, access: String, refresh: String) {
        let t = AuthTokens {
            access_token: access,
            refresh_token: refresh,
        };
        *self.tokens.write().unwrap() = t.clone();
        if let Some(parent) = self.tokens_path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        if let Ok(json) = serde_json::to_string(&t) {
            let tmp = self.tokens_path.with_extension("json.tmp");
            if fs::write(&tmp, &json).is_ok() {
                if fs::rename(&tmp, &self.tokens_path).is_err() {
                    let _ = fs::copy(&tmp, &self.tokens_path);
                    let _ = fs::remove_file(&tmp);
                }
            }
        }
    }

    pub fn clear_tokens(&self) {
        *self.tokens.write().unwrap() = AuthTokens::default();
        let _ = fs::remove_file(&self.tokens_path);
    }

    pub async fn get_json(&self, path: &str, token: Option<&str>) -> Result<serde_json::Value, String> {
        let mut req = self.http.get(self.resolve_url(path));
        if let Some(t) = token {
            if !t.is_empty() {
                req = req.bearer_auth(t);
            }
        }
        let resp = req.send().await.map_err(|e| e.to_string())?;
        let status = resp.status();
        let data = resp.json::<serde_json::Value>().await.unwrap_or_else(|_| serde_json::json!({}));
        if status.is_client_error() || status.is_server_error() {
            let msg = data
                .get("detail")
                .and_then(|d| d.get("message"))
                .or_else(|| data.get("message"))
                .and_then(|x| x.as_str())
                .unwrap_or("API error");
            return Err(format!("{}: {}", status.as_u16(), msg));
        }
        Ok(data)
    }

    pub async fn post_json(
        &self,
        path: &str,
        body: serde_json::Value,
        token: Option<&str>,
    ) -> Result<serde_json::Value, String> {
        let mut req = self.http.post(self.resolve_url(path)).json(&body);
        if let Some(t) = token {
            if !t.is_empty() {
                req = req.bearer_auth(t);
            }
        }
        let resp = req.send().await.map_err(|e| e.to_string())?;
        let status = resp.status();
        let data = resp.json::<serde_json::Value>().await.unwrap_or_else(|_| serde_json::json!({}));
        if status.is_client_error() || status.is_server_error() {
            let msg = data
                .get("detail")
                .and_then(|d| d.get("message"))
                .or_else(|| data.get("message"))
                .and_then(|x| x.as_str())
                .unwrap_or("API error");
            return Err(format!("{}: {}", status.as_u16(), msg));
        }
        Ok(data)
    }

    pub async fn get_manifest(&self) -> serde_json::Value {
        let response=self.http.get(self.resolve_url("/api/v1/launcher/manifest"))
            .header(reqwest::header::CACHE_CONTROL,"no-cache, no-store, max-age=0")
            .header(reqwest::header::PRAGMA,"no-cache")
            .timeout(Duration::from_secs(12)).send().await;
        if let Ok(resp)=response { if resp.status().is_success() {
            if let Ok(v)=resp.json::<serde_json::Value>().await {
                if v.get("ok").and_then(|x|x.as_bool())==Some(true) {return v;}
            }
        }}
        serde_json::json!({"ok":false,"minecraft":"26.4","fabricLoader":"0.20.1","javaMin":25,"serverAddress":"copimine.ru","styling":{}})
    }

    pub async fn fetch_manifest_if_changed(&self, if_none_match: Option<&str>) -> ManifestFetchResult {
        let mut req = self
            .http
            .get(self.resolve_url("/api/v1/launcher/manifest"))
            .timeout(Duration::from_secs(12));
        if let Some(etag) = if_none_match {
            let trimmed = etag.trim();
            if !trimmed.is_empty() {
                req = req.header(reqwest::header::IF_NONE_MATCH, trimmed);
            }
        }
        let resp = match req.send().await {
            Ok(r) => r,
            Err(e) => return ManifestFetchResult::Error(e.to_string()),
        };
        if resp.status() == reqwest::StatusCode::NOT_MODIFIED {
            return ManifestFetchResult::NotModified;
        }
        if !resp.status().is_success() {
            return ManifestFetchResult::Error(format!("HTTP {}", resp.status().as_u16()));
        }
        let etag = resp
            .headers()
            .get(reqwest::header::ETAG)
            .and_then(|v| v.to_str().ok())
            .map(|s| s.to_string());
        match resp.json::<serde_json::Value>().await {
            Ok(v) if v.get("ok").and_then(|x| x.as_bool()) == Some(true) => {
                ManifestFetchResult::Updated { manifest: v, etag }
            }
            Ok(_) => ManifestFetchResult::Error("invalid_manifest".to_string()),
            Err(e) => ManifestFetchResult::Error(e.to_string()),
        }
    }

    pub async fn get_public_status(&self) -> serde_json::Value {
        match self.get_json("/api/v6/state", None).await {
            Ok(data) => {
                let game = data.get("game").cloned().unwrap_or_else(|| serde_json::json!({}));
                let cfg = data.get("config").cloned().unwrap_or_else(|| serde_json::json!({}));
                let online = game
                    .get("online")
                    .or_else(|| cfg.get("online"))
                    .and_then(|x| x.as_bool())
                    .unwrap_or(false);
                let players = game
                    .get("players")
                    .or_else(|| cfg.get("playersOnline"))
                    .and_then(|x| x.as_i64())
                    .unwrap_or(0);
                let max_players = game
                    .get("maxPlayers")
                    .or_else(|| cfg.get("maxPlayers"))
                    .and_then(|x| x.as_i64())
                    .unwrap_or(100);
                serde_json::json!({
                    "ok": true,
                    "online": online,
                    "players": players,
                    "maxPlayers": max_players,
                    "address": "copimine.ru"
                })
            }
            Err(e) => serde_json::json!({
                "ok": false,
                "online": false,
                "players": 0,
                "maxPlayers": 50,
                "address": "copimine.ru",
                "error": e
            }),
        }
    }

    pub async fn fetch_profile_and_bans(&self) -> (Option<serde_json::Value>, serde_json::Value) {
        let mut tokens = self.get_tokens();
        if tokens.access_token.is_empty() {
            return (None, serde_json::json!({"ok": true, "banned": false, "bans": []}));
        }
        let me_res = self.get_json("/api/v1/launcher/me", Some(&tokens.access_token)).await;
        let me = match me_res {
            Ok(v) => Some(unwrap_me_account(v)),
            Err(err) if err.starts_with("401") && !tokens.refresh_token.is_empty() => {
                if let Ok(ref_data) = self
                    .post_json(
                        "/api/v1/launcher/token/refresh",
                        serde_json::json!({ "refreshToken": tokens.refresh_token }),
                        None,
                    )
                    .await
                {
                    if let Some(new_acc) = ref_data.get("accessToken").and_then(|x| x.as_str()) {
                        let new_ref = ref_data
                            .get("refreshToken")
                            .and_then(|x| x.as_str())
                            .unwrap_or(&tokens.refresh_token)
                            .to_string();
                        self.save_tokens(new_acc.to_string(), new_ref);
                        tokens = self.get_tokens();
                        self.get_json("/api/v1/launcher/me", Some(&tokens.access_token))
                            .await
                            .ok()
                            .map(unwrap_me_account)
                    } else {
                        self.clear_tokens();
                        None
                    }
                } else {
                    self.clear_tokens();
                    None
                }
            }
            Err(_) => None,
        };

        let fresh_tok = self.get_tokens();
        let bans = if me.is_some() && !fresh_tok.access_token.is_empty() {
            self.get_json("/api/v1/launcher/bans", Some(&fresh_tok.access_token))
                .await
                .unwrap_or_else(|_| serde_json::json!({"ok": true, "banned": false, "bans": []}))
        } else {
            serde_json::json!({"ok": true, "banned": false, "bans": []})
        };
        (me, bans)
    }

    fn enqueue_telemetry(&self, event_type: &str, payload: &serde_json::Value) {
        if let Some(parent) = self.queue_path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        let rec = serde_json::json!({ "eventType": event_type, "payload": payload });
        if let Ok(mut fh) = fs::OpenOptions::new().create(true).append(true).open(&self.queue_path) {
            let _ = writeln!(fh, "{}", rec);
        }
    }

    pub async fn flush_telemetry(&self) -> usize {
        let tokens = self.get_tokens();
        if tokens.access_token.is_empty() || !self.queue_path.exists() {
            return 0;
        }
        let raw = match fs::read_to_string(&self.queue_path) {
            Ok(s) => s,
            Err(_) => return 0,
        };
        let mut remaining: Vec<String> = Vec::new();
        let mut sent = 0usize;
        let mut stopped = false;
        for line in raw.lines() {
            let trimmed = line.trim();
            if trimmed.is_empty() {
                continue;
            }
            if stopped {
                remaining.push(trimmed.to_string());
                continue;
            }
            let Ok(v) = serde_json::from_str::<serde_json::Value>(trimmed) else {
                continue;
            };
            let ev = v.get("eventType").and_then(|x| x.as_str()).unwrap_or("");
            // Old unbound security events cannot safely be attributed to whichever account is signed in now.
            if ev == "anticheat_violation" { remaining.push(trimmed.to_string()); continue; }
            let mut pl = v.get("payload").cloned().unwrap_or_else(|| serde_json::json!({}));
            if let Some(obj) = pl.as_object_mut() {
                obj.insert("eventType".into(), serde_json::json!(ev));
                obj.insert("launcherVersion".into(), serde_json::json!(APP_VERSION));
            }
            match self.post_json("/api/v1/launcher/telemetry", pl, Some(&tokens.access_token)).await {
                Ok(_) => sent += 1,
                Err(e) if e.starts_with("400") || e.starts_with("422") => {}
                Err(_) => {
                    stopped = true;
                    remaining.push(trimmed.to_string());
                }
            }
        }
        if remaining.is_empty() {
            let _ = fs::remove_file(&self.queue_path);
        } else {
            let _ = fs::write(&self.queue_path, remaining.join("\n") + "\n");
        }
        sent
    }

    pub async fn post_telemetry(&self, event_type: &str, mut payload: serde_json::Value) -> Option<serde_json::Value> {
        let tokens = self.get_tokens();
        if tokens.access_token.is_empty() {
            self.enqueue_telemetry(event_type, &payload);
            return None;
        }
        if let Some(obj) = payload.as_object_mut() {
            obj.insert("eventType".into(), serde_json::json!(event_type));
            obj.insert("launcherVersion".into(), serde_json::json!(APP_VERSION));
        }
        match self
            .post_json("/api/v1/launcher/telemetry", payload.clone(), Some(&tokens.access_token))
            .await
        {
            Ok(val) => Some(val),
            Err(err) => {
                if !err.starts_with("403") {
                    self.enqueue_telemetry(event_type, &payload);
                }
                None
            }
        }
    }

    pub async fn download_file<F>(
        &self,
        url: &str,
        dest: &Path,
        expected_sha256: &str,
        expected_sha1: &str,
        mut on_progress: F,
    ) -> Result<(u64, String, String), String>
    where
        F: FnMut(u64, u64, f64, f64),
    {
        let full_url = self.resolve_url(url);
        if !is_safe_download_url(&full_url) {
            return Err("Небезопасный адрес загрузки (разрешён только HTTPS).".into());
        }
        if let Some(parent) = dest.parent() {
            fs::create_dir_all(parent).map_err(|e| e.to_string())?;
        }
        let tmp = safe_download_temp_path(dest);

        let resp = self
            .http
            .get(&full_url)
            .timeout(Duration::from_secs(300))
            .send()
            .await
            .map_err(|e| format!("Ошибка загрузки {}: {}", full_url, e))?;
        if !resp.status().is_success() {
            return Err(format!("HTTP {} при загрузке {}", resp.status(), full_url));
        }
        let total = resp.content_length().unwrap_or(0);
        let mut file = fs::File::create(&tmp).map_err(|e| e.to_string())?;
        let mut h256 = Sha256::new();
        let mut h1 = Sha1::new();
        let mut downloaded: u64 = 0;
        let started = Instant::now();
        let mut last_cb = Instant::now();

        let mut stream = resp.bytes_stream();
        while let Some(chunk_res) = stream.next().await {
            let chunk = chunk_res.map_err(|e| {
                let _ = fs::remove_file(&tmp);
                e.to_string()
            })?;
            downloaded = downloaded.saturating_add(chunk.len() as u64);
            if downloaded > MAX_DOWNLOAD_TOTAL_BYTES {
                let _ = fs::remove_file(&tmp);
                return Err("Размер загружаемого файла превысил безопасный лимит.".into());
            }
            file.write_all(&chunk).map_err(|e| {
                let _ = fs::remove_file(&tmp);
                e.to_string()
            })?;
            h256.update(&chunk);
            h1.update(&chunk);
            if last_cb.elapsed() >= Duration::from_millis(80) || (total > 0 && downloaded >= total) {
                last_cb = Instant::now();
                let secs = started.elapsed().as_secs_f64().max(0.05);
                let mbps = (downloaded as f64 / secs) / (1024.0 * 1024.0);
                let pct = if total > 0 {
                    (downloaded as f64 * 100.0 / total as f64).min(100.0)
                } else {
                    0.0
                };
                on_progress(downloaded, total, (mbps * 10.0).round() / 10.0, (pct * 10.0).round() / 10.0);
            }
        }
        file.flush().map_err(|e| e.to_string())?;
        drop(file);

        let actual_256 = hex::encode(h256.finalize());
        let actual_1 = hex::encode(h1.finalize());
        if !expected_sha256.is_empty() && actual_256 != expected_sha256.to_ascii_lowercase() {
            let _ = fs::remove_file(&tmp);
            return Err("Файл скачался с ошибкой. Попробуйте ещё раз.".into());
        }
        if !expected_sha1.is_empty() && actual_1 != expected_sha1.to_ascii_lowercase() {
            let _ = fs::remove_file(&tmp);
            return Err(format!("Не совпал SHA-1 для {:?}", dest.file_name().unwrap_or_default()));
        }
        fs::rename(&tmp, dest).map_err(|e| {
            let _ = fs::remove_file(&tmp);
            e.to_string()
        })?;
        Ok((downloaded, actual_256, actual_1))
    }

    /// Parallel HTTP Range block downloader with per-block SHA-256 verification.
    /// Falls back transparently to single-stream `download_file` if server omits 206 Partial Content
    /// or block metadata is unavailable.
    #[allow(clippy::too_many_arguments)]
    pub async fn download_file_chunked<F>(
        &self,
        url: &str,
        dest: &Path,
        expected_sha256: &str,
        total_bytes_hint: u64,
        block_size: u64,
        block_hashes: &[String],
        mut on_progress: F,
    ) -> Result<(u64, String, String), String>
    where
        F: FnMut(u64, u64, f64, f64),
    {
        if block_size == 0
            || block_size > MAX_DOWNLOAD_BLOCK_SIZE
            || block_hashes.is_empty()
            || total_bytes_hint < 2 * 1024 * 1024
            || total_bytes_hint > MAX_DOWNLOAD_TOTAL_BYTES
            || (block_hashes.len() as u64).saturating_mul(block_size) < total_bytes_hint
        {
            return self.download_file(url, dest, expected_sha256, "", on_progress).await;
        }
        let full_url = self.resolve_url(url);
        if !is_safe_download_url(&full_url) {
            return Err("Небезопасный адрес загрузки (разрешён только HTTPS).".into());
        }
        if let Some(parent) = dest.parent() {
            fs::create_dir_all(parent).map_err(|e| e.to_string())?;
        }

        // Probe 1 byte for HTTP 206 support instead of downloading & discarding full block 0
        let probe_ok = match self
            .http
            .get(&full_url)
            .header("Range", "bytes=0-0")
            .timeout(Duration::from_secs(15))
            .send()
            .await
        {
            Ok(r) => r.status() == reqwest::StatusCode::PARTIAL_CONTENT,
            Err(_) => false,
        };
        if !probe_ok {
            return self.download_file(url, dest, expected_sha256, "", on_progress).await;
        }

        let n_blocks = block_hashes.len();
        let blocks: Vec<(usize, u64, u64, String)> = (0..n_blocks)
            .filter_map(|i| {
                let start = (i as u64) * block_size;
                if start >= total_bytes_hint {
                    return None;
                }
                let end = (start + block_size).min(total_bytes_hint) - 1;
                Some((i, start, end, block_hashes[i].to_ascii_lowercase()))
            })
            .collect();

        let started = Instant::now();
        let dl_bytes = std::sync::Arc::new(std::sync::atomic::AtomicU64::new(0));
        let client = self.http.clone();
        let dl_url = full_url.clone();

        use futures_util::stream::{self, StreamExt as _};
        let mut s = stream::iter(blocks.into_iter().map(|(i, start, end, expected_blk)| {
            let client = client.clone();
            let dl_url = dl_url.clone();
            let dl_bytes = dl_bytes.clone();
            async move {
                for attempt in 0..3 {
                    let resp = client
                        .get(&dl_url)
                        .header("Range", format!("bytes={}-{}", start, end))
                        .timeout(Duration::from_secs(90))
                        .send()
                        .await;
                    let Ok(r) = resp else {
                        if attempt < 2 { continue; }
                        return Err(format!("Ошибка сети на блоке {}", i));
                    };
                    if r.status() != reqwest::StatusCode::PARTIAL_CONTENT {
                        if attempt < 2 { continue; }
                        return Err(format!("HTTP {} на блоке {}", r.status(), i));
                    }
                    let expected_len = (end - start + 1) as usize;
                    let mut buf: Vec<u8> = Vec::with_capacity(expected_len.min(block_size as usize));
                    let mut bstream = r;
                    let mut ok_read = true;
                    while let Ok(Some(chunk)) = bstream.chunk().await {
                        if buf.len().saturating_add(chunk.len()) > expected_len {
                            ok_read = false;
                            break;
                        }
                        buf.extend_from_slice(&chunk);
                    }
                    if !ok_read || buf.len() != expected_len {
                        if attempt < 2 { continue; }
                        return Err(format!("Некорректный размер блока {}", i));
                    }
                    let got = hex::encode(Sha256::digest(&buf));
                    if got == expected_blk {
                        dl_bytes.fetch_add(buf.len() as u64, std::sync::atomic::Ordering::Relaxed);
                        return Ok((i, buf));
                    }
                    if attempt == 2 {
                        return Err("Часть файла скачалась с ошибкой. Попробуйте ещё раз.".into());
                    }
                }
                Err(format!("Блок {} не загружен", i))
            }
        }))
        .buffer_unordered(8);

        let mut ordered: Vec<Option<Vec<u8>>> = vec![None; n_blocks];
        while let Some(r) = s.next().await {
            let (idx, bytes) = r?;
            ordered[idx] = Some(bytes);
            let done = dl_bytes.load(std::sync::atomic::Ordering::Relaxed);
            let secs = started.elapsed().as_secs_f64().max(0.05);
            let mbps = (done as f64 / secs) / (1024.0 * 1024.0);
            let pct = (done as f64 * 100.0 / total_bytes_hint.max(1) as f64).min(100.0);
            on_progress(done, total_bytes_hint, (mbps * 10.0).round() / 10.0, (pct * 10.0).round() / 10.0);
        }

        let tmp = safe_download_temp_path(dest);
        let mut file = fs::File::create(&tmp).map_err(|e| e.to_string())?;
        let mut h256 = Sha256::new();
        let mut h1 = Sha1::new();
        let mut written: u64 = 0;
        for (i, slot) in ordered.into_iter().enumerate() {
            let Some(chunk) = slot else {
                drop(file);
                let _ = fs::remove_file(&tmp);
                return Err(format!("Отсутствует блок {}", i));
            };
            file.write_all(&chunk).map_err(|e| e.to_string())?;
            h256.update(&chunk);
            h1.update(&chunk);
            written += chunk.len() as u64;
        }
        file.flush().map_err(|e| e.to_string())?;
        drop(file);

        if written != total_bytes_hint {
            let _ = fs::remove_file(&tmp);
            return Err("Неполный размер файла после сборки блоков.".into());
        }
        let actual_256 = hex::encode(h256.finalize());
        let actual_1 = hex::encode(h1.finalize());
        if expected_sha256.len() != 64 || actual_256 != expected_sha256.to_ascii_lowercase() {
            let _ = fs::remove_file(&tmp);
            return Err("Файл скачался с ошибкой. Попробуйте ещё раз.".into());
        }
        fs::rename(&tmp, dest).map_err(|e| {
            let _ = fs::remove_file(&tmp);
            e.to_string()
        })?;
        Ok((written, actual_256, actual_1))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn semver_comparison_never_downgrades_rust_v2() {
        assert!(!is_newer_version("1.0.0", "2.0.0"));
        assert!(!is_newer_version("2.0.0", "2.0.0"));
        assert!(is_newer_version("2.0.1", "2.0.0"));
        assert!(is_newer_version("2.1.0", "2.0.9"));
        assert!(is_newer_version("v3.0.0", "2.9.9"));
    }

    #[test]
    fn unwraps_nested_me_account_object() {
        let wrapped = serde_json::json!({
            "ok": true,
            "account": { "userId": "u1", "login": "unix", "linked": true, "mcName": "SudoKillDash9" }
        });
        let u = unwrap_me_account(wrapped);
        assert_eq!(u.get("login").and_then(|x| x.as_str()), Some("unix"));
        assert_eq!(u.get("mcName").and_then(|x| x.as_str()), Some("SudoKillDash9"));
    }

    #[test]
    fn encodes_png_data_url_and_rejects_non_png() {
        assert_eq!(encode_base64(b"Man"), "TWFu");
        assert_eq!(encode_base64(b"Ma"), "TWE=");
        assert_eq!(encode_base64(b"M"), "TQ==");
        let mut fake_png = b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR".to_vec();
        fake_png.resize(64, 0x42);
        let url = png_to_data_url(&fake_png).unwrap();
        assert!(url.starts_with("data:image/png;base64,iVBORw0KGgo"));
        assert!(png_to_data_url(b"<html>not png</html>").is_none());
    }

    #[test]
    fn computes_block_sha256_matching_server_format() {
        let h = hex::encode(Sha256::digest(b"abc"));
        assert_eq!(h, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    #[test]
    fn telemetry_queue_persists_events() {
        let dir = std::env::temp_dir().join(format!("cm-api-test-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();
        let client = ApiClient {
            http: Client::new(),
            base_url: std::sync::Arc::new(RwLock::new(DEFAULT_BASE_URL.into())),
            tokens_path: dir.join("session.json"),
            queue_path: dir.join("pending.jsonl"),
            tokens: std::sync::Arc::new(RwLock::new(AuthTokens::default())),
        };
        client.enqueue_telemetry("launch_start", &serde_json::json!({"mcVersion":"26.4"}));
        let txt = fs::read_to_string(dir.join("pending.jsonl")).unwrap();
        let _ = fs::remove_dir_all(&dir);
        assert!(txt.contains("launch_start"));
        assert!(txt.contains("26.4"));
    }

    #[test]
    fn validates_semver_and_rejects_traversal() {
        assert!(is_valid_semver("2.0.1"));
        assert!(is_valid_semver("v2.10.3"));
        assert!(!is_valid_semver("2.0.1/../../evil"));
        assert!(!is_valid_semver("2.0.1\\evil"));
        assert!(!is_valid_semver("2.0"));
        assert!(!is_valid_semver("2.0.1-alpha"));
    }

    #[test]
    fn filters_non_global_peer_ips_and_unsafe_urls() {
        for bad in ["127.0.0.1", "10.0.0.1", "172.16.0.5", "192.168.1.2", "169.254.169.254", "100.65.0.1", "::1", "::ffff:127.0.0.1", "fe80::1", "fc00::1"] {
            let ip: IpAddr = bad.parse().unwrap();
            assert!(!is_global_peer_ip(ip), "must reject {}", bad);
        }
        for good in ["90.188.117.117", "1.1.1.1", "100.63.255.255", "100.128.0.1", "2001:4860:4860::8888"] {
            let ip: IpAddr = good.parse().unwrap();
            assert!(is_global_peer_ip(ip), "must allow {}", good);
        }
        assert!(is_safe_download_url("https://copimine.ru/api/v1/launcher/manifest"));
        assert!(!is_safe_download_url("http://copimine.ru/file.jar"));
        assert!(!is_safe_download_url("https://169.254.169.254/latest/meta-data"));
        assert!(!is_safe_download_url("https://10.0.0.1/file.jar"));
        assert!(is_allowed_base_url("https://copimine.ru"));
        assert!(!is_allowed_base_url("https://evil.example.com"));
        assert!(!is_allowed_base_url("http://copimine.ru"));
    }

    #[test]
    fn safe_temp_paths_do_not_collide_by_extension() {
        let a = safe_download_temp_path(Path::new("mods/foo.jar"));
        let b = safe_download_temp_path(Path::new("mods/foo.zip"));
        assert_ne!(a, b);
        assert!(a.to_string_lossy().contains("foo.jar."));
    }
}
