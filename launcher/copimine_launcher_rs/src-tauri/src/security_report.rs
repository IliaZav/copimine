//! Security reports are independent of optional presence; never send raw paths, logs or credentials.
use crate::{api::ApiClient,anticheat::AnticheatViolation,config::{app_data_dir,APP_VERSION}};
use serde_json::{json,Value};
use std::fs;
fn id(v:&str)->bool{!v.is_empty()&&v.len()<=100&&v.bytes().all(|b|b.is_ascii_alphanumeric()||b"-_".contains(&b))}
fn finding(v:&AnticheatViolation)->Value{
 let t=v.target.rsplit(['/', '\\']).next().unwrap_or_default();
 let ext=t.rsplit('.').next().unwrap_or_default().to_ascii_lowercase();
 let simple=t.len()<=120 && t.chars().all(|c|c.is_alphanumeric()||"._ +()[]-".contains(c)) && matches!(ext.as_str(),"jar"|"zip"|"dll"|"exe"|"so"|"dylib"|"class"|"json");
 let safe=if v.code=="dangerous_env" {if matches!(v.target.as_str(),"JAVA_TOOL_OPTIONS"|"_JAVA_OPTIONS"|"JDK_JAVA_OPTIONS"|"IBM_JAVA_OPTIONS"|"FABRIC_ADD_MODS"|"FABRIC_GAME_JAR_PATH"){v.target.clone()}else{String::new()}}
 else if v.code=="disallowed_jvm_flag" {let f=v.target.split([':', '=']).next().unwrap_or_default().to_ascii_lowercase();if matches!(f.as_str(),"-javaagent"|"-agentlib"|"-agentpath"|"-xbootclasspath"|"-dfabric.addmods"|"-dfabric.gamejarpath"){f}else{String::new()}}
 else if v.code=="external_cheat_tool" {let clean:String=t.chars().filter(|c|c.is_ascii_alphanumeric()||matches!(c,'.'|'-'|'_')).take(64).collect();clean}
 else if simple {t.to_owned()}else{String::new()};
 json!({"code":v.code,"target":safe,"severity":v.severity})
}
fn report(account:&str,mod_version:&str,runtime:bool,violations:&[AnticheatViolation])->Option<(String,Value)>{
 if !id(account)||violations.is_empty(){return None}let attempt=uuid::Uuid::new_v4().simple().to_string();let payload=json!({"eventType":"anticheat_violation","launcherVersion":APP_VERSION,"modVersion":mod_version,"reportAccountId":account,"details":{"attemptId":attempt,"stage":if runtime{"runtime"}else{"prelaunch"},"runtime":runtime,"violations":violations.iter().take(12).map(finding).collect::<Vec<_>>()}});Some((attempt,payload))
}
async fn send(api:&ApiClient,payload:Value)->bool{
 let token=api.get_tokens().access_token;if token.is_empty(){return false}
 let response=api.post_json("/api/v1/launcher/telemetry",payload,Some(&token)).await;
 response.ok().and_then(|v|v.get("ok").and_then(Value::as_bool)).unwrap_or(false)
}
pub async fn record(api:&ApiClient,account:&str,mod_version:&str,runtime:bool,violations:&[AnticheatViolation])->bool{
 let Some((attempt,payload))=report(account,mod_version,runtime,violations)else{return false};
 let dir=app_data_dir().join("pending-security");let file=dir.join(format!("{}.json",attempt));let saved=fs::create_dir_all(&dir).is_ok()&&fs::OpenOptions::new().create_new(true).write(true).open(&file).and_then(|mut f|{use std::io::Write;f.write_all(&serde_json::to_vec(&payload).unwrap_or_default())?;f.sync_all()}).is_ok();
 // The server compares reportAccountId with the bearer session, which also handles account switches.
 if send(api,payload).await {if saved{let _=fs::remove_file(file);}return true} false
}
fn belongs(payload:&Value,account:&str)->bool{payload["reportAccountId"].as_str()==Some(account)&&payload["eventType"]=="anticheat_violation"&&payload.pointer("/details/attemptId").and_then(Value::as_str).is_some_and(|s|s.len()==32&&s.bytes().all(|b|b.is_ascii_hexdigit()))}
pub async fn flush(api:&ApiClient,account:&str)->usize{
 if !id(account){return 0}let dir=app_data_dir().join("pending-security");let Ok(entries)=fs::read_dir(dir)else{return 0};let mut sent=0;
 for e in entries.flatten().take(1000){let path=e.path();if path.extension().and_then(std::ffi::OsStr::to_str)!=Some("json")||e.metadata().map_or(true,|m|!m.is_file()||m.len()>16384){continue}let Ok(v)=fs::read(&path).ok().and_then(|b|serde_json::from_slice::<Value>(&b).ok()).ok_or(())else{continue};if belongs(&v,account)&&send(api,v).await{let _=fs::remove_file(&path);sent+=1;}}
 sent
}
#[cfg(test)]mod tests{use super::*;#[test]fn no_secrets_and_account_binding(){let v=AnticheatViolation{code:"blacklisted_cheat_mod".into(),target:r"C:\Users\Private\mods\fixture.jar".into(),message:"VERY_PRIVATE".into(),severity:"severe".into()};let(_,p)=report("fixture_1","R115",false,&[v]).unwrap();let s=p.to_string();assert!(s.contains("fixture.jar"));assert!(!s.contains("Private")&&!s.contains("VERY_PRIVATE"));assert!(belongs(&p,"fixture_1"));assert!(!belongs(&p,"fixture_2"));}}

