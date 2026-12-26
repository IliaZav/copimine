use chrono::Local;
use serde::Serialize;
use std::collections::VecDeque;
use std::fs::{self, OpenOptions};
use std::io::Write;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use tauri::{AppHandle, Emitter};

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LogEntry {
    pub id: u64,
    pub ts: String,
    pub level: String,
    pub source: String,
    pub message: String,
}

#[derive(Clone)]
pub struct DevConsole {
    inner: Arc<Mutex<ConsoleState>>,
    logs_dir: PathBuf,
    app: Arc<Mutex<Option<AppHandle>>>,
}

struct ConsoleState {
    entries: VecDeque<LogEntry>,
    seq: u64,
}

impl DevConsole {
    pub fn new(logs_dir: PathBuf) -> Self {
        let _ = fs::create_dir_all(&logs_dir);
        Self {
            inner: Arc::new(Mutex::new(ConsoleState {
                entries: VecDeque::with_capacity(2000),
                seq: 0,
            })),
            logs_dir,
            app: Arc::new(Mutex::new(None)),
        }
    }

    pub fn attach_app(&self, handle: AppHandle) {
        *self.app.lock().unwrap() = Some(handle);
    }

    pub fn logs_dir(&self) -> PathBuf {
        self.logs_dir.clone()
    }

    pub fn emit_event(&self, event_type: &str, payload: serde_json::Value) {
        if let Some(app) = self.app.lock().unwrap().as_ref() {
            let envelope = serde_json::json!({
                "type": event_type,
                "payload": payload,
            });
            let _ = app.emit("cm://event", envelope);
        }
    }

    pub fn log(&self, level: &str, source: &str, message: impl Into<String>) {
        let lvl = match level.to_ascii_uppercase().as_str() {
            "WARN" | "ERROR" | "ANTICHEAT" | "GAME" => level.to_ascii_uppercase(),
            _ => "INFO".to_string(),
        };
        let ts = Local::now().format("%H:%M:%S").to_string();
        let msg = message.into().trim_end_matches(&['\r', '\n'][..]).to_string();

        let entry = {
            let mut st = self.inner.lock().unwrap();
            st.seq += 1;
            let e = LogEntry {
                id: st.seq,
                ts: ts.clone(),
                level: lvl.clone(),
                source: source.to_string(),
                message: msg.clone(),
            };
            if st.entries.len() >= 2000 {
                st.entries.pop_front();
            }
            st.entries.push_back(e.clone());
            e
        };

        let log_file = self.logs_dir.join("launcher.log");
        if let Ok(mut fh) = OpenOptions::new().create(true).append(true).open(log_file) {
            let _ = writeln!(fh, "[{}] [{}] [{}] {}", ts, lvl, source, msg);
        }

        if let Ok(val) = serde_json::to_value(&entry) {
            self.emit_event("log", val);
        }
    }

    pub fn info(&self, source: &str, msg: impl Into<String>) {
        self.log("INFO", source, msg);
    }
    pub fn warn(&self, source: &str, msg: impl Into<String>) {
        self.log("WARN", source, msg);
    }
    pub fn error(&self, source: &str, msg: impl Into<String>) {
        self.log("ERROR", source, msg);
    }
    pub fn anticheat(&self, msg: impl Into<String>) {
        self.log("ANTICHEAT", "anticheat", msg);
    }
    pub fn game(&self, msg: impl Into<String>) {
        self.log("GAME", "minecraft", msg);
    }

    pub fn get_logs(&self) -> Vec<LogEntry> {
        self.inner.lock().unwrap().entries.iter().cloned().collect()
    }

    pub fn format_tail(&self, max_lines: usize) -> String {
        let st = self.inner.lock().unwrap();
        let skip = st.entries.len().saturating_sub(max_lines);
        st.entries
            .iter()
            .skip(skip)
            .map(|e| format!("[{}] [{}] [{}] {}", e.ts, e.level, e.source, e.message))
            .collect::<Vec<_>>()
            .join("\n")
    }

    pub fn clear(&self) {
        self.inner.lock().unwrap().entries.clear();
        self.emit_event("logs_cleared", serde_json::json!({}));
    }
}
