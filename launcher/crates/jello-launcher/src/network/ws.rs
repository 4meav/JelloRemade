//! A small WebSocket client (RFC 6455): text frames, ping/pong and close, over TCP or TLS. Just what
//! presence needs; no extensions and no compression.
use base64::Engine;
use base64::engine::general_purpose::STANDARD as B64;
use reqwest::Url;
use ring::rand::{SecureRandom, SystemRandom};
use sha1::{Digest, Sha1};
use std::io;
use std::sync::Arc;
use std::time::Duration;
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt, BufReader, ReadHalf, WriteHalf};
use tokio::net::TcpStream;
use tokio::sync::mpsc;
use tokio::task::JoinHandle;

const GUID: &str = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
const MAX_MESSAGE: usize = 1 << 20;
const MAX_HEADERS: usize = 16 * 1024;

const OP_CONT: u8 = 0x0;
const OP_TEXT: u8 = 0x1;
const OP_CLOSE: u8 = 0x8;
const OP_PING: u8 = 0x9;
const OP_PONG: u8 = 0xA;

pub trait Stream: AsyncRead + AsyncWrite + Unpin + Send {}
impl<T: AsyncRead + AsyncWrite + Unpin + Send> Stream for T {}

enum Out {
    Frame(u8, Vec<u8>),
    Close,
}

/// An open connection. Dropping it closes it.
pub struct Ws {
    out: mpsc::UnboundedSender<Out>,
    incoming: mpsc::Receiver<String>,
    reader: JoinHandle<()>,
}

impl Drop for Ws {
    fn drop(&mut self) {
        let _ = self.out.send(Out::Close);
        self.reader.abort();
    }
}

fn bad(what: &str) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidData, what.to_string())
}

fn random<const N: usize>() -> [u8; N] {
    let mut b = [0u8; N];
    // the system generator does not fail on the platforms the launcher runs on
    let _ = SystemRandom::new().fill(&mut b);
    b
}

impl Ws {
    pub fn text(&self, s: String) {
        let _ = self.out.send(Out::Frame(OP_TEXT, s.into_bytes()));
    }

    /// The next text message; `None` once the connection is gone. Cancel safe.
    pub async fn next(&mut self) -> Option<String> {
        self.incoming.recv().await
    }

    /// Open `<origin>/v1/ws` for an `http(s)://` origin that [`super::api::is_safe_url`] allows.
    pub async fn connect(origin: &str) -> io::Result<Ws> {
        match tokio::time::timeout(Duration::from_secs(10), Ws::open(origin)).await {
            Ok(r) => r,
            Err(_) => Err(io::Error::new(io::ErrorKind::TimedOut, "connect timed out")),
        }
    }

    async fn open(origin: &str) -> io::Result<Ws> {
        if !super::api::is_safe_url(origin) {
            return Err(bad("address not allowed"));
        }
        let url = Url::parse(&format!("{origin}/v1/ws")).map_err(|_| bad("bad address"))?;
        let tls = url.scheme() == "https";
        let host = url.host_str().ok_or_else(|| bad("no host"))?.to_string();
        let port = url.port_or_known_default().ok_or_else(|| bad("no port"))?;
        let bare = host.trim_start_matches('[').trim_end_matches(']').to_string();
        let tcp = TcpStream::connect((bare.as_str(), port)).await?;
        let _ = tcp.set_nodelay(true);
        let stream: Box<dyn Stream> = if tls {
            let roots = rustls::RootCertStore { roots: webpki_roots::TLS_SERVER_ROOTS.to_vec() };
            // ring is the provider the rest of the launcher already ships; aws-lc would be a new C build
            #[allow(deprecated)]
            let provider = rustls::crypto::ring::default_provider();
            let config = rustls::ClientConfig::builder_with_provider(Arc::new(provider))
                .with_safe_default_protocol_versions()
                .map_err(|_| bad("TLS setup failed"))?
                .with_root_certificates(roots)
                .with_no_client_auth();
            let name = rustls::pki_types::ServerName::try_from(bare).map_err(|_| bad("bad host name"))?;
            Box::new(tokio_rustls::TlsConnector::from(Arc::new(config)).connect(name, tcp).await?)
        } else {
            Box::new(tcp)
        };
        let (rd, mut wr) = tokio::io::split(stream);
        let mut rd = BufReader::new(rd);

        let key = B64.encode(random::<16>());
        let host_header = match url.port() {
            Some(p) => format!("{host}:{p}"),
            None => host.clone(),
        };
        let request = format!(
            "GET {} HTTP/1.1\r\nHost: {host_header}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\nUser-Agent: JelloLauncher/{}\r\n\r\n",
            url.path(),
            env!("CARGO_PKG_VERSION"),
        );
        wr.write_all(request.as_bytes()).await?;
        wr.flush().await?;

        let mut head = Vec::new();
        while !head.ends_with(b"\r\n\r\n") {
            if head.len() >= MAX_HEADERS {
                return Err(bad("headers too long"));
            }
            head.push(rd.read_u8().await?);
        }
        let head = String::from_utf8_lossy(&head);
        let mut lines = head.lines();
        if lines.next().and_then(|l| l.split_whitespace().nth(1)) != Some("101") {
            return Err(bad("the server did not upgrade"));
        }
        let expect = B64.encode(Sha1::digest(format!("{key}{GUID}").as_bytes()));
        let accepted = lines.any(|l| {
            l.split_once(':')
                .is_some_and(|(k, v)| k.trim().eq_ignore_ascii_case("sec-websocket-accept") && v.trim() == expect)
        });
        if !accepted {
            return Err(bad("wrong accept key"));
        }

        let (out, out_rx) = mpsc::unbounded_channel();
        let (in_tx, incoming) = mpsc::channel(64);
        tokio::spawn(write_loop(wr, out_rx));
        let reader = tokio::spawn(read_loop(rd, out.clone(), in_tx));
        Ok(Ws { out, incoming, reader })
    }
}

/// One masked client frame.
fn frame(opcode: u8, payload: &[u8]) -> Vec<u8> {
    let mut f = Vec::with_capacity(payload.len() + 14);
    f.push(0x80 | opcode);
    let n = payload.len();
    if n < 126 {
        f.push(0x80 | n as u8);
    } else if n <= u16::MAX as usize {
        f.push(0x80 | 126);
        f.extend_from_slice(&(n as u16).to_be_bytes());
    } else {
        f.push(0x80 | 127);
        f.extend_from_slice(&(n as u64).to_be_bytes());
    }
    let mask = random::<4>();
    f.extend_from_slice(&mask);
    f.extend(payload.iter().enumerate().map(|(i, b)| b ^ mask[i % 4]));
    f
}

async fn write_loop(mut wr: WriteHalf<Box<dyn Stream>>, mut rx: mpsc::UnboundedReceiver<Out>) {
    while let Some(msg) = rx.recv().await {
        let (bytes, last) = match msg {
            Out::Frame(op, payload) => (frame(op, &payload), false),
            Out::Close => (frame(OP_CLOSE, &1000u16.to_be_bytes()), true),
        };
        if wr.write_all(&bytes).await.is_err() || wr.flush().await.is_err() || last {
            break;
        }
    }
    let _ = wr.shutdown().await;
}

async fn read_frame(rd: &mut BufReader<ReadHalf<Box<dyn Stream>>>) -> io::Result<(bool, u8, Vec<u8>)> {
    let mut h = [0u8; 2];
    rd.read_exact(&mut h).await?;
    let fin = h[0] & 0x80 != 0;
    let opcode = h[0] & 0x0f;
    let masked = h[1] & 0x80 != 0;
    let len = match h[1] & 0x7f {
        126 => rd.read_u16().await? as u64,
        127 => rd.read_u64().await?,
        n => n as u64,
    };
    if len > MAX_MESSAGE as u64 {
        return Err(bad("message too large"));
    }
    let mut mask = [0u8; 4];
    if masked {
        rd.read_exact(&mut mask).await?;
    }
    let mut payload = vec![0u8; len as usize];
    rd.read_exact(&mut payload).await?;
    if masked {
        for (i, b) in payload.iter_mut().enumerate() {
            *b ^= mask[i % 4];
        }
    }
    Ok((fin, opcode, payload))
}

async fn read_loop(mut rd: BufReader<ReadHalf<Box<dyn Stream>>>, out: mpsc::UnboundedSender<Out>, tx: mpsc::Sender<String>) {
    let mut message: Vec<u8> = Vec::new();
    let mut text = false;
    loop {
        // the server answers every heartbeat (25 s), so a minute of silence means the link is gone
        let Ok(Ok((fin, opcode, payload))) = tokio::time::timeout(Duration::from_secs(60), read_frame(&mut rd)).await else {
            break;
        };
        match opcode {
            OP_PING => {
                let _ = out.send(Out::Frame(OP_PONG, payload));
            }
            OP_PONG => {}
            OP_CLOSE => break,
            OP_TEXT | OP_CONT => {
                if opcode == OP_TEXT {
                    message.clear();
                    text = true;
                }
                if !text || message.len() + payload.len() > MAX_MESSAGE {
                    break;
                }
                message.extend_from_slice(&payload);
                if fin {
                    text = false;
                    let Ok(s) = String::from_utf8(std::mem::take(&mut message)) else { break };
                    if tx.send(s).await.is_err() {
                        break;
                    }
                }
            }
            _ => break,
        }
    }
    let _ = out.send(Out::Close);
}
