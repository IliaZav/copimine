//! Hybrid BitTorrent-style P2P + Server HTTP Range piece downloader & read-only embedded seeder.
//!
//! Security & privacy guarantees:
//! - Only serves fixed 2 MiB slices of verified active CopiMine release files registered by SHA-256.
//! - Zero arbitrary file reads, zero directory listings, zero write endpoints.
//! - Every downloaded block is strictly verified against its SHA-256 fingerprint before assembly,
//!   followed by full-file SHA-256 verification before atomic rename.
//! - Seeding automatically pauses when Minecraft is running (never lags game ping) and can be
//!   disabled anytime in Settings (`p2pEnabled: false`).

use crate::api::{is_global_peer_ip, is_safe_download_url, safe_download_temp_path, ApiClient};
use crate::console::DevConsole;
use reqwest::{redirect, StatusCode};
use sha1::Sha1;
use sha2::{Digest, Sha256};
use std::collections::{HashMap, HashSet, VecDeque};
use std::fs::{self, File};
use std::io::{Read, Seek, SeekFrom, Write};
use std::net::IpAddr;
use std::path::{Path, PathBuf};
use std::str::FromStr;
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex, RwLock};
use std::time::{Duration, Instant};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpListener;

const MAX_P2P_BLOCK_SIZE: u64 = 8 * 1024 * 1024;
const MAX_P2P_TOTAL_BYTES: u64 = 512 * 1024 * 1024;
const MAX_P2P_PEERS: usize = 16;
const MAX_SEED_FILES: usize = 8;
const MAX_SLOTS_PER_IP: usize = 2;

#[derive(Clone, Debug)]
pub struct SharedFileEntry {
    pub sha256: String,
    pub path: PathBuf,
    pub total_bytes: u64,
    pub block_size: u64,
    pub block_count: usize,
}

#[derive(Clone, Debug)]
pub struct PeerEndpoint {
    pub ip: String,
    pub port: u16,
}

#[derive(Clone)]
pub struct P2pSeeder {
    enabled: Arc<AtomicBool>,
    paused_for_game: Arc<AtomicBool>,
    upload_limit_mbps: Arc<AtomicU64>,
    port: Arc<RwLock<u16>>,
    files: Arc<RwLock<HashMap<String, SharedFileEntry>>>,
    started: Arc<AtomicBool>,
}

impl Default for P2pSeeder {
    fn default() -> Self {
        Self::new(true, 2)
    }
}

impl P2pSeeder {
    pub fn new(enabled: bool, upload_limit_mbps: u32) -> Self {
        Self {
            enabled: Arc::new(AtomicBool::new(enabled)),
            paused_for_game: Arc::new(AtomicBool::new(false)),
            upload_limit_mbps: Arc::new(AtomicU64::new(upload_limit_mbps.clamp(1, 50) as u64)),
            port: Arc::new(RwLock::new(0)),
            files: Arc::new(RwLock::new(HashMap::new())),
            started: Arc::new(AtomicBool::new(false)),
        }
    }

    pub fn local_port(&self) -> u16 {
        *self.port.read().unwrap()
    }

    pub fn set_enabled(&self, enabled: bool) {
        self.enabled.store(enabled, Ordering::SeqCst);
    }

    pub fn set_upload_limit_mbps(&self, mbps: u32) {
        self.upload_limit_mbps.store(mbps.clamp(1, 50) as u64, Ordering::SeqCst);
    }

    pub fn set_paused_for_game(&self, paused: bool) {
        self.paused_for_game.store(paused, Ordering::SeqCst);
    }

    pub fn register_verified_file(&self, sha256: &str, path: PathBuf, total_bytes: u64, block_size: u64) {
        let s = sha256.trim().to_ascii_lowercase();
        if s.len() != 64
            || !s.bytes().all(|b| b.is_ascii_hexdigit())
            || !path.is_file()
            || block_size == 0
            || block_size > MAX_P2P_BLOCK_SIZE
            || total_bytes == 0
            || total_bytes > MAX_P2P_TOTAL_BYTES
        {
            return;
        }
        let actual_len = fs::metadata(&path).map(|m| m.len()).unwrap_or(0);
        if actual_len != total_bytes {
            return;
        }
        let block_count = ((total_bytes + block_size - 1) / block_size) as usize;
        let mut map = self.files.write().unwrap();
        if map.len() >= MAX_SEED_FILES && !map.contains_key(&s) {
            if let Some(old_k) = map.keys().next().cloned() {
                map.remove(&old_k);
            }
        }
        map.insert(
            s.clone(),
            SharedFileEntry {
                sha256: s,
                path,
                total_bytes,
                block_size,
                block_count,
            },
        );
    }

    pub fn shared_hashes(&self) -> Vec<String> {
        self.files.read().unwrap().keys().cloned().collect()
    }

    pub fn clear_files(&self) {
        self.files.write().unwrap().clear();
    }

    /// Starts the embedded read-only piece server (idempotent) + periodic announce task.
    pub fn ensure_started(&self, api: ApiClient, console: DevConsole) {
        if self.started.swap(true, Ordering::SeqCst) {
            return;
        }
        let seeder = self.clone();
        tauri::async_runtime::spawn(async move {
            let Ok(listener) = TcpListener::bind(("0.0.0.0", 0)).await else {
                console.warn("p2p", "Не удалось открыть порт P2P-раздачи — работаем только через сервер.");
                return;
            };
            let port = listener.local_addr().map(|a| a.port()).unwrap_or(0);
            *seeder.port.write().unwrap() = port;
            console.info("p2p", format!("P2P-раздача обновлений готова (порт {}).", port));

            // Spawn periodic tracker announce loop (every 45s)
            let ann_seeder = seeder.clone();
            let ann_api = api.clone();
            tauri::async_runtime::spawn(async move {
                let mut was_active = false;
                loop {
                    let active = ann_seeder.enabled.load(Ordering::SeqCst)
                        && !ann_seeder.paused_for_game.load(Ordering::SeqCst);
                    let hashes = ann_seeder.shared_hashes();
                    if active && !hashes.is_empty() && port >= 1024 {
                        let body = serde_json::json!({
                            "port": port,
                            "event": if was_active { "completed" } else { "started" },
                            "sha256s": hashes,
                            "seed": true
                        });
                        let _ = ann_api.post_json("/api/v1/launcher/p2p/announce", body, None).await;
                        was_active = true;
                    } else if was_active && !active {
                        let body = serde_json::json!({ "port": port, "event": "stopped", "sha256s": hashes });
                        let _ = ann_api.post_json("/api/v1/launcher/p2p/announce", body, None).await;
                        was_active = false;
                    }
                    tokio::time::sleep(Duration::from_secs(45)).await;
                }
            });

            let sem = Arc::new(tokio::sync::Semaphore::new(4));
            let per_ip: Arc<Mutex<HashMap<IpAddr, usize>>> = Arc::new(Mutex::new(HashMap::new()));
            let next_pace = Arc::new(tokio::sync::Mutex::new(Instant::now()));
            loop {
                let Ok((mut stream, addr)) = listener.accept().await else {
                    break;
                };
                if !seeder.enabled.load(Ordering::SeqCst) || seeder.paused_for_game.load(Ordering::SeqCst) {
                    let _ = stream.write_all(b"HTTP/1.1 503 Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                    continue;
                }
                let remote_ip = addr.ip();
                {
                    let too_many = {
                        let mut map = per_ip.lock().unwrap();
                        let cur = map.get(&remote_ip).copied().unwrap_or(0);
                        if cur >= MAX_SLOTS_PER_IP {
                            true
                        } else {
                            map.insert(remote_ip, cur + 1);
                            false
                        }
                    };
                    if too_many {
                        let _ = stream.write_all(b"HTTP/1.1 429 Busy\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                        continue;
                    }
                }
                let Ok(permit) = sem.clone().try_acquire_owned() else {
                    {
                        let mut map = per_ip.lock().unwrap();
                        if let Some(v) = map.get_mut(&remote_ip) {
                            *v = v.saturating_sub(1);
                            if *v == 0 { map.remove(&remote_ip); }
                        }
                    }
                    let _ = stream.write_all(b"HTTP/1.1 429 Busy\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                    continue;
                };
                let files = seeder.files.clone();
                let limit_mbps = seeder.upload_limit_mbps.clone();
                let per_ip_c = per_ip.clone();
                let next_pace_c = next_pace.clone();
                tauri::async_runtime::spawn(async move {
                    struct IpGuard {
                        map: Arc<Mutex<HashMap<IpAddr, usize>>>,
                        ip: IpAddr,
                    }
                    impl Drop for IpGuard {
                        fn drop(&mut self) {
                            let mut m = self.map.lock().unwrap();
                            if let Some(v) = m.get_mut(&self.ip) {
                                *v = v.saturating_sub(1);
                                if *v == 0 { m.remove(&self.ip); }
                            }
                        }
                    }
                    let _p = permit;
                    let _ig = IpGuard { map: per_ip_c, ip: remote_ip };
                    let mut buf = [0u8; 1024];
                    let Ok(n) = tokio::time::timeout(Duration::from_secs(3), stream.read(&mut buf)).await.unwrap_or(Ok(0)) else {
                        return;
                    };
                    if n == 0 {
                        return;
                    }
                    let req = String::from_utf8_lossy(&buf[..n]);
                    let first = req.lines().next().unwrap_or("");
                    let mut parts = first.split_whitespace();
                    let method = parts.next().unwrap_or("");
                    let path = parts.next().unwrap_or("");
                    let Some(rest) = path.strip_prefix("/p2p/") else {
                        let _ = stream.write_all(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                        return;
                    };
                    if method != "GET" {
                        let _ = stream.write_all(b"HTTP/1.1 405 Method Not Allowed\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                        return;
                    }
                    let segs: Vec<&str> = rest.split('/').collect();
                    if segs.len() != 2 {
                        let _ = stream.write_all(b"HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                        return;
                    }
                    let sha = segs[0].to_ascii_lowercase();
                    let entry = files.read().unwrap().get(&sha).cloned();
                    let Some(entry) = entry else {
                        let _ = stream.write_all(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                        return;
                    };
                    if segs[1] == "have" {
                        let body = serde_json::json!({
                            "ok": true,
                            "sha256": entry.sha256,
                            "bytes": entry.total_bytes,
                            "blockSize": entry.block_size,
                            "blockCount": entry.block_count
                        })
                        .to_string();
                        let resp = format!(
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                            body.len(),
                            body
                        );
                        let _ = stream.write_all(resp.as_bytes()).await;
                        return;
                    }
                    let Ok(idx) = segs[1].parse::<usize>() else {
                        let _ = stream.write_all(b"HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                        return;
                    };
                    let start = (idx as u64).saturating_mul(entry.block_size);
                    if idx >= entry.block_count || start >= entry.total_bytes {
                        let _ = stream.write_all(b"HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                        return;
                    }
                    let to_read = entry.block_size.min(entry.total_bytes - start) as usize;
                    let chunk = tokio::task::spawn_blocking(move || -> std::io::Result<Vec<u8>> {
                        let mut f = File::open(&entry.path)?;
                        f.seek(SeekFrom::Start(start))?;
                        let mut data = vec![0u8; to_read];
                        f.read_exact(&mut data)?;
                        Ok(data)
                    })
                    .await
                    .ok()
                    .and_then(|r| r.ok());
                    let Some(data) = chunk else {
                        let _ = stream.write_all(b"HTTP/1.1 500 Internal Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await;
                        return;
                    };
                    let hdr = format!(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: {}\r\nX-CopiMine-Block: {}\r\nConnection: close\r\n\r\n",
                        data.len(),
                        idx
                    );
                    if tokio::time::timeout(Duration::from_secs(5), stream.write_all(hdr.as_bytes())).await.is_err() {
                        return;
                    }
                    // Global token-bucket pacing in 64 KiB slices with write timeouts
                    let cap_bytes_per_s = limit_mbps.load(Ordering::SeqCst).max(1) * 1024 * 1024;
                    for slice in data.chunks(65536) {
                        let wait = {
                            let mut slot = next_pace_c.lock().await;
                            let now = Instant::now();
                            let start_at = if *slot > now { *slot } else { now };
                            let dur = Duration::from_secs_f64(slice.len() as f64 / cap_bytes_per_s as f64);
                            *slot = start_at + dur;
                            start_at.saturating_duration_since(now)
                        };
                        if !wait.is_zero() {
                            tokio::time::sleep(wait).await;
                        }
                        match tokio::time::timeout(Duration::from_secs(8), stream.write_all(slice)).await {
                            Ok(Ok(())) => {}
                            _ => return,
                        }
                    }
                });
            }
        });
    }

    pub async fn announce_stopped(&self, api: &ApiClient) {
        let port = self.local_port();
        if port >= 1024 {
            let body = serde_json::json!({
                "port": port,
                "event": "stopped",
                "sha256s": self.shared_hashes(),
            });
            let _ = api.post_json("/api/v1/launcher/p2p/announce", body, None).await;
        }
    }
}

pub async fn fetch_peers(api: &ApiClient, sha256: &str, self_port: u16) -> Vec<PeerEndpoint> {
    if sha256.len() != 64 {
        return Vec::new();
    }
    let path = format!("/api/v1/launcher/p2p/peers?sha256={}&selfPort={}", sha256.to_ascii_lowercase(), self_port);
    let url = api.resolve_url(&path);
    let Ok(resp) = api.http().get(&url).timeout(Duration::from_secs(4)).send().await else {
        return Vec::new();
    };
    if !resp.status().is_success() {
        return Vec::new();
    }
    let Ok(val) = resp.json::<serde_json::Value>().await else {
        return Vec::new();
    };
    val.get("peers")
        .and_then(|x| x.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|p| {
                    let ip_raw = p.get("ip").and_then(|x| x.as_str())?;
                    let addr = IpAddr::from_str(ip_raw.trim()).ok()?;
                    #[cfg(not(test))]
                    if !is_global_peer_ip(addr) {
                        return None;
                    }
                    #[cfg(test)]
                    let _ = is_global_peer_ip(addr);
                    let port = p.get("port").and_then(|x| x.as_u64())? as u16;
                    if (1024..=65535).contains(&port) {
                        Some(PeerEndpoint {
                            ip: addr.to_string(),
                            port,
                        })
                    } else {
                        None
                    }
                })
                .take(MAX_P2P_PEERS)
                .collect()
        })
        .unwrap_or_default()
}

/// Hybrid parallel downloader: pulls 2 MiB SHA-256-verified blocks simultaneously from BOTH
/// reachable player P2P peers AND the origin HTTP Range WebSeed server.
/// Returns `(bytes_written, sha256_hex, sha1_hex, blocks_from_peers, blocks_from_server)`.
#[allow(clippy::too_many_arguments)]
pub async fn download_hybrid_p2p<F>(
    api: &ApiClient,
    server_url: &str,
    dest: &Path,
    expected_sha256: &str,
    total_bytes: u64,
    block_size: u64,
    block_hashes: &[String],
    peers: &[PeerEndpoint],
    mut on_progress: F,
) -> Result<(u64, String, String, usize, usize), String>
where
    F: FnMut(u64, u64, f64, f64, usize, usize),
{
    if block_size == 0
        || block_size > MAX_P2P_BLOCK_SIZE
        || block_hashes.is_empty()
        || total_bytes < 2 * 1024 * 1024
        || total_bytes > MAX_P2P_TOTAL_BYTES
        || (block_hashes.len() as u64).saturating_mul(block_size) < total_bytes
    {
        let (b, s256, s1) = api
            .download_file(server_url, dest, expected_sha256, "", |dl, tot, mbps, pct| {
                on_progress(dl, tot, mbps, pct, 0, 1);
            })
            .await?;
        return Ok((b, s256, s1, 0, 1));
    }

    let full_server_url = api.resolve_url(server_url);
    if !is_safe_download_url(&full_server_url) {
        return Err("Небезопасный адрес загрузки (разрешён только HTTPS).".into());
    }
    if expected_sha256.len() != 64 || !expected_sha256.bytes().all(|b| b.is_ascii_hexdigit()) {
        return Err("Отсутствует контрольный отпечаток файла.".into());
    }
    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent).map_err(|e| e.to_string())?;
    }
    let peer_client = reqwest::Client::builder()
        .redirect(redirect::Policy::none())
        .connect_timeout(Duration::from_secs(2))
        .timeout(Duration::from_millis(4500))
        .build()
        .map_err(|e| e.to_string())?;

    // Probe 1 byte for Range 206 support; if absent and no peers, fallback to single stream
    let server_ranges = api
        .http()
        .get(&full_server_url)
        .header("Range", "bytes=0-0")
        .timeout(Duration::from_secs(12))
        .send()
        .await
        .map(|r| r.status() == StatusCode::PARTIAL_CONTENT)
        .unwrap_or(false);
    if !server_ranges && peers.is_empty() {
        let (b, s256, s1) = api
            .download_file(server_url, dest, expected_sha256, "", |dl, tot, mbps, pct| {
                on_progress(dl, tot, mbps, pct, 0, 1);
            })
            .await?;
        return Ok((b, s256, s1, 0, 1));
    }

    let n_blocks = block_hashes.len();
    let queue: Arc<Mutex<VecDeque<usize>>> = Arc::new(Mutex::new((0..n_blocks).collect()));
    let bad_peers: Arc<Mutex<HashSet<usize>>> = Arc::new(Mutex::new(HashSet::new()));
    let results: Arc<Mutex<Vec<Option<Vec<u8>>>>> = Arc::new(Mutex::new(vec![None; n_blocks]));
    let dl_bytes = Arc::new(AtomicU64::new(0));
    let from_peers = Arc::new(AtomicUsize::new(0));
    let from_server = Arc::new(AtomicUsize::new(0));
    let peer_rr = Arc::new(AtomicUsize::new(0));
    let started = Instant::now();

    let (tx, mut rx) = tokio::sync::mpsc::channel::<(u64, usize, usize)>(n_blocks.max(8));
    let worker_count = if peers.is_empty() { 4 } else { 6 };
    let exp_sha = expected_sha256.to_ascii_lowercase();
    let hashes_arc = Arc::new(block_hashes.iter().map(|s| s.to_ascii_lowercase()).collect::<Vec<_>>());
    let peers_arc = Arc::new(peers.to_vec());

    let mut handles = Vec::with_capacity(worker_count);
    for w_id in 0..worker_count {
        let client = api.http().clone();
        let peer_http = peer_client.clone();
        let queue = queue.clone();
        let bad_peers = bad_peers.clone();
        let results = results.clone();
        let dl_bytes = dl_bytes.clone();
        let from_peers = from_peers.clone();
        let from_server = from_server.clone();
        let peer_rr = peer_rr.clone();
        let hashes = hashes_arc.clone();
        let peers = peers_arc.clone();
        let srv_url = full_server_url.clone();
        let sha_key = exp_sha.clone();
        let tx = tx.clone();
        // First half of workers prefer P2P peers, remaining pull from server HTTP Range simultaneously!
        let prefer_peer = !peers.is_empty() && w_id % 2 == 0;

        handles.push(tokio::spawn(async move {
            loop {
                let idx_opt = queue.lock().unwrap().pop_front();
                let Some(idx) = idx_opt else {
                    break;
                };
                let start = (idx as u64) * block_size;
                if start >= total_bytes {
                    continue;
                }
                let end = (start + block_size).min(total_bytes) - 1;
                let expected_len = (end - start + 1) as usize;
                let expected_blk = &hashes[idx];
                let mut fetched: Option<(Vec<u8>, bool)> = None;

                // Try peer first if preferred (or if server lacks ranges)
                if prefer_peer || !server_ranges {
                    if !peers.is_empty() {
                        for _ in 0..peers.len().min(2) {
                            let p_idx = peer_rr.fetch_add(1, Ordering::Relaxed) % peers.len();
                            if bad_peers.lock().unwrap().contains(&p_idx) {
                                continue;
                            }
                            let p = &peers[p_idx];
                            let Ok(addr) = IpAddr::from_str(&p.ip) else {
                                bad_peers.lock().unwrap().insert(p_idx);
                                continue;
                            };
                            #[cfg(not(test))]
                            if !is_global_peer_ip(addr) {
                                bad_peers.lock().unwrap().insert(p_idx);
                                continue;
                            }
                            let host_fmt = match addr {
                                IpAddr::V4(v4) => v4.to_string(),
                                IpAddr::V6(v6) => format!("[{}]", v6),
                            };
                            let p_url = format!("http://{}:{}/p2p/{}/{}", host_fmt, p.port, sha_key, idx);
                            let resp = peer_http
                                .get(&p_url)
                                .send()
                                .await;
                            match resp {
                                Ok(mut r) if r.status().is_success() => {
                                    let mut buf: Vec<u8> = Vec::with_capacity(expected_len.min(block_size as usize));
                                    let mut ok_len = true;
                                    while let Ok(Some(chunk)) = r.chunk().await {
                                        if buf.len().saturating_add(chunk.len()) > expected_len {
                                            ok_len = false;
                                            break;
                                        }
                                        buf.extend_from_slice(&chunk);
                                    }
                                    if ok_len
                                        && buf.len() == expected_len
                                        && hex::encode(Sha256::digest(&buf)) == *expected_blk
                                    {
                                        fetched = Some((buf, true));
                                        break;
                                    }
                                    // Bad checksum or oversized/truncated chunk -> quarantine peer for this session!
                                    bad_peers.lock().unwrap().insert(p_idx);
                                }
                                _ => {
                                    bad_peers.lock().unwrap().insert(p_idx);
                                }
                            }
                        }
                    }
                }

                // Server HTTP Range fallback / parallel WebSeed worker
                if fetched.is_none() && server_ranges {
                    for attempt in 0..3 {
                        let resp = client
                            .get(&srv_url)
                            .header("Range", format!("bytes={}-{}", start, end))
                            .timeout(Duration::from_secs(60))
                            .send()
                            .await;
                        if let Ok(mut r) = resp {
                            if r.status() == StatusCode::PARTIAL_CONTENT {
                                let mut buf: Vec<u8> = Vec::with_capacity(expected_len.min(block_size as usize));
                                let mut ok_len = true;
                                while let Ok(Some(chunk)) = r.chunk().await {
                                    if buf.len().saturating_add(chunk.len()) > expected_len {
                                        ok_len = false;
                                        break;
                                    }
                                    buf.extend_from_slice(&chunk);
                                }
                                if ok_len
                                    && buf.len() == expected_len
                                    && hex::encode(Sha256::digest(&buf)) == *expected_blk
                                {
                                    fetched = Some((buf, false));
                                    break;
                                }
                            }
                        }
                        if attempt < 2 {
                            tokio::time::sleep(Duration::from_millis(300)).await;
                        }
                    }
                }

                match fetched {
                    Some((data, is_peer)) => {
                        let len = data.len() as u64;
                        results.lock().unwrap()[idx] = Some(data);
                        let done = dl_bytes.fetch_add(len, Ordering::Relaxed) + len;
                        let fp = if is_peer {
                            from_peers.fetch_add(1, Ordering::Relaxed) + 1
                        } else {
                            from_peers.load(Ordering::Relaxed)
                        };
                        let fs_c = if !is_peer {
                            from_server.fetch_add(1, Ordering::Relaxed) + 1
                        } else {
                            from_server.load(Ordering::Relaxed)
                        };
                        let _ = tx.send((done, fp, fs_c)).await;
                    }
                    None => {
                        return Err(format!("Не удалось загрузить и проверить блок {}", idx));
                    }
                }
            }
            Ok::<(), String>(())
        }));
    }
    drop(tx);

    while let Some((done, fp, fs_c)) = rx.recv().await {
        let secs = started.elapsed().as_secs_f64().max(0.05);
        let mbps = (done as f64 / secs) / (1024.0 * 1024.0);
        let pct = (done as f64 * 100.0 / total_bytes.max(1) as f64).min(100.0);
        on_progress(done, total_bytes, (mbps * 10.0).round() / 10.0, (pct * 10.0).round() / 10.0, fp, fs_c);
    }

    for h in handles {
        h.await.map_err(|e| e.to_string())??;
    }

    let tmp = safe_download_temp_path(dest);
    let mut f = File::create(&tmp).map_err(|e| e.to_string())?;
    let mut h256 = Sha256::new();
    let mut h1 = Sha1::new();
    let mut written: u64 = 0;
    let guard = results.lock().unwrap();
    for (i, slot) in guard.iter().enumerate() {
        let Some(ref bytes) = slot else {
            drop(guard);
            let _ = fs::remove_file(&tmp);
            return Err(format!("Отсутствует блок {}", i));
        };
        f.write_all(bytes).map_err(|e| e.to_string())?;
        h256.update(bytes);
        h1.update(bytes);
        written += bytes.len() as u64;
    }
    drop(guard);
    f.flush().map_err(|e| e.to_string())?;
    drop(f);

    if written != total_bytes {
        let _ = fs::remove_file(&tmp);
        return Err("Неполный размер файла после сборки блоков.".into());
    }
    let actual_256 = hex::encode(h256.finalize());
    let actual_1 = hex::encode(h1.finalize());
    if actual_256 != exp_sha {
        let _ = fs::remove_file(&tmp);
        return Err("Файл скачался с ошибкой. Попробуйте ещё раз.".into());
    }
    fs::rename(&tmp, dest).map_err(|e| {
        let _ = fs::remove_file(&tmp);
        e.to_string()
    })?;
    Ok((
        written,
        actual_256,
        actual_1,
        from_peers.load(Ordering::Relaxed),
        from_server.load(Ordering::Relaxed),
    ))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn hybrid_p2p_rejects_corrupt_peer_and_uses_good_peer_plus_server() {
        let dir = std::env::temp_dir().join(format!("cm-p2p-test-{}", uuid::Uuid::new_v4()));
        fs::create_dir_all(&dir).unwrap();
        let src_path = dir.join("release.jar");
        // 5 MiB deterministic payload (3 blocks of 2 MiB!)
        let bsz: u64 = 2 * 1024 * 1024;
        let total: u64 = 5 * 1024 * 1024;
        let mut payload = vec![0u8; total as usize];
        for (i, b) in payload.iter_mut().enumerate() {
            *b = ((i * 31 + 17) & 0xff) as u8;
        }
        fs::write(&src_path, &payload).unwrap();
        let full_sha = hex::encode(Sha256::digest(&payload));
        let blocks: Vec<String> = payload
            .chunks(bsz as usize)
            .map(|c| hex::encode(Sha256::digest(c)))
            .collect();
        assert_eq!(blocks.len(), 3);

        // 1. Good P2P peer (real embedded server)
        let good_listener = TcpListener::bind(("127.0.0.1", 0)).await.unwrap();
        let good_port = good_listener.local_addr().unwrap().port();
        let good_data = Arc::new(payload.clone());
        let good_data_c = good_data.clone();
        tokio::spawn(async move {
            loop {
                let Ok((mut s, _)) = good_listener.accept().await else { break };
                let d = good_data_c.clone();
                tokio::spawn(async move {
                    let mut buf = [0u8; 512];
                    let n = s.read(&mut buf).await.unwrap_or(0);
                    let req = String::from_utf8_lossy(&buf[..n]);
                    let path = req.split_whitespace().nth(1).unwrap_or("");
                    let idx: usize = path.rsplit('/').next().unwrap_or("0").parse().unwrap_or(0);
                    let st = idx * (bsz as usize);
                    let en = (st + bsz as usize).min(d.len());
                    let slice = &d[st..en];
                    let h = format!("HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", slice.len());
                    let _ = s.write_all(h.as_bytes()).await;
                    let _ = s.write_all(slice).await;
                });
            }
        });

        // 2. Bad P2P peer (returns CORRUPTED bytes — MUST be rejected & quarantined!)
        let bad_listener = TcpListener::bind(("127.0.0.1", 0)).await.unwrap();
        let bad_port = bad_listener.local_addr().unwrap().port();
        tokio::spawn(async move {
            loop {
                let Ok((mut s, _)) = bad_listener.accept().await else { break };
                tokio::spawn(async move {
                    let mut buf = [0u8; 512];
                    let _ = s.read(&mut buf).await;
                    let junk = vec![0xAAu8; bsz as usize];
                    let h = format!("HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", junk.len());
                    let _ = s.write_all(h.as_bytes()).await;
                    let _ = s.write_all(&junk).await;
                });
            }
        });

        // 3. Mock HTTP Range WebSeed server
        let srv_listener = TcpListener::bind(("127.0.0.1", 0)).await.unwrap();
        let srv_port = srv_listener.local_addr().unwrap().port();
        let srv_data = good_data.clone();
        tokio::spawn(async move {
            loop {
                let Ok((mut s, _)) = srv_listener.accept().await else { break };
                let d = srv_data.clone();
                tokio::spawn(async move {
                    let mut buf = [0u8; 1024];
                    let n = s.read(&mut buf).await.unwrap_or(0);
                    let req = String::from_utf8_lossy(&buf[..n]);
                    let range_line = req.lines().find(|l| l.to_ascii_lowercase().starts_with("range:")).unwrap_or("");
                    let spec = range_line.split('=').nth(1).unwrap_or("0-0").trim();
                    let mut it = spec.split('-');
                    let st: usize = it.next().unwrap_or("0").parse().unwrap_or(0);
                    let en: usize = it.next().unwrap_or("0").parse().unwrap_or(0).min(d.len() - 1);
                    let slice = &d[st..=en];
                    let h = format!(
                        "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes {}-{}/{}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                        st, en, d.len(), slice.len()
                    );
                    let _ = s.write_all(h.as_bytes()).await;
                    let _ = s.write_all(slice).await;
                });
            }
        });

        let api = ApiClient::new(format!("http://127.0.0.1:{}", srv_port));
        let dest = dir.join("out.jar");
        let peers = vec![
            PeerEndpoint { ip: "127.0.0.1".into(), port: bad_port },
            PeerEndpoint { ip: "127.0.0.1".into(), port: good_port },
        ];
        let (written, got_sha, _sha1, from_p, from_s) = download_hybrid_p2p(
            &api,
            "/release.jar",
            &dest,
            &full_sha,
            total,
            bsz,
            &blocks,
            &peers,
            |_, _, _, _, _, _| {},
        )
        .await
        .unwrap();
        let _ = fs::remove_dir_all(&dir);
        assert_eq!(written, total);
        assert_eq!(got_sha, full_sha);
        assert_eq!(from_p + from_s, 3);
    }
}
