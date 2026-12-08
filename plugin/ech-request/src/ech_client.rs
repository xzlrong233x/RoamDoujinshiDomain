use std::error::Error;
use std::io::{Read, Write};
use std::net::{IpAddr, SocketAddr, TcpStream};
use std::sync::{Arc, Mutex};
use std::time::Duration;

use hickory_resolver::TokioResolver;
use hickory_resolver::config::{
    NameServerConfig, ResolverConfig, ResolverOpts, ServerOrderingStrategy,
};
use hickory_resolver::net::runtime::TokioRuntimeProvider;
use hickory_resolver::proto::rr::rdata::svcb::{SvcParamKey, SvcParamValue};
use hickory_resolver::proto::rr::{RData, RecordType};
use rustls::client::{EchConfig, EchMode};
use rustls::crypto::aws_lc_rs::default_provider;
use rustls::crypto::aws_lc_rs::hpke::ALL_SUPPORTED_SUITES;
use rustls::pki_types::{EchConfigListBytes, ServerName};
use rustls::{ClientConfig, ClientConnection, KeyLogFile, RootCertStore, Stream};

/// DoH 端点：(IP, TLS server_name, 查询路径)，按优先级排列；用 IP 直连，避免解析 DoH 自己的域名。
const DOH_ENDPOINTS: &[(&str, &str, &str)] = &[
    ("1.12.12.12", "doh.pub", "/dns-query"),
    ("120.53.53.53", "doh.pub", "/dns-query"),
    ("1.1.1.1", "cloudflare-dns.com", "/dns-query"),
    ("1.0.0.1", "cloudflare-dns.com", "/dns-query"),
    ("8.8.8.8", "dns.google", "/dns-query"),
    ("8.8.4.4", "dns.google", "/dns-query"),
    ("9.9.9.9", "dns.quad9.net", "/dns-query"),
    ("149.112.112.112", "dns.quad9.net", "/dns-query"),
];

/// 明文 DNS 服务器：ECH 配置的首选来源，DoH 只作兜底。
const PLAINTEXT_SERVERS: &[&str] = &["223.5.5.5", "119.29.29.29"];

/// 请求路径上等 DoH 的上限，超时就直接用调用方给的候补地址。
const DNS_BUDGET: Duration = Duration::from_millis(300);

/// 没有候补地址时，等明文 DNS 的上限。
const PLAINTEXT_BUDGET: Duration = Duration::from_millis(1500);

/// DoH 兜底（仅明文拿不到 ECH 配置时）的整体上限。
const DOH_BUDGET: Duration = Duration::from_secs(8);

/// 连接 ECH public name 的超时
const CONNECT_TIMEOUT: Duration = Duration::from_secs(3);
/// 单次 socket 读写的超时
const IO_TIMEOUT: Duration = Duration::from_secs(10);

/// HTTP 响应结构
#[derive(Debug)]
pub struct EchResponse {
    /// HTTP 状态码
    pub status: u16,
    /// 响应头列表
    pub headers: Vec<(String, String)>,
    /// 响应体原始字节
    pub body: Vec<u8>,
    /// 实际连上的地址（多个候补时用来判断走的是哪条）
    pub peer: SocketAddr,
}

impl EchResponse {
    /// 将 body 作为 UTF-8 字符串返回
    pub fn text(&self) -> String {
        String::from_utf8_lossy(&self.body).to_string()
    }

    /// 查找指定名称的响应头值
    pub fn header(&self, name: &str) -> Option<&str> {
        let name_lower = name.to_lowercase();
        self.headers
            .iter()
            .find(|(k, _)| k.to_lowercase() == name_lower)
            .map(|(_, v)| v.as_str())
    }
}

/// ECH HTTP 客户端：用 `cloudflare-ech.com` 作外层 SNI，内层真实 SNI 由 ECH 加密。
pub struct EchClient {
    tls_config: Arc<ClientConfig>,
    /// DoH 解析器：请求路径上补充候选地址
    resolver: TokioResolver,
    /// 明文 DNS 解析器：ECH 配置的首选来源，也是无候补时的兜底
    plaintext: TokioResolver,
    ech_public_name: String,
    /// 上次连接成功的地址，下次优先用它
    preferred: Mutex<Option<IpAddr>>,
}

impl EchClient {
    /// 创建客户端：先从 DNS 取 ECH 配置（明文优先、DoH 兜底），再构建带 ECH 的 TLS 配置。
    pub async fn new(ech_public_name: &str) -> Result<Self, Box<dyn Error>> {
        let resolver = Self::build_doh_resolver()?;
        let plaintext = Self::build_plaintext_resolver()?;

        // 明文优先，拿不到再走限时的 DoH 兜底
        let ech_configs = match Self::lookup_ech_configs(&[&plaintext], ech_public_name).await {
            Ok(configs) if !configs.is_empty() => configs,
            plaintext_result => {
                let reason = match plaintext_result {
                    Ok(_) => "plaintext DNS returned no ECH config".to_owned(),
                    Err(e) => format!("plaintext DNS failed: {e}"),
                };
                match tokio::time::timeout(
                    DOH_BUDGET,
                    Self::lookup_ech_configs(&[&resolver], ech_public_name),
                )
                .await
                {
                    Ok(Ok(configs)) if !configs.is_empty() => configs,
                    Ok(Ok(_)) => {
                        return Err(format!(
                            "no ECH configs found for {ech_public_name} ({reason}; DoH returned none)"
                        )
                        .into());
                    }
                    Ok(Err(e)) => {
                        return Err(format!(
                            "no ECH configs found for {ech_public_name} ({reason}; DoH failed: {e})"
                        )
                        .into());
                    }
                    Err(_) => {
                        return Err(format!(
                            "no ECH configs found for {ech_public_name} ({reason}; DoH timed out after {}s)",
                            DOH_BUDGET.as_secs()
                        )
                        .into());
                    }
                }
            }
        };

        let ech_config = ech_configs
            .into_iter()
            .find_map(|list| EchConfig::new(list, ALL_SUPPORTED_SUITES).ok())
            .ok_or("no supported ECH configs (HPKE suite mismatch)")?;
        let ech_mode = EchMode::from(ech_config);

        let root_store = RootCertStore {
            roots: webpki_roots::TLS_SERVER_ROOTS.into(),
        };

        let mut config = ClientConfig::builder_with_provider(default_provider().into())
            .with_ech(ech_mode)
            .map_err(|e| format!("failed to enable ECH: {e}"))?
            .with_root_certificates(root_store)
            .with_no_client_auth();

        config.key_log = Arc::new(KeyLogFile::new());

        Ok(Self {
            tls_config: Arc::new(config),
            resolver,
            plaintext,
            ech_public_name: ech_public_name.to_owned(),
            preferred: Mutex::new(None),
        })
    }

    /// 发起 GET 请求（`candidates` 为额外的连接地址候补）
    pub async fn get(
        &self,
        domain: &str,
        path: &str,
        query: &[(&str, &str)],
        headers: &[(&str, &str)],
        candidates: &[IpAddr],
    ) -> Result<EchResponse, Box<dyn Error>> {
        let h: Vec<(String, String)> = headers
            .iter()
            .map(|(k, v)| (k.to_string(), v.to_string()))
            .collect();
        let request = self.build_request("GET", domain, path, query, &h, None)?;
        self.send_request(domain, &request, candidates).await
    }

    /// 发起 POST 请求（`application/x-www-form-urlencoded`，表单自动 URL 编码）
    pub async fn post(
        &self,
        domain: &str,
        path: &str,
        query: &[(&str, &str)],
        form: &[(&str, &str)],
        headers: &[(&str, &str)],
    ) -> Result<EchResponse, Box<dyn Error>> {
        let body: String = form
            .iter()
            .map(|(k, v)| format!("{}={}", urlencoding(k), urlencoding(v)))
            .collect::<Vec<_>>()
            .join("&");

        self.post_body(
            domain,
            path,
            query,
            &body,
            "application/x-www-form-urlencoded",
            headers,
            &[],
        )
        .await
    }

    /// 发起 POST 请求，`body` 已编码好、原样发送
    pub async fn post_body(
        &self,
        domain: &str,
        path: &str,
        query: &[(&str, &str)],
        body: &str,
        content_type: &str,
        headers: &[(&str, &str)],
        candidates: &[IpAddr],
    ) -> Result<EchResponse, Box<dyn Error>> {
        let mut all_headers: Vec<(String, String)> = vec![
            ("Content-Type".to_owned(), content_type.to_owned()),
            ("Content-Length".to_owned(), body.len().to_string()),
        ];
        all_headers.extend(headers.iter().map(|(k, v)| (k.to_string(), v.to_string())));

        let request = self.build_request("POST", domain, path, query, &all_headers, Some(body))?;
        self.send_request(domain, &request, candidates).await
    }

    // ── 内部方法 ──

    /// 拼一个 HTTP/1.1 请求报文（`Host`、`Connection`、`Accept-Encoding` 由这里补）
    fn build_request(
        &self,
        method: &str,
        domain: &str,
        path: &str,
        query: &[(&str, &str)],
        headers: &[(String, String)],
        body: Option<&str>,
    ) -> Result<String, Box<dyn Error>> {
        // 构建含查询参数的完整路径
        let full_path = if query.is_empty() {
            path.to_owned()
        } else {
            let qs: String = query
                .iter()
                .map(|(k, v)| format!("{}={}", urlencoding(k), urlencoding(v)))
                .collect::<Vec<_>>()
                .join("&");
            format!("{path}?{qs}")
        };

        let mut req = format!("{method} {full_path} HTTP/1.1\r\nHost: {domain}\r\n");

        // 追加自定义请求头
        for (name, value) in headers {
            req.push_str(&format!("{name}: {value}\r\n"));
        }

        req.push_str("Connection: close\r\n");
        req.push_str("Accept-Encoding: identity\r\n");
        req.push_str("\r\n");

        // 追加请求体（POST 等）
        if let Some(b) = body {
            req.push_str(b);
        }

        Ok(req)
    }

    /// 候选地址（候补在前，DNS 解析结果在后），逐个尝试直到成功
    async fn send_request(
        &self,
        domain: &str,
        request: &str,
        candidates: &[IpAddr],
    ) -> Result<EchResponse, Box<dyn Error>> {
        let server_name: ServerName<'static> = domain
            .to_owned()
            .try_into()
            .map_err(|_| format!("invalid domain: {domain}"))?;

        let mut addrs = self.candidate_addrs(candidates).await;
        // 上次成功的地址放最前
        let preferred = *self.preferred.lock().unwrap();
        if let Some(pos) = addrs.iter().position(|a| Some(a.ip()) == preferred) {
            addrs.swap(0, pos);
        }

        let mut last_err: Box<dyn Error> = "no address to try".into();
        for sock_addr in addrs {
            match self.exchange(sock_addr, server_name.clone(), request) {
                Ok(response) => {
                    *self.preferred.lock().unwrap() = Some(sock_addr.ip());
                    return Ok(response);
                }
                Err(e) => last_err = e,
            }
        }

        Err(last_err)
    }

    /// 收集候选地址：调用方候补 + DNS 补充；DoH 超过 [`DNS_BUDGET`] 或失败都不影响请求。
    async fn candidate_addrs(&self, candidates: &[IpAddr]) -> Vec<SocketAddr> {
        let mut addrs: Vec<SocketAddr> = candidates
            .iter()
            .map(|ip| SocketAddr::new(*ip, 443))
            .collect();

        // 先试 DoH，限时
        let mut lookup =
            tokio::time::timeout(DNS_BUDGET, self.resolver.lookup_ip(&self.ech_public_name))
                .await
                .ok()
                .and_then(Result::ok);

        // 没有候补地址时才继续等明文 DNS
        if lookup.is_none() && addrs.is_empty() {
            lookup = tokio::time::timeout(
                PLAINTEXT_BUDGET,
                self.plaintext.lookup_ip(&self.ech_public_name),
            )
            .await
            .ok()
            .and_then(Result::ok);
        }

        if let Some(lookup) = lookup {
            lookup
                .iter()
                .filter(|ip| ip.is_ipv4())
                .for_each(|ip| addrs.push(SocketAddr::new(ip, 443)));
        }

        addrs
    }

    /// 连上单个地址完成一次请求
    fn exchange(
        &self,
        sock_addr: SocketAddr,
        server_name: ServerName<'static>,
        request: &str,
    ) -> Result<EchResponse, Box<dyn Error>> {
        // 避免服务端卡住时一直占着调用线程
        let mut sock = TcpStream::connect_timeout(&sock_addr, CONNECT_TIMEOUT)?;
        sock.set_read_timeout(Some(IO_TIMEOUT))?;
        sock.set_write_timeout(Some(IO_TIMEOUT))?;

        let mut conn = ClientConnection::new(self.tls_config.clone(), server_name)?;
        let mut tls = Stream::new(&mut conn, &mut sock);

        tls.write_all(request.as_bytes())?;

        let mut body = Vec::new();
        tls.read_to_end(&mut body)?;

        Self::parse_http_response(&body, sock_addr)
    }

    /// 解析 HTTP 响应
    fn parse_http_response(raw: &[u8], peer: SocketAddr) -> Result<EchResponse, Box<dyn Error>> {
        let text = String::from_utf8_lossy(raw);

        // 分离 header 和 body
        let Some(header_end) = text.find("\r\n\r\n") else {
            return Err("invalid HTTP response: no header terminator".into());
        };

        let header_section = &text[..header_end];
        let body = raw[header_end + 4..].to_vec();

        // 解析状态行
        let mut lines = header_section.lines();
        let status_line = lines.next().ok_or("empty HTTP response")?;

        // 从 "HTTP/1.1 200 OK" 取状态码
        let status = status_line
            .split_whitespace()
            .nth(1)
            .and_then(|s| s.parse::<u16>().ok())
            .ok_or("invalid HTTP status line")?;

        // 解析响应头
        let headers: Vec<(String, String)> = lines
            .filter_map(|line| {
                let (name, value) = line.split_once(':')?;
                Some((name.trim().to_owned(), value.trim().to_owned()))
            })
            .collect();

        let header_value = |name: &str| -> Option<String> {
            headers
                .iter()
                .find(|(k, _)| k.eq_ignore_ascii_case(name))
                .map(|(_, v)| v.to_ascii_lowercase())
        };

        // Cloudflare 常用 chunked，先解码再交给上层
        let body = if header_value("transfer-encoding")
            .map(|v| v.contains("chunked"))
            .unwrap_or(false)
        {
            decode_chunked(&body)?
        } else {
            body
        };

        // 只请求了 identity；若服务端仍压缩，明确报错
        if let Some(encoding) = header_value("content-encoding") {
            if !encoding.is_empty() && encoding != "identity" {
                return Err(format!("unexpected content-encoding: {encoding}").into());
            }
        }

        Ok(EchResponse {
            status,
            headers,
            body,
            peer,
        })
    }

    /// 基础 DNS 选项
    fn dns_opts() -> ResolverOpts {
        let mut opts = ResolverOpts::default();
        opts.timeout = Duration::from_secs(4);
        opts.attempts = 1;
        opts
    }

    /// DoH 选项：强制按配置顺序用端点（默认策略会按随机初始 SRTT 重排）
    fn doh_resolver_opts() -> ResolverOpts {
        let mut opts = Self::dns_opts();
        opts.server_ordering_strategy = ServerOrderingStrategy::UserProvidedOrder;
        opts
    }

    /// 明文选项：UDP 查询便宜，重试一次比换服务器等超时更划算
    fn plaintext_resolver_opts() -> ResolverOpts {
        let mut opts = ResolverOpts::default();
        opts.timeout = Duration::from_secs(2);
        opts.attempts = 2;
        opts
    }

    /// 构建 DoH 解析器
    fn build_doh_resolver() -> Result<TokioResolver, Box<dyn Error>> {
        let servers: Vec<NameServerConfig> = DOH_ENDPOINTS
            .iter()
            .filter_map(|(ip, server_name, path)| {
                let ip: IpAddr = ip.parse().ok()?;
                Some(NameServerConfig::https(
                    ip,
                    Arc::from(*server_name),
                    Some(Arc::from(*path)),
                ))
            })
            .collect();

        if servers.is_empty() {
            return Err("no DoH endpoint configured".into());
        }

        TokioResolver::builder_with_config(
            ResolverConfig::from_parts(None, vec![], servers),
            TokioRuntimeProvider::default(),
        )
        .with_options(Self::doh_resolver_opts())
        .build()
        .map_err(|e| format!("doh resolver: {e}").into())
    }

    /// 构建明文 DNS 解析器
    fn build_plaintext_resolver() -> Result<TokioResolver, Box<dyn Error>> {
        let servers: Vec<NameServerConfig> = PLAINTEXT_SERVERS
            .iter()
            .filter_map(|ip| ip.parse::<IpAddr>().ok())
            .map(NameServerConfig::udp_and_tcp)
            .collect();

        if servers.is_empty() {
            return Err("no plaintext DNS server configured".into());
        }

        TokioResolver::builder_with_config(
            ResolverConfig::from_parts(None, vec![], servers),
            TokioRuntimeProvider::default(),
        )
        .with_options(Self::plaintext_resolver_opts())
        .build()
        .map_err(|e| format!("plaintext resolver: {e}").into())
    }

    /// 从 HTTPS 记录里取 ECH 配置列表，按给定顺序依次尝试
    async fn lookup_ech_configs(
        resolvers: &[&TokioResolver],
        domain: &str,
    ) -> Result<Vec<EchConfigListBytes<'static>>, Box<dyn Error>> {
        let mut last_err: Option<Box<dyn Error>> = None;

        for resolver in resolvers {
            let lookup = match resolver.lookup(domain, RecordType::HTTPS).await {
                Ok(lookup) => lookup,
                Err(e) => {
                    last_err = Some(Box::new(e));
                    continue;
                }
            };

            let mut ech_config_lists = Vec::new();
            for r in lookup.answers() {
                let RData::HTTPS(svcb) = &r.data else {
                    continue;
                };

                for (key, value) in &svcb.svc_params {
                    if let (SvcParamKey::EchConfigList, SvcParamValue::EchConfigList(e)) =
                        (key, value)
                    {
                        ech_config_lists.push(EchConfigListBytes::from(e.clone().0));
                    }
                }
            }

            if !ech_config_lists.is_empty() {
                return Ok(ech_config_lists);
            }
            last_err = Some(format!("no ECH config in HTTPS records of {domain}").into());
        }

        Err(last_err.unwrap_or_else(|| "no resolver available".into()))
    }
}

/// 在字节流中查找子串，返回首次出现的下标。
fn find_subslice(haystack: &[u8], needle: &[u8]) -> Option<usize> {
    if needle.is_empty() || haystack.len() < needle.len() {
        return None;
    }
    haystack
        .windows(needle.len())
        .position(|window| window == needle)
}

/// 解码 HTTP/1.1 chunked 实体（忽略 chunk 扩展，容忍尾部 trailer）。
fn decode_chunked(body: &[u8]) -> Result<Vec<u8>, Box<dyn Error>> {
    let mut out = Vec::new();
    let mut pos = 0usize;
    loop {
        let Some(line_end) = find_subslice(&body[pos..], b"\r\n") else {
            return Err("chunked body: missing chunk size line".into());
        };
        let size_line = String::from_utf8_lossy(&body[pos..pos + line_end]);
        let size_text = size_line.split(';').next().unwrap_or("").trim();
        let size = usize::from_str_radix(size_text, 16)
            .map_err(|_| format!("chunked body: bad chunk size {size_text:?}"))?;
        pos += line_end + 2;
        if size == 0 {
            break;
        }
        if pos + size > body.len() {
            return Err("chunked body: truncated chunk".into());
        }
        out.extend_from_slice(&body[pos..pos + size]);
        pos += size + 2;
    }
    Ok(out)
}

/// 简单的 URL 编码
fn urlencoding(s: &str) -> String {
    let mut result = String::with_capacity(s.len());
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                result.push(b as char);
            }
            b' ' => result.push('+'),
            _ => result.push_str(&format!("%{:02X}", b)),
        }
    }
    result
}
