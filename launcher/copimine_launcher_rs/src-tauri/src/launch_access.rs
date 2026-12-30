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

/// true → obtain the newer/same-version replacement before Play; false → verified current.
pub fn launcher_gate(current:&str, remote:&str, actual_sha:&str, expected_sha:&str)->Result<bool,String>{
    let good_hash=|s:&str|s.len()==64&&s.bytes().all(|b|b.is_ascii_hexdigit());
    if !crate::api::is_valid_semver(current)||!crate::api::is_valid_semver(remote)||!good_hash(actual_sha)||!good_hash(expected_sha){return Err("Не удалось подтвердить версию лаунчера.".into());}
    if crate::api::is_newer_version(remote,current){return Ok(true);}
    if remote!=current{return Err("Версия лаунчера не соответствует серверу. Получите актуальную версию на сайте.".into());}
    Ok(!actual_sha.eq_ignore_ascii_case(expected_sha))
}

/// The launcher holds its site session; the game gets only a per-process, loopback-only broker capability.
/// Each new connection gets a fresh site-issued proof, never the web access/refresh token.
pub struct ProofBroker { pub port:u16, pub capability:String, task:tokio::task::JoinHandle<()> }
impl Drop for ProofBroker { fn drop(&mut self){ self.task.abort(); } }
impl ProofBroker {
    pub async fn start(api:ApiClient,manifest:Value,username:String,account_id:String,initial:String)->Result<Self,String>{
        use tokio::io::{AsyncReadExt,AsyncWriteExt};
        use std::time::{Duration,Instant};
        let listener=tokio::net::TcpListener::bind("127.0.0.1:0").await.map_err(|_|"Не удалось открыть локальную проверку входа.".to_string())?;
        let port=listener.local_addr().map_err(|_|"Локальная проверка входа недоступна.")?.port();
        let capability=format!("{}{}",uuid::Uuid::new_v4().simple(),uuid::Uuid::new_v4().simple());
        let secret=capability.clone();
        let task=tokio::spawn(async move{
            let mut first=Some(initial);let mut last:Option<Instant>=None;
            while let Ok((mut stream,peer))=listener.accept().await {
                if !peer.ip().is_loopback(){continue;}
                let mut buf=Vec::with_capacity(80); let mut byte=[0u8;1];
                let request=tokio::time::timeout(Duration::from_secs(2),async {
                    while buf.len()<80 {if stream.read_exact(&mut byte).await.is_err(){break;}if byte[0]==b'\n'{return true;}buf.push(byte[0]);}false
                }).await.unwrap_or(false);
                let expected=format!("CMPLAY1 {}",secret);let equal=request&&buf.len()==expected.len()&&buf.iter().zip(expected.as_bytes()).fold(0u8,|a,(x,y)|a|(x^y))==0;
                if !equal||last.map(|x|x.elapsed()<Duration::from_secs(3)).unwrap_or(false){let _=stream.write_all(b"ERR\n").await;continue;}
                last=Some(Instant::now());
                let proof=async {
                    // Refresh/revoke applies to every new handshake; a different account cannot inherit this process.
                    let (profile,bans)=api.fetch_profile_and_bans().await;
                    let p=profile.ok_or(())?;
                    if p["userId"].as_str()!=Some(account_id.as_str())||p["mcName"].as_str()!=Some(username.as_str())||p["blocked"].as_bool()==Some(true)||bans["banned"].as_bool()==Some(true){return Err(());}
                    let fresh=api.get_manifest().await;
                    if fresh["ok"].as_bool()!=Some(true)||fresh["launcher"]["version"].as_str()!=Some(APP_VERSION)||fresh["mod"]["sha256"]!=manifest["mod"]["sha256"]{return Err(());}
                    // First request also obtains a new ticket from the authenticated current session. Discard preflight token.
                    let _=first.take();
                    issue(&api,&fresh,&username).await.map_err(|_|())
                };
                let line=match tokio::time::timeout(Duration::from_secs(10),proof).await {Ok(Ok(ticket))=>format!("OK {}\n",ticket),_=>"ERR\n".to_string()};
                let _=stream.write_all(line.as_bytes()).await;
            }
        });
        Ok(Self{port,capability,task})
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn launch_versions_and_hash_are_authoritative(){
        let good="a".repeat(64);let stale="b".repeat(64);
        assert_eq!(launcher_gate("2.0.18","2.0.19",&good,&stale),Ok(true));
        assert_eq!(launcher_gate("2.0.19","2.0.19",&good,&good),Ok(false));
        assert_eq!(launcher_gate("2.0.19","2.0.19",&stale,&good),Ok(true));
        assert!(launcher_gate("2.0.19","2.0.18",&good,&good).is_err());
        assert!(launcher_gate("2.0.19","2.0.19",&good,"").is_err());
    }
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
