//! Managed, version-matched Windows Java runtime. No machine-wide installation or PATH changes.
use crate::{api::ApiClient, config::MIN_JAVA_MAJOR, console::DevConsole};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::{collections::BTreeMap, fs, io::{Read, Write}, path::{Component, Path, PathBuf}, process::Command, time::{Duration, SystemTime, UNIX_EPOCH}};
#[cfg(windows)]
use std::os::windows::{fs::MetadataExt, process::CommandExt};
const MAX_ARCHIVE: u64 = 512 * 1024 * 1024;
const MAX_EXPANDED: u64 = 1024 * 1024 * 1024;
const MAX_ENTRIES: usize = 20_000;
const CHECK_INTERVAL: u64 = 24 * 3600;

#[derive(Clone, Debug, Serialize, Deserialize)]
struct Asset { major:u32, arch:String, release:String, sha:String, size:u64, url:String }
#[derive(Clone, Debug, Serialize, Deserialize)]
struct Stamp { asset:Asset, checked:u64, files:BTreeMap<String,String> }
fn now() -> u64 { SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_secs() }
fn err(e:impl std::fmt::Display)->String { e.to_string() }
fn sha_file(p:&Path)->Result<String,String> { let mut f=fs::File::open(p).map_err(err)?;let mut h=Sha256::new();let mut b=[0u8;65536];loop {let n=f.read(&mut b).map_err(err)?;if n==0{break}h.update(&b[..n]);}Ok(hex::encode(h.finalize())) }
fn sha_ok(s:&str)->bool{s.len()==64&&s.bytes().all(|b|b.is_ascii_hexdigit())}
fn arch()->Result<&'static str,String>{match std::env::consts::ARCH {"x86_64"=>Ok("x64"),"aarch64"=>Ok("aarch64"),_=>Err("Для Minecraft требуется поддерживаемая 64-битная Windows.".into())}}
fn arch_match(expected:&str,actual:&str)->bool{match expected{"x64"=>matches!(actual,"amd64"|"x86_64"),"aarch64"=>matches!(actual,"aarch64"|"arm64"),_=>false}}
pub fn required_major(meta:&Value)->Result<u32,String>{let v=meta.pointer("/javaVersion/majorVersion").and_then(Value::as_u64).unwrap_or(MIN_JAVA_MAJOR as u64); if v>100 || v==0 {return Err("Некорректное требование версии Java в профиле Minecraft.".into())}Ok((v as u32).max(MIN_JAVA_MAJOR))}
fn parse_asset(v:&Value,major:u32,arch:&str)->Result<Asset,String>{
    let b=&v["binary"]; let p=&b["package"];
    if v["vendor"]!="eclipse" || v["version"]["major"].as_u64()!=Some(major as u64) || b["os"]!="windows" || b["architecture"]!=arch || b["image_type"]!="jre" || b["jvm_impl"]!="hotspot" {return Err("Провайдер Java вернул неподходящую сборку.".into())}
    let sha=p["checksum"].as_str().unwrap_or_default().to_ascii_lowercase();let url=p["link"].as_str().unwrap_or_default();let name=p["name"].as_str().unwrap_or_default();let size=p["size"].as_u64().unwrap_or_default();let release=v["release_name"].as_str().unwrap_or_default();
    let prefix=format!("https://github.com/adoptium/temurin{}-binaries/releases/download/",major);
    if !sha_ok(&sha) || !url.starts_with(&prefix) || !url.ends_with(&format!("/{}",name)) || !name.ends_with(".zip") || !name.bytes().all(|b|b.is_ascii_alphanumeric()||b"-_.+".contains(&b)) || !(1..=MAX_ARCHIVE).contains(&size) || release.is_empty() || release.len()>100 || !release.bytes().all(|b|b.is_ascii_alphanumeric()||b"-_.+".contains(&b)) {return Err("Некорректная официальная метаинформация Java.".into())}
    Ok(Asset{major,arch:arch.into(),release:release.into(),sha,size,url:url.into()})
}
fn safe_rel(p:&Path)->bool{!p.as_os_str().is_empty() && p.components().all(|c|match c{Component::Normal(x)=>{let s=x.to_string_lossy();!s.contains([':', '\\']) && !s.ends_with(['.',' '])},_=>false})}
fn plain(meta:&fs::Metadata)->bool{if meta.file_type().is_symlink(){return false}#[cfg(windows)] {if meta.file_attributes()&0x400!=0 {return false}}true}
fn files_for(root:&Path)->Result<BTreeMap<String,String>,String>{
    fn walk(root:&Path,p:&Path,m:&mut BTreeMap<String,String>,count:&mut usize,total:&mut u64)->Result<(),String>{
        let meta=fs::symlink_metadata(p).map_err(err)?;if !plain(&meta){return Err("Ссылка в Java runtime.".into())}
        if meta.is_dir(){for ent in fs::read_dir(p).map_err(err)?{walk(root,&ent.map_err(err)?.path(),m,count,total)?;}}
        else if meta.is_file(){*count+=1;*total=total.saturating_add(meta.len());if *count>MAX_ENTRIES||*total>MAX_EXPANDED{return Err("Превышен размер Java runtime.".into())}let rel=p.strip_prefix(root).map_err(err)?;if !safe_rel(rel){return Err("Недопустимый путь Java runtime.".into())}let key=rel.to_str().ok_or("Недопустимое имя Java runtime")?.replace('\\',"/");m.insert(key,sha_file(p)?);}
        else{return Err("Необычный тип файла Java runtime.".into())}Ok(())
    }
    let mut m=BTreeMap::new();let(mut count,mut total)=(0,0);walk(root,root,&mut m,&mut count,&mut total)?;Ok(m)
}
fn property<'a>(s:&'a str,key:&str)->Option<&'a str>{s.lines().find_map(|l|{let(k,v)=l.trim().split_once('=')?;if k.trim()==key{Some(v.trim())}else{None}})}
fn probe_java(home:&Path,major:u32,a:&str)->Result<PathBuf,String>{
 let exe=home.join("bin").join("java.exe");if !exe.is_file(){return Err("В архиве отсутствует java.exe.".into())}let mut cmd=Command::new(&exe);cmd.args(["-XshowSettings:properties","-version"]).env_remove("JAVA_TOOL_OPTIONS").env_remove("_JAVA_OPTIONS").env_remove("JDK_JAVA_OPTIONS").env_remove("IBM_JAVA_OPTIONS");
 #[cfg(windows)] cmd.creation_flags(0x08000000);
 let result=cmd.output().map_err(err)?;if !result.status.success(){return Err("Java не прошла проверку запуска.".into())}let s=format!("{}\n{}",String::from_utf8_lossy(&result.stdout),String::from_utf8_lossy(&result.stderr));let got=property(&s,"java.specification.version").and_then(|v|v.parse::<u32>().ok());let aa=property(&s,"os.arch").unwrap_or_default();if got!=Some(major)||!arch_match(a,aa){return Err("Версия или архитектура установленной Java не подходит.".into())}Ok(exe)
}
fn extract(archive:&Path,dest:&Path)->Result<(),String>{
 let mut zip=zip::ZipArchive::new(fs::File::open(archive).map_err(err)?).map_err(err)?;if zip.len()>MAX_ENTRIES{return Err("Слишком много файлов Java.".into())}
 let mut top=None::<String>;let mut total=0u64;let mut paths=std::collections::BTreeSet::new();
 for i in 0..zip.len(){let mut f=zip.by_index(i).map_err(err)?;
    // Strict Windows path checks: a single archive root, no traversal, duplicate files or symlinks.
    let name=f.name();if name.contains('\\')||name.contains(':'){return Err("Недопустимый путь в Java ZIP.".into())}
    let full=f.enclosed_name().ok_or("Небезопасный путь в Java ZIP")?;if !safe_rel(&full){return Err("Недопустимый путь в Java ZIP.".into())}
    let mut pieces=full.components();let prefix=pieces.next().ok_or("Пустой архив Java")?.as_os_str().to_string_lossy().to_string();if top.as_ref().is_some_and(|p|p!=&prefix){return Err("Несколько корней в архиве Java.".into())}top=Some(prefix);
    let rel=pieces.as_path();if rel.as_os_str().is_empty(){if f.is_dir(){continue}else{return Err("Файл вне корня Java.".into())}}
    if !safe_rel(rel)||f.unix_mode().is_some_and(|m|m&0o170000==0o120000){return Err("Недопустимая ссылка в архиве Java.".into())}
    let path=dest.join(rel);if !paths.insert(rel.to_string_lossy().to_ascii_lowercase()){return Err("Дубликат пути в архиве Java.".into())}
    if f.is_dir(){fs::create_dir_all(&path).map_err(err)?;continue}
    total=total.checked_add(f.size()).ok_or("Переполнение размера Java")?;if total>MAX_EXPANDED{return Err("Размер распакованной Java превышен.".into())}
    fs::create_dir_all(path.parent().ok_or("Неизвестный путь")?).map_err(err)?;let mut o=fs::OpenOptions::new().create_new(true).write(true).open(path).map_err(err)?;let n=std::io::copy(&mut f.by_ref().take(MAX_EXPANDED+1),&mut o).map_err(err)?;if n!=f.size(){return Err("Некорректный размер файла Java.".into())}o.flush().map_err(err)?;
 }
 Ok(())
}
fn install_verified(archive:&Path,base:&Path,asset:&Asset)->Result<(PathBuf,Stamp),String>{
 if fs::metadata(archive).map_err(err)?.len()!=asset.size || sha_file(archive)?!=asset.sha{return Err("Контрольная сумма или размер Java не совпали.".into())}
 let nonce=uuid::Uuid::new_v4().simple().to_string();let stage=base.join(format!(".stage-{}",nonce));fs::create_dir(&stage).map_err(err)?;let home=stage.join("home");fs::create_dir(&home).map_err(err)?;
 let result=(|| {extract(archive,&home)?;let files=files_for(&home)?;probe_java(&home,asset.major,&asset.arch)?;let stamp=Stamp{asset:asset.clone(),checked:now(),files};fs::write(stage.join("verified.json"),serde_json::to_vec(&stamp).map_err(err)?).map_err(err)?;let target=base.join(format!("java-{}-{}-{}",asset.major,&asset.sha[..16],nonce));fs::rename(&stage,&target).map_err(err)?;Ok((target,stamp))})();
 // Only this randomly named staging directory, never a previously installed runtime.
 if result.is_err(){let _=fs::remove_dir_all(&stage);}result
}
fn verified_candidate(dir:&Path,major:u32,a:&str)->Option<(PathBuf,Stamp)>{
 if !dir.file_name()?.to_str()?.starts_with(&format!("java-{}-",major))||!plain(&fs::symlink_metadata(dir).ok()?){return None}
 let p=dir.join("verified.json");if !plain(&fs::symlink_metadata(&p).ok()?)||fs::metadata(&p).ok()?.len()>4*1024*1024{return None}
 let stamp:Stamp=serde_json::from_slice(&fs::read(p).ok()?).ok()?;if stamp.asset.major!=major||stamp.asset.arch!=a||!sha_ok(&stamp.asset.sha)||stamp.files.is_empty()||stamp.checked>now().saturating_add(60){return None}
 let home=dir.join("home");if files_for(&home).ok()?!=stamp.files{return None}let exe=probe_java(&home,major,a).ok()?;Some((exe,stamp))
}
fn cached(base:&Path,major:u32,a:&str)->Option<(PathBuf,Stamp)>{
 // Inspect metadata first; verify only candidate directories until a healthy one is found.
 let mut dirs:Vec<_>=fs::read_dir(base).ok()?.flatten().filter(|e|e.file_name().to_string_lossy().starts_with(&format!("java-{}-",major))).collect();dirs.sort_by_key(|e|std::cmp::Reverse(e.metadata().ok().and_then(|m|m.modified().ok())));dirs.into_iter().find_map(|e|verified_candidate(&e.path(),major,a))
}
async fn latest(api:&ApiClient,major:u32,a:&str)->Result<Asset,String>{
 let url=format!("https://api.adoptium.net/v3/assets/latest/{}/hotspot?architecture={}&image_type=jre&os=windows&vendor=eclipse",major,a);
 let response=api.http().get(url).timeout(Duration::from_secs(20)).send().await.map_err(err)?.error_for_status().map_err(err)?;if response.content_length().is_some_and(|n|n>1024*1024){return Err("Метаданные Java слишком велики.".into())}let bytes=response.bytes().await.map_err(err)?;if bytes.len()>1024*1024{return Err("Метаданные Java слишком велики.".into())}let val:Value=serde_json::from_slice(&bytes).map_err(err)?;val.as_array().and_then(|v|v.iter().find_map(|entry|parse_asset(entry,major,a).ok())).ok_or_else(||"Официальная Java для этой архитектуры пока недоступна.".into())
}
pub async fn ensure_managed_java(api:&ApiClient,game_dir:&Path,major:u32,console:&DevConsole)->Result<PathBuf,String>{
 let a=arch()?;if !cfg!(windows){return Err("Автоматическая Java в этом лаунчере поддерживает Windows.".into())}
 let base=game_dir.join("runtime").join("copimine-managed");fs::create_dir_all(&base).map_err(err)?;if !plain(&fs::symlink_metadata(&base).map_err(err)?){return Err("Папка Java runtime является ссылкой.".into())}
 let bb=base.clone();let aa=a.to_owned();let existing=tokio::task::spawn_blocking(move||cached(&bb,major,&aa)).await.map_err(err)?;
 if let Some((exe,s))=&existing {if now().saturating_sub(s.checked)<CHECK_INTERVAL{console.info("java",format!("Java {} проверена, используется установленная среда.",s.asset.release));return Ok(exe.clone())}}
 console.emit_event("game_state",serde_json::json!({"state":"checking","sub":format!("Проверка Java {}…",major)}));
 let asset=match latest(api,major,a).await {Ok(v)=>v,Err(e)=>{if let Some((exe,_))=existing {console.warn("java","Нет связи с провайдером обновлений Java; используем проверенную установленную версию.");return Ok(exe)}return Err(format!("Не удалось загрузить требуемую Java {}: {}",major,e))}};
 if let Some((exe,s))=&existing {if s.asset.sha==asset.sha{let mut stamp=s.clone();stamp.checked=now();let dir=exe.parent().and_then(Path::parent).and_then(Path::parent).ok_or("Нет папки Java")?;let file=dir.join("verified.json");let tmp=dir.join(format!("verified-{}.tmp",uuid::Uuid::new_v4().simple()));if fs::write(&tmp,serde_json::to_vec(&stamp).map_err(err)?).is_ok(){if fs::rename(&tmp,&file).is_err(){let _=fs::remove_file(&tmp);}}return Ok(exe.clone())}}
 let archive=base.join(format!(".download-{}.zip",uuid::Uuid::new_v4().simple()));
 console.info("java",format!("Устанавливаем Eclipse Temurin Java {} ({})",major,asset.release));
 let dl=api.download_file(&asset.url,&archive,&asset.sha,"",|bytes,total,speed,pct|{console.emit_event("update_progress",serde_json::json!({"active":true,"filename":format!("Java {} (Eclipse Temurin)",major),"pct":pct,"downloadedMb":bytes as f64/1048576.0,"totalMb":total as f64/1048576.0,"speedMbps":speed,"version":asset.release}));}).await;
 let result=match dl{Ok((_size,_,_))=>{console.emit_event("game_state",serde_json::json!({"state":"checking","sub":"Проверка SHA-256 и установка Java…"}));let p=archive.clone();let bb=base.clone();let x=asset.clone();tokio::task::spawn_blocking(move||install_verified(&p,&bb,&x)).await.map_err(err)?},Err(e)=>Err(e)};
 let _=fs::remove_file(&archive);console.emit_event("update_progress",serde_json::json!({"active":false}));
 match result{Ok((dir,stamp))=>{console.info("java",format!("Java {} готова; контрольная сумма и архитектура проверены.",stamp.asset.release));Ok(dir.join("home/bin/java.exe"))},Err(e)=>if let Some((exe,_))=existing {console.warn("java","Обновление Java не прошло проверку; сохранена исправная прежняя Java.");Ok(exe)}else{Err(format!("Java {} не установлена: {}",major,e))}}
}
#[cfg(test)]
mod tests{use super::*;
 #[test]fn requirements(){assert_eq!(required_major(&serde_json::json!({"javaVersion":{"majorVersion":21}})).unwrap(),25);assert_eq!(required_major(&serde_json::json!({"javaVersion":{"majorVersion":26}})).unwrap(),26);assert!(required_major(&serde_json::json!({"javaVersion":{"majorVersion":1000}})).is_err());assert!(arch_match("x64","amd64"));assert!(!arch_match("x64","aarch64"));}
 #[test]fn archive_real(){let Some(raw)=std::env::var_os("CM_QA_JAVA_ARCHIVE")else{return};let archive=PathBuf::from(raw);let meta:Value=serde_json::from_slice(&fs::read(std::env::var_os("CM_QA_JAVA_META").unwrap()).unwrap()).unwrap();let asset=parse_asset(&meta,25,"x64").unwrap();let root=std::env::temp_dir().join(format!("cm-java-r115-{}",uuid::Uuid::new_v4().simple()));fs::create_dir(&root).unwrap();assert!(cached(&root,25,"x64").is_none());let (dir,_)=install_verified(&archive,&root,&asset).unwrap();let first=cached(&root,25,"x64").unwrap().0;assert!(first.ends_with("home/bin/java.exe"));let mut wrong=asset.clone();wrong.sha="0".repeat(64);assert!(install_verified(&archive,&root,&wrong).is_err());assert_eq!(cached(&root,25,"x64").unwrap().0,first);fs::write(dir.join("home/release"),b"broken").unwrap();assert!(cached(&root,25,"x64").is_none());let(second,_)=install_verified(&archive,&root,&asset).unwrap();assert_ne!(second,dir);assert!(cached(&root,25,"x64").is_some());assert!(cached(&root,26,"x64").is_none());fs::remove_dir_all(root).unwrap();}
 #[tokio::test]async fn network_install_real(){if std::env::var_os("CM_QA_JAVA_NETWORK").is_none(){return}let root=std::env::temp_dir().join(format!("cm-java-net-{}",uuid::Uuid::new_v4().simple()));fs::create_dir(&root).unwrap();let old=std::env::var_os("COPIMINE_APPDATA_DIR");std::env::set_var("COPIMINE_APPDATA_DIR",root.join("app"));let api=ApiClient::new("https://copimine.ru".into());let console=DevConsole::new(root.join("logs"));let games=root.join("game");fs::create_dir(&games).unwrap();let old_dir=games.join("runtime/java21/bin");fs::create_dir_all(&old_dir).unwrap();fs::write(old_dir.join("java.exe"),b"old/invalid placeholder, never execute").unwrap();let first=ensure_managed_java(&api,&games,25,&console).await.unwrap();assert!(first.exists());assert!(first.starts_with(games.join("runtime/copimine-managed")));let second=ensure_managed_java(&api,&games,25,&console).await.unwrap();assert_eq!(first,second);assert_eq!(fs::read(old_dir.join("java.exe")).unwrap(),b"old/invalid placeholder, never execute");if let Some(v)=old{std::env::set_var("COPIMINE_APPDATA_DIR",v)}else{std::env::remove_var("COPIMINE_APPDATA_DIR")}fs::remove_dir_all(root).unwrap();println!("JAVA_R115_NETWORK_PASS official provider, download, verified extraction, native Java -version, warm reuse, old untouched");}
 #[test]fn unsafe_archive(){let root=std::env::temp_dir().join(format!("cm-zip-{}",uuid::Uuid::new_v4().simple()));fs::create_dir(&root).unwrap();let p=root.join("test.zip");let mut w=zip::ZipWriter::new(fs::File::create(&p).unwrap());w.start_file("root/../escape.exe",zip::write::SimpleFileOptions::default()).unwrap();w.write_all(b"bad").unwrap();w.finish().unwrap();let out=root.join("unpack");fs::create_dir(&out).unwrap();assert!(extract(&p,&out).is_err());assert!(!root.join("escape.exe").exists());fs::remove_dir_all(root).unwrap();}
}
