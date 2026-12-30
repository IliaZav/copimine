//! Seamless 1-click Loopback + PKCE S256 login (RFC 8252).
//! Zero manual codes: opens copimine.ru in the user's browser, receives a single-use
//! ticket on 127.0.0.1:<ephemeral_port>, and exchanges it with PKCE code_verifier.

use crate::api::ApiClient;
use crate::console::DevConsole;
use sha2::{Digest, Sha256};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::Duration;
use tauri::{AppHandle, Manager};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpListener;
use tokio::sync::Mutex;
use uuid::Uuid;

#[derive(Clone, Default)]
pub struct OAuthFlow {
    cancel: Arc<Mutex<Option<Arc<AtomicBool>>>>,
}

fn b64url_nopad(bytes: &[u8]) -> String {
    const TABLE: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    let mut out = String::with_capacity((bytes.len() * 4 + 2) / 3);
    let mut i = 0;
    while i < bytes.len() {
        let b0 = bytes[i] as u32;
        let b1 = if i + 1 < bytes.len() { bytes[i + 1] as u32 } else { 0 };
        let b2 = if i + 2 < bytes.len() { bytes[i + 2] as u32 } else { 0 };
        let n = (b0 << 16) | (b1 << 8) | b2;
        out.push(TABLE[((n >> 18) & 63) as usize] as char);
        out.push(TABLE[((n >> 12) & 63) as usize] as char);
        if i + 1 < bytes.len() {
            out.push(TABLE[((n >> 6) & 63) as usize] as char);
        }
        if i + 2 < bytes.len() {
            out.push(TABLE[(n & 63) as usize] as char);
        }
        i += 3;
    }
    out
}

fn ct_eq(a: &str, b: &str) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff: u8 = 0;
    for (x, y) in a.bytes().zip(b.bytes()) {
        diff |= x ^ y;
    }
    diff == 0
}

fn percent_decode(s: &str) -> String {
    let mut bytes = Vec::with_capacity(s.len());
    let b = s.as_bytes();
    let mut i = 0;
    while i < b.len() {
        if b[i] == b'%' && i + 2 < b.len() {
            if let Ok(hex) = std::str::from_utf8(&b[i + 1..i + 3]) {
                if let Ok(val) = u8::from_str_radix(hex, 16) {
                    bytes.push(val);
                    i += 3;
                    continue;
                }
            }
        } else if b[i] == b'+' {
            bytes.push(b' ');
            i += 1;
            continue;
        }
        bytes.push(b[i]);
        i += 1;
    }
    String::from_utf8_lossy(&bytes).into_owned()
}

fn parse_query_params(raw_req: &str) -> (String, Vec<(String, String)>) {
    let first = raw_req.lines().next().unwrap_or("");
    let path_q = first.split_whitespace().nth(1).unwrap_or("/");
    let (path, q) = match path_q.split_once('?') {
        Some((p, qs)) => (p.to_string(), qs),
        None => (path_q.to_string(), ""),
    };
    let mut pairs = Vec::new();
    for part in q.split('&') {
        if part.is_empty() {
            continue;
        }
        if let Some((k, v)) = part.split_once('=') {
            pairs.push((percent_decode(k), percent_decode(v)));
        }
    }
    (path, pairs)
}

fn html_escape(s: &str) -> String {
    s.replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
        .replace('\'', "&#39;")
}

fn result_html(ok: bool, title: &str, text: &str) -> String {
    let accent = if ok { "#56d68f" } else { "#ff6b5b" };
    let script = if ok {
        "<script>setTimeout(()=>{try{window.close();}catch{}},700);</script>"
    } else {
        ""
    };
    format!(
        "<!doctype html><html lang=\"ru\"><head><meta charset=\"utf-8\">\
         <title>{t} · CopiMine</title><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\
         <style>body{{margin:0;min-height:100vh;display:grid;place-items:center;background:#11161b;color:#edf4f0;\
         font-family:system-ui,-apple-system,'Segoe UI',sans-serif;padding:20px}}\
         .card{{max-width:440px;width:100%;padding:28px 30px;background:#192127;border:2px solid #090c0f;\
         box-shadow:0 8px 0 rgba(0,0,0,.45),inset 0 2px 0 rgba(255,255,255,.06);text-align:center}}\
         .dot{{display:inline-block;padding:5px 10px;background:#0e1519;border:2px solid {a};color:{a};\
         font-size:11px;font-weight:700;letter-spacing:.08em;text-transform:uppercase;margin-bottom:14px}}\
         h1{{margin:0 0 10px;font-size:22px}}p{{margin:0;color:#a8bab4;font-size:14px;line-height:1.55}}\
         a{{display:inline-block;margin-top:20px;padding:10px 18px;background:{a};color:#07130c;\
         font-weight:700;text-decoration:none;border:2px solid #090c0f}}</style></head>\
         <body><div class=\"card\"><div class=\"dot\">CopiMine Launcher</div><h1>{t}</h1><p>{m}</p>\
         <a href=\"https://copimine.ru/#home\">Вернуться на сайт</a></div>{s}</body></html>",
        a = accent,
        t = html_escape(title),
        m = html_escape(text),
        s = script,
    )
}

async fn write_response(stream: &mut tokio::net::TcpStream, status: &str, body: &str, ctype: &str) {
    let bytes = body.as_bytes();
    let head = format!(
        "HTTP/1.1 {}\r\nContent-Type: {}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nX-Frame-Options: DENY\r\nX-Content-Type-Options: nosniff\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'\r\nConnection: close\r\n\r\n",
        status,
        ctype,
        bytes.len()
    );
    let _ = stream.write_all(head.as_bytes()).await;
    let _ = stream.write_all(bytes).await;
    let _ = stream.flush().await;
}

/// Opaque short-lived download intent; no account or credential is embedded in the EXE.
pub fn activation_token()->Option<String>{
    let args:Vec<String>=std::env::args().collect();
    let valid=|s:&str|s.len()==32&&s.bytes().all(|b|b.is_ascii_hexdigit())&&s==s.to_ascii_lowercase();
    if let Some(i)=args.iter().position(|x|x=="--cm-activation") {
        if let Some(v)=args.get(i+1).filter(|x|valid(x)){return Some(v.clone());}
    }
    let path=std::env::current_exe().ok()?;
    let filename=path.file_name()?.to_str()?;
    let start=filename.find("-activate-")?+10;
    let token=filename.get(start..start+32)?;
    if valid(token)&&filename.get(start+32..).map(|s|s==".exe"||s.starts_with(" (")&&s.ends_with(".exe")).unwrap_or(false){Some(token.to_string())}else{None}
}

impl OAuthFlow {
    pub fn new() -> Self {
        Self::default()
    }

    pub async fn cancel(&self) {
        let mut g = self.cancel.lock().await;
        if let Some(flag) = g.take() {
            flag.store(true, Ordering::SeqCst);
        }
    }

    pub async fn start(
        &self,
        app: AppHandle,
        api: ApiClient,
        console: DevConsole,
        mode: String,
        format_auth_fn: fn(Option<&serde_json::Value>, &ApiClient) -> serde_json::Value,
    ) -> Result<serde_json::Value, String> {
        self.cancel().await;

        // Bind strictly to loopback 127.0.0.1:0 (never triggers Windows Firewall!)
        let listener = TcpListener::bind(("127.0.0.1", 0))
            .await
            .map_err(|e| format!("Не удалось открыть локальный порт входа: {}", e))?;
        let port = listener
            .local_addr()
            .map_err(|e| e.to_string())?
            .port();

        // 256-bit OS CSPRNG verifier (two v4 UUIDs -> 32 random bytes) + 128-bit state
        let mut v_bytes = [0u8; 32];
        v_bytes[..16].copy_from_slice(Uuid::new_v4().as_bytes());
        v_bytes[16..].copy_from_slice(Uuid::new_v4().as_bytes());
        let code_verifier = b64url_nopad(&v_bytes);
        let challenge_hash = Sha256::digest(code_verifier.as_bytes());
        let code_challenge = b64url_nopad(&challenge_hash);
        let state_token = b64url_nopad(Uuid::new_v4().as_bytes());

        let os_name = if cfg!(windows) { "Windows" } else { "Linux" };
        let base = api.base_url();
        let mode_q = if mode == "register" { "&mode=register".to_string() } else if mode=="activation" {activation_token().map(|t|format!("&activation={}",t)).unwrap_or_default()} else { String::new() };
        let auth_url = format!(
            "{}/launcher-link?port={}&state={}&cc={}&device={}&os={}{}",
            base,
            port,
            state_token,
            code_challenge,
            urlencoding::encode("CopiMine Launcher"),
            os_name,
            mode_q
        );

        let flag = Arc::new(AtomicBool::new(false));
        {
            let mut g = self.cancel.lock().await;
            *g = Some(flag.clone());
        }

        // Open default browser straight to the 1-click authorization page (ZERO codes!)
        if let Err(e) = open::that(&auth_url) {
            console.warn("auth", format!("Не удалось открыть браузер автоматически: {}", e));
        } else {
            console.info("auth", "Открыт браузер для входа.");
        }

        let auth_url_ret = auth_url.clone();
        let cancel_slot = self.cancel.clone();
        tokio::spawn(async move {
            let deadline = tokio::time::Instant::now() + Duration::from_secs(180);
            loop {
                if flag.load(Ordering::SeqCst) {
                    return;
                }
                let remain = deadline.saturating_duration_since(tokio::time::Instant::now());
                if remain.is_zero() {
                    console.emit_event("oauth_error", serde_json::json!({ "status": "expired", "message": "Время ожидания входа истекло." }));
                    break;
                }
                let step = tokio::time::timeout(remain.min(Duration::from_millis(400)), listener.accept()).await;
                let (mut stream, _) = match step {
                    Ok(Ok(pair)) => pair,
                    Ok(Err(_)) => break,
                    Err(_) => continue,
                };
                let mut buf = vec![0u8; 4096];
                let n = match tokio::time::timeout(Duration::from_secs(4), stream.read(&mut buf)).await {
                    Ok(Ok(n)) if n > 0 => n,
                    _ => continue,
                };
                let req_str = String::from_utf8_lossy(&buf[..n]);
                let first_line = req_str.lines().next().unwrap_or("");
                if !first_line.starts_with("GET ") {
                    write_response(&mut stream, "405 Method Not Allowed", "", "text/plain").await;
                    continue;
                }
                let host_ok = req_str.lines().skip(1).any(|line| {
                    if let Some((k, v)) = line.split_once(':') {
                        if k.trim().eq_ignore_ascii_case("host") {
                            let h = v.trim().to_ascii_lowercase();
                            return h == format!("127.0.0.1:{}", port) || h == format!("localhost:{}", port);
                        }
                    }
                    false
                });
                if !host_ok {
                    write_response(&mut stream, "400 Bad Request", "", "text/plain").await;
                    continue;
                }
                let (path, params) = parse_query_params(&req_str);
                if path != "/cb" {
                    write_response(&mut stream, "204 No Content", "", "text/plain").await;
                    continue;
                }
                let get_param = |key: &str| params.iter().find(|(k, _)| k == key).map(|(_, v)| v.clone()).unwrap_or_default();
                let got_state = get_param("state");
                let is_cancel = get_param("cancel") == "1";
                let ticket = get_param("ticket");

                if !ct_eq(&got_state, &state_token) {
                    let html = result_html(false, "Ошибка проверки", "Неверный параметр state. Запустите вход из лаунчера ещё раз.");
                    write_response(&mut stream, "400 Bad Request", &html, "text/html; charset=utf-8").await;
                    continue;
                }

                if is_cancel {
                    let html = result_html(false, "Вход отменён", "Подключение отменено. Вкладку можно закрыть.");
                    write_response(&mut stream, "200 OK", &html, "text/html; charset=utf-8").await;
                    console.emit_event("oauth_error", serde_json::json!({ "status": "denied", "message": "Вход отменён в браузере." }));
                    break;
                }

                if ticket.len() < 20 {
                    let html = result_html(false, "Ошибка входа", "Одноразовый билет входа отсутствует.");
                    write_response(&mut stream, "400 Bad Request", &html, "text/html; charset=utf-8").await;
                    continue;
                }

                // Exchange ticket + secret PKCE verifier directly over HTTPS!
                match api
                    .post_json(
                        "/api/v1/launcher/oauth/exchange",
                        serde_json::json!({
                            "ticket": ticket,
                            "codeVerifier": code_verifier,
                        }),
                        None,
                    )
                    .await
                {
                    Ok(res) => {
                        let acc = res.get("accessToken").and_then(|x| x.as_str()).unwrap_or("").to_string();
                        let ref_tok = res.get("refreshToken").and_then(|x| x.as_str()).unwrap_or("").to_string();
                        if acc.is_empty() {
                            let html = result_html(false, "Ошибка входа", "Сервер не вернул токен сессии.");
                            write_response(&mut stream, "500 Internal Server Error", &html, "text/html; charset=utf-8").await;
                            console.emit_event("oauth_error", serde_json::json!({ "status": "error", "message": "Не удалось получить токен." }));
                            break;
                        }
                        api.save_tokens(acc, ref_tok);
                        let (profile, bans) = api.fetch_profile_and_bans().await;
                        let mut auth = format_auth_fn(profile.as_ref(), &api);
                        crate::enrich_auth_avatar(&mut auth, &api).await;
                        let nick = auth.get("mcName").and_then(|x| x.as_str()).filter(|s| !s.is_empty())
                            .or_else(|| auth.get("displayName").and_then(|x| x.as_str()))
                            .unwrap_or("игрок")
                            .to_string();

                        let html = result_html(true, "Готово", &format!("Вы вошли как {}. Лаунчер открывается — вкладку можно закрыть.", nick));
                        write_response(&mut stream, "200 OK", &html, "text/html; charset=utf-8").await;

                        console.info("auth", format!("Вход выполнен: {}", nick));
                        console.emit_event("auth_state", auth.clone());
                        console.emit_event("bans_updated", bans.clone());
                        console.emit_event("oauth_complete", serde_json::json!({ "ok": true, "auth": auth, "bans": bans }));

                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.unminimize();
                            let _ = w.set_focus();
                        }
                        break;
                    }
                    Err(e) => {
                        let is_http_reject = e.starts_with("400:")
                            || e.starts_with("401:")
                            || e.starts_with("403:")
                            || e.starts_with("404:")
                            || e.starts_with("409:")
                            || e.starts_with("422:");
                        let (status_line, title, msg, ev_msg) = if is_http_reject {
                            (
                                "401 Unauthorized",
                                "Не удалось войти",
                                "Сервер отклонил обмен билета. Попробуйте войти из лаунчера ещё раз.",
                                "Сервер отклонил обмен билета.",
                            )
                        } else {
                            (
                                "502 Bad Gateway",
                                "Нет связи с copimine.ru",
                                "Не удалось достучаться до copimine.ru для обмена билета (часто мешает VPN или прокси, например Happ). Добавьте copimine.ru в исключения VPN и попробуйте ещё раз.",
                                "Нет связи с copimine.ru (проверьте VPN/прокси).",
                            )
                        };
                        let html = result_html(false, title, msg);
                        write_response(&mut stream, status_line, &html, "text/html; charset=utf-8").await;
                        console.error("auth", format!("Ошибка обмена PKCE: {}", e));
                        console.emit_event("oauth_error", serde_json::json!({ "status": "error", "message": ev_msg }));
                        break;
                    }
                }
            }
            let mut g = cancel_slot.lock().await;
            if g.as_ref().map(|x| Arc::ptr_eq(x, &flag)).unwrap_or(false) {
                *g = None;
            }
        });

        Ok(serde_json::json!({
            "ok": true,
            "authUrl": auth_url_ret,
            "port": port
        }))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn b64url_matches_rfc7636_vector() {
        // RFC 7636 Appendix B test vector
        let verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        let cc = b64url_nopad(&Sha256::digest(verifier.as_bytes()));
        assert_eq!(cc, "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
    }

    #[test]
    fn parse_callback_query() {
        let req = "GET /cb?ticket=cmt_abc123&state=xyz_789 HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n";
        let (path, params) = parse_query_params(req);
        assert_eq!(path, "/cb");
        assert!(params.contains(&("ticket".into(), "cmt_abc123".into())));
        assert!(params.contains(&("state".into(), "xyz_789".into())));
    }
}
