#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]
use serde_json::{Value as V, json};
use std::{
    fs,
    io::{Read, Seek, Write},
    path::{Path, PathBuf},
    sync::{Arc, Mutex, mpsc},
    thread,
    time::{Duration, Instant},
};
type Result<T> = std::result::Result<T, Box<dyn std::error::Error + Send + Sync>>;
mod db;
mod jobs;
mod media;
mod net;
mod server;
#[cfg(any(target_os = "windows", target_os = "linux"))]
mod shell;
mod sources;
fn s(v: &V) -> &str {
    v.as_str().unwrap_or("")
}
fn random() -> u64 {
    let mut buf = [0u8; 8];
    #[cfg(unix)]
    {
        use std::io::Read;
        if let Ok(mut file) = fs::File::open("/dev/urandom")
            && file.read_exact(&mut buf).is_ok()
        {
            return u64::from_ne_bytes(buf);
        }
    }
    #[cfg(windows)]
    {
        #[link(name = "bcrypt")]
        unsafe extern "system" {
            fn BCryptGenRandom(h: *mut std::ffi::c_void, buf: *mut u8, len: u32, flags: u32)
            -> i32;
        }
        const BCRYPT_USE_SYSTEM_PREFERRED_RNG: u32 = 0x0000_0002;
        let ok = unsafe {
            BCryptGenRandom(
                std::ptr::null_mut(),
                buf.as_mut_ptr(),
                buf.len() as u32,
                BCRYPT_USE_SYSTEM_PREFERRED_RNG,
            ) == 0
        };
        if ok {
            return u64::from_ne_bytes(buf);
        }
    }
    // 极端情况下退回到时间戳和地址混合，仅用于会话路径等非加密场景的兜底。
    let nanos = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_nanos() as u64;
    nanos ^ ((&nanos as *const u64 as usize as u64).rotate_left(17))
}
fn lyrics(db: &Mutex<db::Db>, t: &V) -> V {
    let uid = s(&t["uid"]);
    if let Some(v) = db.lock().unwrap().lyrics(uid) {
        return v;
    }
    let result = sources::lyrics(t);
    db.lock().unwrap().save_lyrics(uid, &result);
    result
}
fn start() -> Result<()> {
    let server = tiny_http::Server::http("127.0.0.1:18765")
        .or_else(|_| tiny_http::Server::http("127.0.0.1:0"))?;
    let host = server
        .server_addr()
        .to_ip()
        .ok_or("无法启动本地服务")?
        .to_string();
    let db = db::Db::open()?;
    let count = db.settings()?["concurrency"].as_u64().unwrap_or(2) as usize;
    let db = Arc::new(Mutex::new(db));
    let jobs = jobs::Queue::new(db.clone(), count);
    let exe = std::env::current_exe()?;
    let exe_dir = exe.parent().ok_or("未找到应用目录")?.to_path_buf();
    let cwd = std::env::current_dir()?;
    #[allow(unused_mut)]
    let mut candidates = vec![
        exe_dir.join("web"),
        exe_dir.join("../Resources/web"),
        cwd.join("web"),
        cwd.join("../web"),
    ];
    // 仅开发构建使用源码路径，避免将本机项目目录写入发行包。
    #[cfg(debug_assertions)]
    candidates.push(PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../web"));
    let web = candidates
        .into_iter()
        .find(|path| path.join("index.html").is_file())
        .ok_or("应用缺少 web 资源")?;
    let prefix = format!(
        "/{:016x}{:016x}{:016x}{:016x}/",
        random(),
        random(),
        random(),
        random()
    );
    let url = format!("http://{host}{prefix}");
    let local: server::LocalFiles = Arc::new(Mutex::new(std::collections::HashMap::new()));
    let state = Arc::new(server::State {
        db,
        jobs,
        web,
        host,
        prefix,
        start: Instant::now(),
        local: local.clone(),
    });
    let server = Arc::new(server);
    let serve_mode = std::env::args().nth(1).as_deref() == Some("--serve");
    #[cfg(target_os = "macos")]
    if !serve_mode {
        let (state, server) = (state.clone(), server.clone());
        thread::spawn(move || serve(state, server));
        window(&url);
        return Ok(());
    }
    #[cfg(any(target_os = "windows", target_os = "linux"))]
    if !serve_mode {
        let (state, server) = (state.clone(), server.clone());
        thread::spawn(move || serve(state, server));
        return shell::run(url, local);
    }
    if serve_mode {
        // 父进程管道断开时主动结束本地服务，避免遗留后台进程。
        let server = server.clone();
        thread::spawn(move || {
            let mut byte = [0u8; 1];
            let _ = std::io::stdin().read(&mut byte);
            server.unblock();
        });
    }
    println!("READY {url}");
    serve(state, server);
    Ok(())
}
fn serve(state: Arc<server::State>, server: Arc<tiny_http::Server>) {
    for req in server.incoming_requests() {
        let st = state.clone();
        thread::spawn(move || server::handle(req, &st));
    }
}
fn main() {
    if let Err(e) = start() {
        report_error(&format!("音乐坞启动失败：{e}"));
        std::process::exit(1)
    }
}
#[cfg(all(windows, not(debug_assertions)))]
fn report_error(message: &str) {
    use std::ffi::c_void;
    #[link(name = "user32")]
    unsafe extern "system" {
        fn MessageBoxW(hwnd: *mut c_void, text: *const u16, title: *const u16, flags: u32) -> i32;
    }
    let text: Vec<u16> = message.encode_utf16().chain(std::iter::once(0)).collect();
    let title: Vec<u16> = "音乐坞".encode_utf16().chain(std::iter::once(0)).collect();
    unsafe {
        MessageBoxW(std::ptr::null_mut(), text.as_ptr(), title.as_ptr(), 0x10);
    }
}
#[cfg(not(all(windows, not(debug_assertions))))]
fn report_error(message: &str) {
    eprintln!("{message}");
}

#[cfg(target_os = "macos")]
use std::ffi::{CStr, CString, c_char};
#[cfg(target_os = "macos")]
fn window(url: &str) {
    unsafe extern "C" {
        fn musicdock_run(url: *const c_char, sites: *const c_char);
    }
    let sites = CString::new(include_str!("../sites.json")).unwrap();
    let origin = CString::new(url).unwrap();
    // 本机窗口退出之前，这两个 CString 一直存活。
    unsafe { musicdock_run(origin.as_ptr(), sites.as_ptr()) }
}
// 仅由 AppKit 的文件选择和拖放回调调用。网页不能指定任意磁盘路径。
#[cfg(target_os = "macos")]
#[unsafe(no_mangle)]
unsafe extern "C" fn md_tags(raw: *const c_char) -> *mut c_char {
    use std::os::unix::ffi::OsStrExt;
    let path = Path::new(std::ffi::OsStr::from_bytes(
        unsafe { CStr::from_ptr(raw) }.to_bytes(),
    ));
    let v = if media::audio_mime(path).is_some() && path.is_file() {
        media::tags(path).unwrap_or(json!({}))
    } else {
        json!({})
    };
    CString::new(v.to_string()).unwrap().into_raw()
}
#[cfg(target_os = "macos")]
#[unsafe(no_mangle)]
unsafe extern "C" fn md_playlist(raw: *const c_char, platform: *const c_char) -> *mut c_char {
    let url = unsafe { CStr::from_ptr(raw) }.to_str().unwrap_or_default();
    let site = unsafe { CStr::from_ptr(platform) }
        .to_str()
        .unwrap_or_default();
    let Some((key, id)) = sources::detect(url).filter(|(key, _)| *key == site) else {
        return std::ptr::null_mut();
    };
    let prefix = match key {
        "qq" => "https://y.qq.com/n/ryqq/playlist/",
        "kuwo" => "https://www.kuwo.cn/playlist_detail/",
        _ => "https://music.163.com/playlist?id=",
    };
    CString::new(format!("{prefix}{id}")).unwrap().into_raw()
}
#[cfg(target_os = "macos")]
#[unsafe(no_mangle)]
unsafe extern "C" fn md_free(p: *mut c_char) {
    drop(unsafe { CString::from_raw(p) });
}

#[cfg(test)]
mod tests {
    use super::*;
    struct Scratch(PathBuf);
    impl Scratch {
        fn new() -> Self {
            let dir = std::env::temp_dir().join(format!("musicdock-{:016x}", random()));
            fs::create_dir(&dir).unwrap();
            Self(dir)
        }
    }
    impl Drop for Scratch {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.0);
        }
    }
    fn sample() -> PathBuf {
        PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../web/tide.mp3")
    }
    #[test]
    fn settings_transactions_and_private_cache() -> Result<()> {
        let tmp = Scratch::new();
        let path = tmp.0.join("library.db");
        let mut db = db::Db::at(&path, tmp.0.clone())?;
        let state = db.settings()?;
        assert!(
            db.update(&json!({"mirror_enabled":false,"save_dir":"relative"}))
                .is_err()
        );
        assert_eq!(db.settings()?, state);
        assert!(db.update(&json!({"concurrency":6})).is_err());
        db.update(&json!({"quality_pref":"standard","concurrency":3}))?;
        let v = db.remember(vec![sources::Track(
            json!({"uid":"abc"}),
            json!({"private":"url"}),
        )])?;
        assert!(v[0].get("private").is_none());
        assert_eq!(db.track("abc")?.1["private"], "url");
        drop(db);
        let db = db::Db::at(&path, tmp.0.clone())?;
        assert!(db.track("abc").is_err());
        assert_eq!(db.settings()?["concurrency"], 3);
        Ok(())
    }
    #[test]
    fn audio_metadata() -> Result<()> {
        let tags = media::tags(&sample())?;
        assert_eq!(tags["title"], "潮汐来信");
        assert_eq!(tags["artist_text"], "MusicDock");
        assert_eq!(media::decode_lrc(&[0xcd, 0xed, 0xb7, 0xe7]), "晚风");
        media::validate(&sample(), 60.)?;
        assert!(media::validate(&sample(), 240.).is_err());
        assert_eq!(net::decode(&net::encode("春 / 1:3+?%")), "春 / 1:3+?%");
        Ok(())
    }
    #[test]
    fn reuse_downloads_after_restart() -> Result<()> {
        let tmp = Scratch::new();
        let path = tmp.0.join("library.db");
        let older = tmp.0.join("old.mp3");
        let newer = tmp.0.join("new.mp3");
        let db = db::Db::at(&path, tmp.0.clone())?;
        let song = json!({"uid":"a:1", "source":"a", "source_id":"1", "title":"Test"});
        let target = sources::Target {
            url: String::new(),
            quality: "320k".into(),
            ext: "mp3".into(),
            provider: "test",
            referer: "",
        };
        for file in [&older, &newer] {
            fs::write(file, b"ID3")?;
            db.add(&song, &target, file, false)?;
        }
        drop(db);
        let db = Arc::new(Mutex::new(db::Db::at(&path, tmp.0.clone())?));
        // 不启动工作线程，保持新任务在队列中，避免发起外部请求。
        let queue = jobs::Queue::new(db.clone(), 0);
        let mut q = queue.lock().unwrap();
        let mut db = db.lock().unwrap();
        assert!(db.track("a:1").is_err());
        let items = db.local_index()?;
        assert_eq!(sources::list(&items["items"]).len(), 1);
        assert_eq!(items["items"][0]["id"], 2);
        assert!(items["items"][0].get("path").is_none());
        fs::write(&newer, b"")?;
        let saved = q.enqueue(&db, std::slice::from_ref(&song), "lossless")?;
        assert_eq!(saved["count"], 0);
        assert_eq!(saved["existing"][0]["id"], 1);

        let other = json!({"uid":"b:1", "title":"Test"});
        db.remember(vec![
            sources::Track(song.clone(), json!({})),
            sources::Track(other.clone(), json!({})),
        ])?;
        let batch = [song.clone(), other.clone(), other, json!({"uid":"expired"})];
        let first = q.enqueue(&db, &batch, "standard")?;
        assert_eq!(first["count"], 1);
        assert_eq!(first["jobs"][0]["track"]["uid"], "b:1");
        assert_eq!(first["expired"], json!(["expired"]));
        let again = q.enqueue(&db, &batch, "standard")?;
        assert_eq!(again["count"], 0);
        assert_eq!(again["pending"], json!(["b:1"]));
        q.cancel(s(&first["jobs"][0]["id"]))?;
        fs::remove_file(&older)?;
        assert!(db.downloaded("a:1")?.is_none());
        assert_eq!(q.enqueue(&db, &batch, "standard")?["count"], 2);
        fs::write(&older, b"ID3")?;
        db.add(&song, &target, &older, false)?;
        assert_eq!(db.stats()?["count"], 2);
        Ok(())
    }
    #[test]
    fn offline_download_and_library() -> Result<()> {
        let tmp = Scratch::new();
        let db = Arc::new(Mutex::new(db::Db::at(
            &tmp.0.join("library.db"),
            tmp.0.clone(),
        )?));
        let server = tiny_http::Server::http("127.0.0.1:0")?;
        let base = format!("http://{}", server.server_addr());
        let handle = thread::spawn(move || {
            for req in server.incoming_requests().take(2) {
                if req.url() == "/art" {
                    req.respond(tiny_http::Response::from_data(
                        include_bytes!("../../assets/wechat-donate.png").as_slice(),
                    ))
                    .unwrap()
                } else {
                    req.respond(tiny_http::Response::from_file(
                        fs::File::open(sample()).unwrap(),
                    ))
                    .unwrap()
                }
            }
        });
        let row = json!({"uid":"wikimedia:1","source":"wikimedia","source_id":"1","title":"晚风","artist_text":"音乐坞","artists":["音乐坞"],"album":"海边","max_quality":"128k","duration":60,"cover_url":format!("{base}/art")});
        db.lock()
            .unwrap()
            .save_lyrics("wikimedia:1", &json!({"lrc":"[00:01]晚风"}));
        let task = sources::Track(row, json!({"url":format!("{base}/song"),"ext":"mp3"}));
        let q = jobs::Queue::new(db.clone(), 1);
        let rx = q.lock().unwrap().subscribe();
        db.lock().unwrap().remember(vec![task])?;
        let request = json!({"uid":"wikimedia:1"});
        let jobs = q.lock().unwrap().enqueue(
            &db.lock().unwrap(),
            &[request.clone(), request.clone()],
            "standard",
        )?;
        assert_eq!(jobs["count"], 1);
        loop {
            let v: V = serde_json::from_str(&rx.recv_timeout(Duration::from_secs(8))?)?;
            if v["job"]["status"] == "failed" {
                panic!("{}", v["job"]["error"])
            }
            if v["type"] == "library" {
                break;
            }
        }
        handle.join().unwrap();
        let dedup = q
            .lock()
            .unwrap()
            .enqueue(&db.lock().unwrap(), &[request], "standard")?;
        let db = db.lock().unwrap();
        assert_eq!(dedup["count"], 0);
        assert_eq!(dedup["existing"][0]["uid"], "wikimedia:1");
        let lib = db.library("晚", 500)?;
        assert_eq!(lib["stats"]["count"], 1);
        let item = &lib["items"][0];
        let p = Path::new(s(&item["path"]));
        let tags = media::tags(p)?;
        assert_eq!(tags["title"], "晚风");
        assert_eq!(tags["lrc"], "[00:01]晚风");
        assert!(tags["art"].is_string());
        assert!(p.with_extension("lrc").exists());
        assert!(p.with_extension("png").exists());
        db.delete(item["id"].as_i64().unwrap(), true)?;
        assert!(!p.exists());
        assert!(!p.with_extension("lrc").exists());
        assert_eq!(db.stats()?["count"], 0);
        Ok(())
    }
}
