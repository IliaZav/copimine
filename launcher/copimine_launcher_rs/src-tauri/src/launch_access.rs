use crate::{api::ApiClient, config::APP_VERSION};
use serde_json::{json, Value};

fn valid_ticket(ticket: &str) -> bool {
    let mut parts = ticket.split('.');
    let time = parts.next().unwrap_or_default();
    let id = parts.next().unwrap_or_default();
    let mac = parts.next().unwrap_or_default();
    time.len() == 10
        && time.bytes().all(|b| b.is_ascii_digit())
        && id.len() == 32
        && mac.len() == 64
        && parts.next().is_none()
        && id.bytes().chain(mac.bytes()).all(|b| b.is_ascii_hexdigit())
}

// Only the short-lived launch key is passed to the child. Never forward the account credentials.
pub async fn issue(api: &ApiClient, manifest: &Value, username: &str) -> Result<String, String> {
    let sha = manifest["mod"]["sha256"].as_str().unwrap_or_default();
    if sha.len() != 64 || !sha.bytes().all(|b| b.is_ascii_hexdigit()) || username.is_empty() {
        return Err("Проверьте профиль и обновите сборку CopiMine.".into());
    }
    let tokens = api.get_tokens();
    if tokens.access_token.is_empty()
        || api.base_url().trim_end_matches('/') != "https://copimine.ru"
    {
        return Err("Войдите в официальный лаунчер CopiMine.".into());
    }
    let body = json!({"version": APP_VERSION, "sha": sha, "name": username});
    let res = api
        .post_json("/api/v1/launcher/play", body, Some(&tokens.access_token))
        .await
        .map_err(|_| {
            "Запуск не подтверждён. Обновите лаунчер и мод, затем войдите заново.".to_string()
        })?;
    res["launch"]
        .as_str()
        .filter(|s| valid_ticket(s))
        .map(str::to_owned)
        .ok_or_else(|| "Сайт не подтвердил запуск игры.".to_string())
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn ticket_shape() {
        let v = format!("1800000000.{}.{}", "a".repeat(32), "e".repeat(64));
        assert!(valid_ticket(&v));
        for bad in [
            "",
            "2.0.14",
            &v[1..],
            &format!("{}.extra", v),
            &v.replace('a', "g"),
        ] {
            assert!(!valid_ticket(bad));
        }
    }
}
