//! Security reports are independent of optional presence; never send raw paths, logs or credentials.
use crate::{
    anticheat::AnticheatViolation,
    api::ApiClient,
    config::{app_data_dir, APP_VERSION},
};
use serde_json::{json, Value};
use std::fs;
use std::path::PathBuf;

#[derive(Debug, Clone)]
pub struct LiveEnforcementResult {
    pub action: String,
    pub appeal_code: String,
    pub reason: String,
}

fn id(v: &str) -> bool {
    !v.is_empty()
        && v.len() <= 100
        && v.bytes().all(|b| b.is_ascii_alphanumeric() || b"-_".contains(&b))
}

fn finding(v: &AnticheatViolation) -> Value {
    let t = v.target.rsplit(['/', '\\']).next().unwrap_or_default();
    let ext = t.rsplit('.').next().unwrap_or_default().to_ascii_lowercase();
    let simple = t.len() <= 120
        && t.chars().all(|c| c.is_alphanumeric() || "._ +()[]-".contains(c))
        && matches!(
            ext.as_str(),
            "jar" | "zip" | "dll" | "exe" | "so" | "dylib" | "class" | "json"
        );
    let safe = if v.code == "dangerous_env" {
        if matches!(
            v.target.as_str(),
            "JAVA_TOOL_OPTIONS"
                | "_JAVA_OPTIONS"
                | "JDK_JAVA_OPTIONS"
                | "IBM_JAVA_OPTIONS"
                | "FABRIC_ADD_MODS"
                | "FABRIC_GAME_JAR_PATH"
                | "FABRIC_SIDE"
                | "COR_ENABLE_PROFILING"
                | "CORECLR_ENABLE_PROFILING"
        ) {
            v.target.clone()
        } else {
            String::new()
        }
    } else if v.code == "disallowed_jvm_flag" {
        let f = v
            .target
            .split([':', '='])
            .next()
            .unwrap_or_default()
            .to_ascii_lowercase();
        if matches!(
            f.as_str(),
            "-javaagent"
                | "-agentlib"
                | "-agentpath"
                | "-xbootclasspath"
                | "-dfabric.addmods"
                | "-dfabric.gamejarpath"
        ) {
            f
        } else {
            String::new()
        }
    } else if v.code == "external_cheat_tool" {
        t.chars()
            .filter(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_'))
            .take(64)
            .collect()
    } else if v.code == "runtime_debugger_attached" {
        "java_process".to_string()
    } else if v.code == "runtime_cheat_overlay" {
        // Canonical matched cheat label only (never arbitrary user window titles)
        v.target
            .chars()
            .filter(|c| c.is_ascii_alphanumeric() || matches!(c, ' ' | '-' | '_'))
            .take(48)
            .collect()
    } else if simple {
        t.to_owned()
    } else {
        String::new()
    };
    json!({"code": v.code, "target": safe, "severity": v.severity})
}

fn report(
    account: &str,
    mod_version: &str,
    runtime: bool,
    violations: &[AnticheatViolation],
) -> Option<(String, Value)> {
    if !id(account) || violations.is_empty() {
        return None;
    }
    let attempt = uuid::Uuid::new_v4().simple().to_string();
    let payload = json!({
        "eventType": "anticheat_violation",
        "launcherVersion": APP_VERSION,
        "modVersion": mod_version,
        "reportAccountId": account,
        "details": {
            "attemptId": attempt,
            "stage": if runtime { "runtime" } else { "prelaunch" },
            "runtime": runtime,
            "violations": violations.iter().take(12).map(finding).collect::<Vec<_>>()
        }
    });
    Some((attempt, payload))
}

async fn send_raw(api: &ApiClient, payload: Value) -> Option<Value> {
    let token = api.get_tokens().access_token;
    if token.is_empty() {
        return None;
    }
    let response = api
        .post_json("/api/v1/launcher/telemetry", payload, Some(&token))
        .await
        .ok()?;
    if response.get("ok").and_then(Value::as_bool) == Some(true) {
        Some(response)
    } else {
        None
    }
}

pub fn parse_live_enforcement(resp: &Value) -> Option<LiveEnforcementResult> {
    let enf = resp.get("liveEnforcement")?;
    let action = enf.get("action").and_then(Value::as_str).unwrap_or("").trim();
    if action.is_empty() || action == "none" {
        return None;
    }
    Some(LiveEnforcementResult {
        action: action.to_string(),
        appeal_code: enf
            .get("appealCode")
            .and_then(Value::as_str)
            .unwrap_or("")
            .trim()
            .to_string(),
        reason: enf
            .get("reason")
            .and_then(Value::as_str)
            .unwrap_or("")
            .trim()
            .to_string(),
    })
}

/// Records security report and returns any live server enforcement action (e.g. live ban + appeal code).
pub async fn record_and_enforce(
    api: &ApiClient,
    account: &str,
    mod_version: &str,
    runtime: bool,
    violations: &[AnticheatViolation],
) -> (bool, Option<LiveEnforcementResult>) {
    let Some((attempt, payload)) = report(account, mod_version, runtime, violations) else {
        return (false, None);
    };
    let dir = app_data_dir().join("pending-security");
    let file = dir.join(format!("{}.json", attempt));
    let saved = fs::create_dir_all(&dir).is_ok()
        && fs::OpenOptions::new()
            .create_new(true)
            .write(true)
            .open(&file)
            .and_then(|mut f| {
                use std::io::Write;
                f.write_all(&serde_json::to_vec(&payload).unwrap_or_default())?;
                f.sync_all()
            })
            .is_ok();
    // The server compares reportAccountId with the bearer session, which also handles account switches.
    if let Some(resp) = send_raw(api, payload).await {
        if saved {
            let _ = fs::remove_file(file);
        }
        return (true, parse_live_enforcement(&resp));
    }
    (false, None)
}

pub async fn record(
    api: &ApiClient,
    account: &str,
    mod_version: &str,
    runtime: bool,
    violations: &[AnticheatViolation],
) -> bool {
    record_and_enforce(api, account, mod_version, runtime, violations)
        .await
        .0
}

/// Saves a strictly local, privacy-safe appeal diagnostic record on disk (`appeals/<code >.json`).
/// Never uploaded automatically; exists solely for player transparency & voluntary opt-in appeals.
pub fn save_local_appeal_bundle(
    appeal_code: &str,
    mod_version: &str,
    violations: &[AnticheatViolation],
) -> Option<PathBuf> {
    let clean: String = appeal_code
        .trim()
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
        .take(32)
        .collect();
    if clean.is_empty() {
        return None;
    }
    let dir = app_data_dir().join("appeals");
    fs::create_dir_all(&dir).ok()?;
    let path = dir.join(format!("{}.json", clean));
    let doc = json!({
        "appealCode": clean,
        "recordedAtEpochSec": chrono::Utc::now().timestamp(),
        "launcherVersion": APP_VERSION,
        "modVersion": mod_version,
        "privacyNotice": "Локальная копия диагностики срабатывания античита. Данные не передаются без вашего согласия при подаче апелляции на copimine.ru/#appeal.",
        "findings": violations.iter().take(12).map(finding).collect::<Vec<_>>(),
    });
    let bytes = serde_json::to_vec_pretty(&doc).ok()?;
    fs::write(&path, bytes).ok()?;
    Some(path)
}

fn belongs(payload: &Value, account: &str) -> bool {
    payload["reportAccountId"].as_str() == Some(account)
        && payload["eventType"] == "anticheat_violation"
        && payload
            .pointer("/details/attemptId")
            .and_then(Value::as_str)
            .is_some_and(|s| s.len() == 32 && s.bytes().all(|b| b.is_ascii_hexdigit()))
}

pub async fn flush(api: &ApiClient, account: &str) -> usize {
    if !id(account) {
        return 0;
    }
    let dir = app_data_dir().join("pending-security");
    let Ok(entries) = fs::read_dir(dir) else {
        return 0;
    };
    let mut sent = 0;
    for e in entries.flatten().take(1000) {
        let path = e.path();
        if path.extension().and_then(std::ffi::OsStr::to_str) != Some("json")
            || e.metadata().map_or(true, |m| !m.is_file() || m.len() > 16384)
        {
            continue;
        }
        let Ok(v) = fs::read(&path)
            .ok()
            .and_then(|b| serde_json::from_slice::<Value>(&b).ok())
            .ok_or(())
        else {
            continue;
        };
        if belongs(&v, account) && send_raw(api, v).await.is_some() {
            let _ = fs::remove_file(&path);
            sent += 1;
        }
    }
    sent
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn no_secrets_and_account_binding() {
        let v = AnticheatViolation {
            code: "blacklisted_cheat_mod".into(),
            target: r"C:\Users\Private\mods\fixture.jar".into(),
            message: "VERY_PRIVATE".into(),
            severity: "severe".into(),
        };
        let (_, p) = report("fixture_1", "R126", false, &[v]).unwrap();
        let s = p.to_string();
        assert!(s.contains("fixture.jar"));
        assert!(!s.contains("Private") && !s.contains("VERY_PRIVATE"));
        assert!(belongs(&p, "fixture_1"));
        assert!(!belongs(&p, "fixture_2"));
    }

    #[test]
    fn sanitizes_runtime_debugger_overlay_and_parses_live_enforcement() {
        let v1 = AnticheatViolation {
            code: "runtime_debugger_attached".into(),
            target: r"C:\Secret\x64dbg.exe".into(),
            message: "debug".into(),
            severity: "severe".into(),
        };
        let v2 = AnticheatViolation {
            code: "runtime_cheat_overlay".into(),
            target: "Vape V4".into(),
            message: "overlay".into(),
            severity: "severe".into(),
        };
        let (_, p) = report("acc_9", "R126", true, &[v1, v2]).unwrap();
        let s = p.to_string();
        assert!(!s.contains("Secret"));
        assert!(s.contains("java_process"));
        assert!(s.contains("Vape V4"));

        let resp = json!({
            "ok": true,
            "liveEnforcement": {
                "action": "banned",
                "appealCode": "CM-AC-AB12CD",
                "reason": "Инжект DLL"
            }
        });
        let enf = parse_live_enforcement(&resp).expect("should parse liveEnforcement");
        assert_eq!(enf.action, "banned");
        assert_eq!(enf.appeal_code, "CM-AC-AB12CD");
    }

    #[test]
    fn local_appeal_bundle_writes_without_raw_paths() {
        let v = AnticheatViolation {
            code: "runtime_injected_dll".into(),
            target: r"C:\Users\SecretName\Downloads\hook.dll".into(),
            message: "SECRET_MSG".into(),
            severity: "severe".into(),
        };
        let p = save_local_appeal_bundle("CM-AC-TST123", "0.15.2-rift-R126", &[v]).unwrap();
        let txt = fs::read_to_string(&p).unwrap();
        let _ = fs::remove_file(&p);
        assert!(txt.contains("CM-AC-TST123"));
        assert!(txt.contains("hook.dll"));
        assert!(!txt.contains("SecretName") && !txt.contains("SECRET_MSG"));
    }
}
