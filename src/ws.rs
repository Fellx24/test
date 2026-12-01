use crate::config::*;
use crate::crypto::xor_mask_in_place;
use crate::{ldebug};
use base64::Engine;
use byteorder::{BigEndian, ByteOrder};
use rand::RngCore;
use ring::digest::{digest, SHA1_FOR_LEGACY_USE_ONLY};
use rustls::{ClientConfig, RootCertStore};
use rustls_pki_types::ServerName;
use std::collections::HashMap;
use std::net::IpAddr;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::Duration;
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt, BufReader, ReadHalf, WriteHalf};
use tokio::net::TcpStream;
use tokio_rustls::TlsConnector;
use webpki_roots::TLS_SERVER_ROOTS;

// ---------------------------------------------------------------------------
// WS opcodes
// ---------------------------------------------------------------------------

pub const OP_TEXT: u8 = 0x1;
pub const OP_BINARY: u8 = 0x2;
pub const OP_CLOSE: u8 = 0x8;
pub const OP_PING: u8 = 0x9;
pub const OP_PONG: u8 = 0xA;

// ---------------------------------------------------------------------------
// Verify certificate chains and hostnames against Mozilla's public root set.
//
// The roots are bundled with the app and refreshed when dependencies are updated.
// ---------------------------------------------------------------------------

use once_cell::sync::Lazy;

// Глобальный TLS-конфиг с session resumption cache (аналог tls.NewLRUClientSessionCache(100))
static TLS_CONFIG: Lazy<Arc<ClientConfig>> = Lazy::new(|| {
    let root_store = RootCertStore::from_iter(TLS_SERVER_ROOTS.iter().cloned());
    let mut cfg = ClientConfig::builder()
        .with_root_certificates(root_store)
        .with_no_client_auth();
    cfg.resumption = rustls::client::Resumption::in_memory_sessions(100);
    Arc::new(cfg)
});

// ---------------------------------------------------------------------------
// WsHandshakeError
// ---------------------------------------------------------------------------

#[derive(Debug, Clone)]
pub struct WsHandshakeError {
    pub status_code: i32,
    pub status_line: String,
    pub headers: HashMap<String, String>,
    pub location: String,
}

impl WsHandshakeError {
    pub fn is_redirect(&self) -> bool {
        matches!(self.status_code, 301 | 302 | 303 | 307 | 308)
    }
}

#[derive(Debug)]
pub enum WsError {
    Io(std::io::Error),
    Transport {
        stage: &'static str,
        source: std::io::Error,
    },
    Handshake(WsHandshakeError),
    Timeout,
    StageTimeout(&'static str),
    Canceled,
    Other(String),
}

impl WsError {
    pub fn compact(&self) -> String {
        match self {
            WsError::Canceled => "canceled".to_string(),
            WsError::Timeout => "timeout".to_string(),
            WsError::StageTimeout(stage) => format!("{stage} timeout"),
            WsError::Handshake(h) => format!("http {}", h.status_code),
            WsError::Transport { stage, source } => {
                let detail = if source.kind() == std::io::ErrorKind::TimedOut
                    || source.kind() == std::io::ErrorKind::WouldBlock
                {
                    "timeout".to_string()
                } else {
                    source.to_string()
                };
                format!("{stage}: {detail}")
            }
            WsError::Io(e) => {
                if e.kind() == std::io::ErrorKind::TimedOut
                    || e.kind() == std::io::ErrorKind::WouldBlock
                {
                    "timeout".to_string()
                } else {
                    e.to_string()
                }
            }
            WsError::Other(s) => s.clone(),
        }
    }
    pub fn handshake_status(&self) -> Option<i32> {
        if let WsError::Handshake(h) = self {
            Some(h.status_code)
        } else {
            None
        }
    }
    pub fn handshake(&self) -> Option<&WsHandshakeError> {
        if let WsError::Handshake(h) = self {
            Some(h)
        } else {
            None
        }
    }

    pub fn is_connection_reset(&self) -> bool {
        match self {
            WsError::Io(error) | WsError::Transport { source: error, .. } => {
                error.kind() == std::io::ErrorKind::ConnectionReset
            }
            _ => false,
        }
    }
}

pub fn is_http_status_error(err: &WsError, code: i32) -> bool {
    err.handshake_status() == Some(code)
}

impl From<std::io::Error> for WsError {
    fn from(e: std::io::Error) -> Self {
        WsError::Io(e)
    }
}

// ---------------------------------------------------------------------------
// RawWebSocket
// ---------------------------------------------------------------------------

trait WsIo: AsyncRead + AsyncWrite + Send + Unpin {}
impl<T: AsyncRead + AsyncWrite + Send + Unpin> WsIo for T {}

type WsStream = Box<dyn WsIo>;

pub struct RawWebSocket {
    reader: tokio::sync::Mutex<BufReader<ReadHalf<WsStream>>>,
    writer: tokio::sync::Mutex<WriteHalf<WsStream>>,
    pub closed: AtomicBool,
}

impl RawWebSocket {
    pub fn is_closed(&self) -> bool {
        self.closed.load(Ordering::Relaxed)
    }

    pub async fn send(&self, data: &[u8]) -> Result<(), WsError> {
        if self.is_closed() {
            return Err(WsError::Other("WebSocket closed".to_string()));
        }
        let frame = build_frame(OP_BINARY, data, true);
        self.write_frame(&frame, WS_WRITE_TIMEOUT).await
    }

    pub async fn send_batch(&self, parts: &[Vec<u8>]) -> Result<(), WsError> {
        if self.is_closed() {
            return Err(WsError::Other("WebSocket closed".to_string()));
        }
        let mut writer = self.writer.lock().await;
        for part in parts {
            let frame = build_frame(OP_BINARY, part, true);
            match tokio::time::timeout(WS_WRITE_TIMEOUT, writer.write_all(&frame)).await {
                Ok(Ok(())) => {}
                Ok(Err(e)) => {
                    self.closed.store(true, Ordering::Relaxed);
                    return Err(WsError::Io(e));
                }
                Err(_) => {
                    self.closed.store(true, Ordering::Relaxed);
                    return Err(WsError::Timeout);
                }
            }
        }
        Ok(())
    }

    pub async fn send_ping(&self) -> Result<(), WsError> {
        if self.is_closed() {
            return Err(WsError::Other("WebSocket closed".to_string()));
        }
        let frame = build_frame(OP_PING, &[], true);
        self.write_frame(&frame, WS_CONTROL_TIMEOUT).await
    }

    async fn write_frame(&self, frame: &[u8], timeout: Duration) -> Result<(), WsError> {
        let mut writer = self.writer.lock().await;
        let res = if timeout > Duration::ZERO {
            tokio::time::timeout(timeout, writer.write_all(frame)).await
        } else {
            Ok(writer.write_all(frame).await)
        };
        match res {
            Ok(Ok(())) => Ok(()),
            Ok(Err(e)) => {
                self.closed.store(true, Ordering::Relaxed);
                Err(WsError::Io(e))
            }
            Err(_) => {
                self.closed.store(true, Ordering::Relaxed);
                Err(WsError::Timeout)
            }
        }
    }

    // Recv обрабатывает контрольные фреймы (как Go Recv)
    pub async fn recv(&self) -> Result<Vec<u8>, WsError> {
        while !self.is_closed() {
            let (opcode, payload) = match self.read_frame().await {
                Ok(v) => v,
                Err(e) => {
                    self.closed.store(true, Ordering::Relaxed);
                    return Err(e);
                }
            };
            match opcode {
                OP_CLOSE => {
                    self.closed.store(true, Ordering::Relaxed);
                    let mut close_payload = payload;
                    if close_payload.len() > 2 {
                        close_payload.truncate(2);
                    }
                    let reply = build_frame(OP_CLOSE, &close_payload, true);
                    let _ = self.write_frame(&reply, WS_CONTROL_TIMEOUT).await;
                    return Err(WsError::Io(std::io::Error::new(
                        std::io::ErrorKind::UnexpectedEof,
                        "EOF",
                    )));
                }
                OP_PING => {
                    let pong = build_frame(OP_PONG, &payload, true);
                    let _ = self.write_frame(&pong, WS_CONTROL_TIMEOUT).await;
                    continue;
                }
                OP_PONG => continue,
                OP_TEXT | OP_BINARY => return Ok(payload),
                _ => {}
            }
        }
        Err(WsError::Io(std::io::Error::new(
            std::io::ErrorKind::UnexpectedEof,
            "EOF",
        )))
    }

    pub async fn close(&self) {
        if self.closed.swap(true, Ordering::Relaxed) {
            return;
        }
        let frame = build_frame(OP_CLOSE, &[], true);
        let _ = self.write_frame(&frame, WS_CONTROL_TIMEOUT).await;
        // Skipping writer.shutdown().await to avoid hanging on dead connections
    }

    // recv с дедлайном чтения (для bridge).
    // ВАЖНО: таймаут оборачивает только чтение ОДНОГО фрейма целиком под
    // удержанием lock, чтобы НЕ дропать future посреди read_exact (иначе
    // теряются уже прочитанные байты BufReader → рассинхрон потока).
    pub async fn recv_with_timeout(&self, dur: Duration) -> Result<Vec<u8>, WsError> {
        loop {
            if self.is_closed() {
                return Err(WsError::Io(std::io::Error::new(
                    std::io::ErrorKind::UnexpectedEof,
                    "EOF",
                )));
            }
            let frame = {
                let mut reader = self.reader.lock().await;
                match tokio::time::timeout(dur, read_frame_locked(&mut reader)).await {
                    Ok(Ok(v)) => v,
                    Ok(Err(e)) => {
                        self.closed.store(true, Ordering::Relaxed);
                        return Err(e);
                    }
                    Err(_) => return Err(WsError::Timeout),
                }
            };
            let (opcode, payload) = frame;
            match opcode {
                OP_CLOSE => {
                    self.closed.store(true, Ordering::Relaxed);
                    let mut close_payload = payload;
                    if close_payload.len() > 2 {
                        close_payload.truncate(2);
                    }
                    let reply = build_frame(OP_CLOSE, &close_payload, true);
                    let _ = self.write_frame(&reply, WS_CONTROL_TIMEOUT).await;
                    return Err(WsError::Io(std::io::Error::new(
                        std::io::ErrorKind::UnexpectedEof,
                        "EOF",
                    )));
                }
                OP_PING => {
                    let pong = build_frame(OP_PONG, &payload, true);
                    let _ = self.write_frame(&pong, WS_CONTROL_TIMEOUT).await;
                    continue;
                }
                OP_PONG => continue,
                OP_TEXT | OP_BINARY => return Ok(payload),
                _ => continue,
            }
        }
    }

    async fn read_frame(&self) -> Result<(u8, Vec<u8>), WsError> {
        let mut reader = self.reader.lock().await;
        read_frame_locked(&mut reader).await
    }
}

// Чтение одного фрейма из уже захваченного reader (без повторного lock).
// Используется recv_with_timeout, чтобы держать lock на всё время чтения фрейма.
async fn read_frame_locked(
    reader: &mut BufReader<ReadHalf<WsStream>>,
) -> Result<(u8, Vec<u8>), WsError> {
    let mut hdr = [0u8; 2];
    reader.read_exact(&mut hdr).await?;

    let opcode = hdr[0] & 0x0F;
    let mut length = (hdr[1] & 0x7F) as u64;

    if length == 126 {
        let mut buf = [0u8; 2];
        reader.read_exact(&mut buf).await?;
        length = BigEndian::read_u16(&buf) as u64;
    } else if length == 127 {
        let mut buf = [0u8; 8];
        reader.read_exact(&mut buf).await?;
        length = BigEndian::read_u64(&buf);
    }

    let has_mask = (hdr[1] & 0x80) != 0;
    let mut mask_key = [0u8; 4];
    if has_mask {
        reader.read_exact(&mut mask_key).await?;
    }

    const MAX_FRAME_PAYLOAD: u64 = 16 * 1024 * 1024;
    if length > MAX_FRAME_PAYLOAD {
        return Err(WsError::Other(format!("frame too large: {} bytes", length)));
    }
    let mut payload = vec![0u8; length as usize];
    if length > 0 {
        reader.read_exact(&mut payload).await?;
    }
    if has_mask {
        xor_mask_in_place(&mut payload, &mask_key);
    }
    Ok((opcode, payload))
}

// ---------------------------------------------------------------------------
// Frame builder (mask=true всегда для клиента)
// ---------------------------------------------------------------------------

pub fn build_frame(opcode: u8, data: &[u8], mask: bool) -> Vec<u8> {
    let length = data.len();
    let fb = 0x80 | opcode;

    let mut header_size = 2;
    if mask {
        header_size += 4;
    }
    if length >= 126 && length < 65536 {
        header_size += 2;
    } else if length >= 65536 {
        header_size += 8;
    }

    let total_size = header_size + length;
    let mut result = vec![0u8; total_size];

    let mut pos = 0;
    result[pos] = fb;
    pos += 1;

    let mut mask_key = [0u8; 4];
    if mask {
        rand::thread_rng().fill_bytes(&mut mask_key);
    }

    if length < 126 {
        let mut lb = length as u8;
        if mask {
            lb |= 0x80;
        }
        result[pos] = lb;
        pos += 1;
    } else if length < 65536 {
        let mut lb = 126u8;
        if mask {
            lb |= 0x80;
        }
        result[pos] = lb;
        pos += 1;
        BigEndian::write_u16(&mut result[pos..], length as u16);
        pos += 2;
    } else {
        let mut lb = 127u8;
        if mask {
            lb |= 0x80;
        }
        result[pos] = lb;
        pos += 1;
        BigEndian::write_u64(&mut result[pos..], length as u64);
        pos += 8;
    }

    if mask {
        result[pos..pos + 4].copy_from_slice(&mask_key);
        pos += 4;
        result[pos..pos + length].copy_from_slice(data);
        xor_mask_in_place(&mut result[pos..pos + length], &mask_key);
    } else {
        result[pos..pos + length].copy_from_slice(data);
    }
    result
}

// ---------------------------------------------------------------------------
// Connection helpers
// ---------------------------------------------------------------------------

fn set_sock_opts(stream: &TcpStream) {
    if TCP_NODELAY {
        let _ = stream.set_nodelay(true);
    }
    // Аналог Go: SetKeepAlive(true)+SetKeepAlivePeriod(30s) — детект мёртвых соединений на мобиле.
    let sock = socket2::SockRef::from(stream);
    let ka = socket2::TcpKeepalive::new().with_time(Duration::from_secs(30));
    let _ = sock.set_tcp_keepalive(&ka);
}

pub fn ws_connect_timeout(timeout: f64) -> Duration {
    if timeout <= 0.0 {
        Duration::from_secs(5)
    } else {
        Duration::from_secs_f64(timeout)
    }
}

pub fn ws_handshake_timeout(total: Duration) -> Duration {
    if total <= Duration::ZERO {
        Duration::from_secs(3)
    } else if total > Duration::from_secs(3) {
        Duration::from_secs(3)
    } else {
        total
    }
}

fn server_name(domain: &str) -> Result<ServerName<'static>, WsError> {
    ServerName::try_from(domain.to_string())
        .map_err(|_| WsError::Other("invalid TLS server name".to_string()))
}

#[derive(Clone, Copy)]
pub enum WsTransport {
    Wss,
    Ws80,
}

impl WsTransport {
    pub fn port(self) -> u16 {
        match self {
            Self::Wss => 443,
            Self::Ws80 => 80,
        }
    }
}

// wsConnectOnce — заголовки 1-в-1 как в Python raw_websocket.py (без User-Agent).
pub async fn ws_connect_once(
    dial_addr: &str,
    domain: &str,
    path: &str,
    timeout: Duration,
) -> Result<RawWebSocket, WsError> {
    ws_connect_with_transport(dial_addr, domain, path, timeout, WsTransport::Wss).await
}

pub async fn ws_connect_with_transport(
    dial_addr: &str,
    domain: &str,
    path: &str,
    timeout: Duration,
    transport: WsTransport,
) -> Result<RawWebSocket, WsError> {
    let total_timeout = if timeout <= Duration::ZERO {
        Duration::from_secs(5)
    } else {
        timeout
    };
    match tokio::time::timeout(
        total_timeout,
        ws_connect_with_transport_inner(dial_addr, domain, path, total_timeout, transport),
    )
    .await
    {
        Ok(result) => result,
        Err(_) => Err(WsError::Timeout),
    }
}

async fn ws_connect_with_transport_inner(
    dial_addr: &str,
    domain: &str,
    path: &str,
    timeout: Duration,
    transport: WsTransport,
) -> Result<RawWebSocket, WsError> {
    if dial_addr.is_empty() {
        return Err(WsError::Other("empty dial address".to_string()));
    }

    let target_addr = (dial_addr, transport.port());

    let raw_conn = match tokio::time::timeout(timeout, TcpStream::connect(target_addr)).await {
        Ok(Ok(c)) => c,
        Ok(Err(source)) => {
            return Err(WsError::Transport {
                stage: "TCP connect",
                source,
            })
        }
        Err(_) => return Err(WsError::StageTimeout("TCP connect")),
    };
    set_sock_opts(&raw_conn);

    let stream: WsStream = match transport {
        WsTransport::Ws80 => Box::new(raw_conn),
        WsTransport::Wss => {
            let connector = TlsConnector::from(TLS_CONFIG.clone());
            let handshake = connector.connect(server_name(domain)?, raw_conn);
            match tokio::time::timeout(ws_handshake_timeout(timeout), handshake).await {
                Ok(Ok(connection)) => Box::new(connection),
                Ok(Err(source)) => {
                    if source.kind() != std::io::ErrorKind::ConnectionReset {
                        ldebug!(" ws tls fail {} via {}: {}", domain, dial_addr, source);
                    }
                    return Err(WsError::Transport {
                        stage: "TLS handshake",
                        source,
                    });
                }
                Err(_) => {
                    ldebug!(" ws tls fail {} via {}: timeout", domain, dial_addr);
                    return Err(WsError::StageTimeout("TLS handshake"));
                }
            }
        }
    };

    let (read_half, mut write_half) = tokio::io::split(stream);

    // websocket key
    let mut ws_key_bytes = [0u8; 16];
    rand::thread_rng().fill_bytes(&mut ws_key_bytes);
    let ws_key = base64::engine::general_purpose::STANDARD.encode(ws_key_bytes);

    let req = format!(
        "GET {} HTTP/1.1\r\n\
         Host: {}\r\n\
         Upgrade: websocket\r\n\
         Connection: Upgrade\r\n\
         Sec-WebSocket-Key: {}\r\n\
         Sec-WebSocket-Version: 13\r\n\
         Sec-WebSocket-Protocol: binary\r\n\r\n",
        path, domain, ws_key
    );

    match tokio::time::timeout(timeout, write_half.write_all(req.as_bytes())).await {
        Ok(Ok(())) => {}
        Ok(Err(source)) => {
            return Err(WsError::Transport {
                stage: "WebSocket upgrade write",
                source,
            })
        }
        Err(_) => return Err(WsError::StageTimeout("WebSocket upgrade write")),
    }

    let mut bufreader = BufReader::with_capacity(4096, read_half);

    // читаем заголовки строками
    let mut response_lines: Vec<String> = Vec::new();
    let mut response_bytes = 0usize;
    let read_result = tokio::time::timeout(timeout, async {
        loop {
            let line = read_line(&mut bufreader).await?;
            response_bytes = response_bytes.saturating_add(line.len());
            if response_bytes > MAX_WS_RESPONSE_HEADER_BYTES {
                return Err(WsError::Other("WebSocket response headers are too large".to_string()));
            }
            let line = line.trim_end_matches(['\r', '\n']).to_string();
            if line.is_empty() {
                break;
            }
            response_lines.push(line);
            if response_lines.len() > 100 {
                return Err(WsError::Other("too many HTTP headers".to_string()));
            }
        }
        Ok::<(), WsError>(())
    })
    .await;

    match read_result {
        Ok(Ok(())) => {}
        Ok(Err(WsError::Io(source))) => {
            return Err(WsError::Transport {
                stage: "WebSocket upgrade response",
                source,
            })
        }
        Ok(Err(e)) => return Err(e),
        Err(_) => return Err(WsError::StageTimeout("WebSocket upgrade response")),
    }

    if response_lines.is_empty() {
        return Err(WsError::Handshake(WsHandshakeError {
            status_code: 0,
            status_line: "empty response".to_string(),
            headers: HashMap::new(),
            location: String::new(),
        }));
    }

    let first_line = response_lines[0].clone();
    let status_code = parse_http_status_code(&first_line).ok_or_else(|| {
        WsError::Other("invalid HTTP status line in WebSocket response".to_string())
    })?;
    let headers = parse_response_headers(&response_lines[1..])?;

    if status_code == 101 {
        validate_websocket_handshake(&first_line, &headers, &ws_key)
            .map_err(|reason| WsError::Other(format!("WebSocket handshake rejected: {reason}")))?;
        return Ok(RawWebSocket {
            reader: tokio::sync::Mutex::new(bufreader),
            writer: tokio::sync::Mutex::new(write_half),
            closed: AtomicBool::new(false),
        });
    }

    let location = headers.get("location").cloned().unwrap_or_default();
    Err(WsError::Handshake(WsHandshakeError {
        status_code,
        status_line: first_line,
        headers,
        location,
    }))
}

const WEBSOCKET_GUID: &str = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
const MAX_WS_RESPONSE_HEADER_BYTES: usize = 32 * 1024;

fn parse_http_status_code(status_line: &str) -> Option<i32> {
    let mut parts = status_line.splitn(3, ' ');
    let version = parts.next()?;
    let status = parts.next()?;
    if !matches!(version, "HTTP/1.0" | "HTTP/1.1")
        || status.len() != 3
        || !status.bytes().all(|b| b.is_ascii_digit())
    {
        return None;
    }
    let code = status.parse::<i32>().ok()?;
    (100..=599).contains(&code).then_some(code)
}

fn parse_response_headers(lines: &[String]) -> Result<HashMap<String, String>, WsError> {
    let mut headers = HashMap::new();
    for line in lines {
        let (name, value) = line
            .split_once(':')
            .ok_or_else(|| WsError::Other("malformed HTTP response header".to_string()))?;
        if name.is_empty()
            || name.bytes().any(|byte| {
                !(byte.is_ascii_alphanumeric() || b"!#$%&'*+-.^_`|~".contains(&byte))
            })
        {
            return Err(WsError::Other("invalid HTTP response header name".to_string()));
        }
        let key = name.to_ascii_lowercase();
        let value = value.trim();
        headers
            .entry(key)
            .and_modify(|existing: &mut String| {
                existing.push_str(", ");
                existing.push_str(value);
            })
            .or_insert_with(|| value.to_string());
    }
    Ok(headers)
}

fn expected_websocket_accept(client_key: &str) -> String {
    let input = format!("{client_key}{WEBSOCKET_GUID}");
    base64::engine::general_purpose::STANDARD.encode(digest(&SHA1_FOR_LEGACY_USE_ONLY, input.as_bytes()))
}

fn contains_header_token(value: Option<&String>, expected: &str) -> bool {
    value.is_some_and(|value| {
        value
            .split(',')
            .any(|token| token.trim().eq_ignore_ascii_case(expected))
    })
}

fn validate_websocket_handshake(
    status_line: &str,
    headers: &HashMap<String, String>,
    client_key: &str,
) -> Result<(), &'static str> {
    if !status_line.starts_with("HTTP/1.1 ") || parse_http_status_code(status_line) != Some(101) {
        return Err("expected HTTP/1.1 101 Switching Protocols");
    }
    if !contains_header_token(headers.get("upgrade"), "websocket") {
        return Err("missing or invalid Upgrade header");
    }
    if !contains_header_token(headers.get("connection"), "upgrade") {
        return Err("missing or invalid Connection upgrade token");
    }
    if headers.get("sec-websocket-accept").map(String::as_str)
        != Some(expected_websocket_accept(client_key).as_str())
    {
        return Err("Sec-WebSocket-Accept does not match the request key");
    }
    if headers
        .get("sec-websocket-protocol")
        .is_some_and(|protocol| protocol != "binary")
    {
        return Err("server selected an unrequested WebSocket subprotocol");
    }
    if headers.contains_key("sec-websocket-extensions") {
        return Err("server selected an unrequested WebSocket extension");
    }
    Ok(())
}

async fn read_line<R: AsyncReadExt + Unpin>(reader: &mut R) -> Result<String, WsError> {
    let mut buf = Vec::with_capacity(128);
    let mut byte = [0u8; 1];
    loop {
        let n = reader.read(&mut byte).await?;
        if n == 0 {
            return Err(WsError::Io(std::io::Error::new(
                std::io::ErrorKind::UnexpectedEof,
                "EOF",
            )));
        }
        buf.push(byte[0]);
        if byte[0] == b'\n' {
            break;
        }
        if buf.len() > 16384 {
            return Err(WsError::Other("header line too long".to_string()));
        }
    }
    Ok(String::from_utf8_lossy(&buf).to_string())
}

// wsConnect: пытается ip, при необходимости резолвит DoH
pub async fn ws_connect(
    ip: &str,
    domain: &str,
    path: &str,
    timeout: f64,
) -> Result<RawWebSocket, WsError> {
    let path = if path.is_empty() { "/apiws" } else { path };
    let attempt_timeout = ws_connect_timeout(timeout);

    let primary_addr = if ip.trim().is_empty() {
        domain.to_string()
    } else {
        ip.trim().to_string()
    };

    match ws_connect_once(&primary_addr, domain, path, attempt_timeout).await {
        Ok(ws) => return Ok(ws),
        Err(e) => {
            if primary_addr == domain && primary_addr.parse::<IpAddr>().is_err() {
                if let Some(resolved) = crate::cfproxy::resolve_doh(domain).await {
                    if !resolved.is_empty() && resolved != primary_addr {
                        return ws_connect_once(&resolved, domain, path, attempt_timeout).await;
                    }
                }
            }
            Err(e)
        }
    }
}

// connectOneWS: перебор доменов
pub async fn connect_one_ws(ip: &str, domains: &[String]) -> Option<RawWebSocket> {
    for d in domains {
        if let Ok(ws) = ws_connect(ip, d, "/apiws", WS_POOL_CONNECT_TIMEOUT).await {
            return Some(ws);
        }
    }
    None
}

#[cfg(test)]
mod handshake_tests {
    use super::*;

    const CLIENT_KEY: &str = "dGhlIHNhbXBsZSBub25jZQ==";
    const ACCEPT: &str = "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=";

    fn valid_headers() -> HashMap<String, String> {
        HashMap::from([
            ("upgrade".to_string(), "WebSocket".to_string()),
            ("connection".to_string(), "keep-alive, Upgrade".to_string()),
            ("sec-websocket-accept".to_string(), ACCEPT.to_string()),
        ])
    }

    #[test]
    fn computes_accept_value_from_rfc_example() {
        assert_eq!(expected_websocket_accept(CLIENT_KEY), ACCEPT);
    }

    #[test]
    fn accepts_complete_case_insensitive_websocket_upgrade() {
        assert_eq!(
            validate_websocket_handshake("HTTP/1.1 101 Switching Protocols", &valid_headers(), CLIENT_KEY),
            Ok(())
        );
    }

    #[test]
    fn rejects_non_101_and_http_10_upgrade_status() {
        let headers = valid_headers();
        assert!(validate_websocket_handshake("HTTP/1.1 200 OK", &headers, CLIENT_KEY).is_err());
        assert!(validate_websocket_handshake("HTTP/1.0 101 Switching Protocols", &headers, CLIENT_KEY).is_err());
    }

    #[test]
    fn rejects_missing_or_incorrect_upgrade_headers() {
        let mut headers = valid_headers();
        headers.remove("upgrade");
        assert!(validate_websocket_handshake(
            "HTTP/1.1 101 Switching Protocols",
            &headers,
            CLIENT_KEY
        )
        .is_err());

        let mut headers = valid_headers();
        headers.insert("connection".to_string(), "keep-alive".to_string());
        assert!(validate_websocket_handshake(
            "HTTP/1.1 101 Switching Protocols",
            &headers,
            CLIENT_KEY
        )
        .is_err());

        let mut headers = valid_headers();
        headers.insert("sec-websocket-accept".to_string(), "wrong".to_string());
        assert!(validate_websocket_handshake(
            "HTTP/1.1 101 Switching Protocols",
            &headers,
            CLIENT_KEY
        )
        .is_err());
    }

    #[test]
    fn rejects_unrequested_subprotocol_and_extensions() {
        let mut headers = valid_headers();
        headers.insert("sec-websocket-protocol".to_string(), "chat".to_string());
        assert!(validate_websocket_handshake(
            "HTTP/1.1 101 Switching Protocols",
            &headers,
            CLIENT_KEY
        )
        .is_err());

        let mut headers = valid_headers();
        headers.insert("sec-websocket-extensions".to_string(), "permessage-deflate".to_string());
        assert!(validate_websocket_handshake(
            "HTTP/1.1 101 Switching Protocols",
            &headers,
            CLIENT_KEY
        )
        .is_err());
    }

    #[test]
    fn rejects_duplicate_accept_headers() {
        let lines = vec![
            format!("Sec-WebSocket-Accept: {ACCEPT}"),
            format!("Sec-WebSocket-Accept: {ACCEPT}"),
        ];
        let headers = parse_response_headers(&lines).unwrap();
        assert!(validate_websocket_handshake(
            "HTTP/1.1 101 Switching Protocols",
            &headers,
            CLIENT_KEY
        )
        .is_err());
    }
}
