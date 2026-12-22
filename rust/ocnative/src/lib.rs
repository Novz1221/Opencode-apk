//! Lightweight native HTTP/JSON bridge for OpenCode APK.
//! All loopback traffic to `opencode serve` goes through this small Rust library
//! (no TLS, no async runtime, no serde, opt-level="z" + LTO + strip).

use jni::objects::{JByteArray, JClass};
use jni::sys::{jboolean, jint, jstring};
use jni::JNIEnv;
use std::io::{Read, Write};
use std::net::{SocketAddr, TcpStream, ToSocketAddrs};
use std::time::Duration;

const B64: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const ERR: &str = "__OC_ERR__";

fn base64(input: &[u8]) -> String {
    let mut out = String::with_capacity((input.len() + 2) / 3 * 4);
    for chunk in input.chunks(3) {
        let b0 = chunk[0] as u32;
        let b1 = *chunk.get(1).unwrap_or(&0) as u32;
        let b2 = *chunk.get(2).unwrap_or(&0) as u32;
        let n = (b0 << 16) | (b1 << 8) | b2;
        out.push(B64[((n >> 18) & 63) as usize] as char);
        out.push(B64[((n >> 12) & 63) as usize] as char);
        out.push(if chunk.len() > 1 { B64[((n >> 6) & 63) as usize] as char } else { '=' });
        out.push(if chunk.len() > 2 { B64[(n & 63) as usize] as char } else { '=' });
    }
    out
}

fn http_request(
    host: &str,
    port: u16,
    password: &str,
    method: &str,
    path: &str,
    body: &str,
    timeout_ms: u64,
) -> Option<String> {
    let addr: SocketAddr = format!("{}:{}", host, port).to_socket_addrs().ok()?.next()?;
    let mut stream = TcpStream::connect_timeout(&addr, Duration::from_millis(timeout_ms)).ok()?;
    let t = Duration::from_millis(timeout_ms);
    stream.set_read_timeout(Some(t)).ok()?;
    stream.set_write_timeout(Some(t)).ok()?;
    let auth = base64(format!("opencode:{}", password).as_bytes());
    let mut request = format!(
        "{} {} HTTP/1.1\r\nHost: {}:{}\r\nAuthorization: Basic {}\r\nAccept: application/json\r\nConnection: close\r\n",
        method, path, host, port, auth
    );
    if !body.is_empty() {
        request.push_str(&format!(
            "Content-Type: application/json\r\nContent-Length: {}\r\n",
            body.len()
        ));
    }
    request.push_str("\r\n");
    request.push_str(body);
    stream.write_all(request.as_bytes()).ok()?;
    stream.flush().ok()?;
    let mut raw = Vec::with_capacity(4096);
    stream.read_to_end(&mut raw).ok()?;
    let text = String::from_utf8_lossy(&raw);
    let header_end = text.find("\r\n\r\n")?;
    let status_line = text.lines().next()?;
    if !status_line.contains(" 200") {
        return None;
    }
    Some(text[header_end + 4..].to_string())
}

fn skip_ws(bytes: &[u8], mut i: usize) -> usize {
    while i < bytes.len() && (bytes[i] as char).is_whitespace() {
        i += 1;
    }
    i
}

fn parse_json_string(bytes: &[u8], start: usize) -> Option<(String, usize)> {
    if bytes.get(start) != Some(&b'"') {
        return None;
    }
    let mut i = start + 1;
    let mut out = String::new();
    while i < bytes.len() {
        let c = bytes[i];
        if c == b'"' {
            return Some((out, i + 1));
        }
        if c == b'\\' {
            i += 1;
            let esc = *bytes.get(i)?;
            match esc {
                b'"' => out.push('"'),
                b'\\' => out.push('\\'),
                b'/' => out.push('/'),
                b'n' => out.push('\n'),
                b'r' => out.push('\r'),
                b't' => out.push('\t'),
                b'u' => {
                    if i + 4 < bytes.len() {
                        let hex = std::str::from_utf8(&bytes[i + 1..i + 5]).ok()?;
                        if let Ok(cp) = u32::from_str_radix(hex, 16) {
                            if let Some(ch) = char::from_u32(cp) {
                                out.push(ch);
                            }
                        }
                        i += 4;
                    }
                }
                _ => out.push(esc as char),
            }
        } else {
            out.push(c as char);
        }
        i += 1;
    }
    None
}

fn skip_value(bytes: &[u8], mut i: usize) -> usize {
    i = skip_ws(bytes, i);
    match bytes.get(i) {
        Some(b'"') => parse_json_string(bytes, i).map(|(_, n)| n).unwrap_or(i),
        Some(b'{') | Some(b'[') => {
            let mut depth = 0i32;
            let mut in_str = false;
            let mut esc = false;
            while i < bytes.len() {
                let c = bytes[i];
                if in_str {
                    if esc {
                        esc = false;
                    } else if c == b'\\' {
                        esc = true;
                    } else if c == b'"' {
                        in_str = false;
                    }
                } else {
                    match c {
                        b'"' => in_str = true,
                        b'{' | b'[' => depth += 1,
                        b'}' | b']' => {
                            depth -= 1;
                            if depth == 0 {
                                return i + 1;
                            }
                        }
                        _ => {}
                    }
                }
                i += 1;
            }
            i
        }
        _ => {
            while i < bytes.len()
                && !matches!(bytes[i], b',' | b'}' | b']')
                && !(bytes[i] as char).is_whitespace()
            {
                i += 1;
            }
            i
        }
    }
}

/// Top-level keys inside `"data": { ... }` (used by /api/session/active).
fn extract_data_keys(json: &str) -> Vec<String> {
    let bytes = json.as_bytes();
    let mut i = match json.find("\"data\"") {
        Some(p) => p + 6,
        None => return vec![],
    };
    i = skip_ws(bytes, i);
    if bytes.get(i) != Some(&b':') {
        return vec![];
    }
    i = skip_ws(bytes, i + 1);
    if bytes.get(i) != Some(&b'{') {
        return vec![];
    }
    i += 1;
    let mut keys = Vec::new();
    loop {
        i = skip_ws(bytes, i);
        if bytes.get(i) != Some(&b'"') {
            break;
        }
        let (key, next) = match parse_json_string(bytes, i) {
            Some(v) => v,
            None => break,
        };
        keys.push(key);
        i = skip_ws(bytes, next);
        if bytes.get(i) == Some(&b':') {
            i = skip_value(bytes, i + 1);
        }
        i = skip_ws(bytes, i);
        if bytes.get(i) == Some(&b',') {
            i += 1;
        } else {
            break;
        }
    }
    keys
}

fn extract_field_string(json: &str, field: &str) -> Option<String> {
    let bytes = json.as_bytes();
    let needle = format!("\"{}\"", field);
    let mut from = 0;
    while let Some(rel) = json[from..].find(&needle) {
        let i = from + rel + needle.len();
        let j = skip_ws(bytes, i);
        if bytes.get(j) == Some(&b':') {
            let k = skip_ws(bytes, j + 1);
            if let Some((val, _)) = parse_json_string(bytes, k) {
                return Some(val);
            }
        }
        from = i;
    }
    None
}

fn read_bytes(env: &mut JNIEnv, arr: JByteArray) -> String {
    let vec = env.convert_byte_array(arr).unwrap_or_default();
    String::from_utf8_lossy(&vec).into_owned()
}

fn make_string(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_novz1221_opencodeapk_OcNative_ocCheckServer(
    mut env: JNIEnv,
    _class: JClass,
    host: JByteArray,
    port: jint,
    password: JByteArray,
) -> jboolean {
    let h = read_bytes(&mut env, host);
    let p = read_bytes(&mut env, password);
    if http_request(&h, port as u16, &p, "GET", "/api/info", "", 2000).is_some() {
        1
    } else {
        0
    }
}

/// Generic request to the local OpenCode v2 API. Returns raw body or `__OC_ERR__`.
#[no_mangle]
pub extern "system" fn Java_com_novz1221_opencodeapk_OcNative_ocRequest(
    mut env: JNIEnv,
    _class: JClass,
    host: JByteArray,
    port: jint,
    password: JByteArray,
    method: JByteArray,
    path: JByteArray,
    body: JByteArray,
) -> jstring {
    let h = read_bytes(&mut env, host);
    let p = read_bytes(&mut env, password);
    let m = read_bytes(&mut env, method);
    let path = read_bytes(&mut env, path);
    let body = read_bytes(&mut env, body);
    let timeout = if m.eq_ignore_ascii_case("POST") { 15_000 } else { 3000 };
    let result = http_request(&h, port as u16, &p, &m, &path, &body, timeout)
        .unwrap_or_else(|| ERR.to_string());
    make_string(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_novz1221_opencodeapk_OcNative_ocActiveSessions(
    mut env: JNIEnv,
    _class: JClass,
    host: JByteArray,
    port: jint,
    password: JByteArray,
) -> jstring {
    let h = read_bytes(&mut env, host);
    let p = read_bytes(&mut env, password);
    let result = match http_request(&h, port as u16, &p, "GET", "/api/session/active", "", 3000) {
        Some(body) => extract_data_keys(&body)
            .into_iter()
            .filter(|k| k.starts_with("ses"))
            .collect::<Vec<_>>()
            .join(","),
        None => "ERR".to_string(),
    };
    make_string(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_novz1221_opencodeapk_OcNative_ocSessionTitle(
    mut env: JNIEnv,
    _class: JClass,
    host: JByteArray,
    port: jint,
    password: JByteArray,
    id: JByteArray,
) -> jstring {
    let h = read_bytes(&mut env, host);
    let p = read_bytes(&mut env, password);
    let sid = read_bytes(&mut env, id);
    let path = format!("/api/session/{}", sid);
    let title = http_request(&h, port as u16, &p, "GET", &path, "", 2000)
        .and_then(|body| extract_field_string(&body, "title"))
        .unwrap_or_default();
    make_string(&mut env, &title)
}

#[no_mangle]
pub extern "system" fn Java_com_novz1221_opencodeapk_OcNative_ocParsePassword(
    mut env: JNIEnv,
    _class: JClass,
    input: JByteArray,
) -> jstring {
    let text = read_bytes(&mut env, input);
    let password = text
        .lines()
        .find_map(|line| {
            line.trim()
                .strip_prefix("OPENCODE_APK_PASSWORD=")
                .map(|s| s.trim().to_string())
        })
        .unwrap_or_default();
    make_string(&mut env, &password)
}
