package dev.jaelog.calendar;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal HTTP/1.1 client for WebDAV. HttpURLConnection refuses the PROPFIND and REPORT methods,
 * and this app has no third-party dependencies. Talks to exactly one origin, so credentials
 * can never follow a redirect or an href to another host.
 */
public final class DavHttp {

  private static final int TIMEOUT_MS = 20000;
  private static final int MAX_HEADER_BYTES = 64 * 1024;
  private static final int MAX_BODY_BYTES = 24 * 1024 * 1024;
  private static final int MAX_REDIRECTS = 3;

  public static final class Response {
    public final int code;
    public final String body;
    final Map<String, String> headers;

    Response(int code, Map<String, String> headers, String body) {
      this.code = code;
      this.headers = headers;
      this.body = body;
    }
  }

  private final URI origin;
  private final boolean tls;
  private final int port;
  private final String authHeader;

  public DavHttp(String originUrl, String user, String password) {
    this.origin = URI.create(originUrl);
    this.tls = "https".equals(origin.getScheme());
    if (!tls && !"127.0.0.1".equals(origin.getHost())) {
      throw new IllegalArgumentException("HTTPS required");
    }
    this.port = origin.getPort() > 0 ? origin.getPort() : (tls ? 443 : 80);
    this.authHeader = "Basic " + Base64.getEncoder().encodeToString(
        (user + ":" + password).getBytes(StandardCharsets.UTF_8));
  }

  /** Resolves an href from a response to a path on our origin; rejects any other host. */
  public String toPath(String basePath, String href) throws IOException {
    URI resolved;
    try {
      resolved = origin.resolve(basePath).resolve(href.trim());
    } catch (IllegalArgumentException e) {
      throw new IOException("잘못된 서버 주소");
    }
    int p = resolved.getPort() > 0 ? resolved.getPort() : ("https".equals(resolved.getScheme()) ? 443 : 80);
    // Some servers answer with http:// hrefs behind a TLS proxy; only the path is reused.
    boolean sameHost = origin.getHost().equalsIgnoreCase(resolved.getHost());
    boolean samePort = p == port || (tls && resolved.getPort() < 0);
    if (!sameHost || !samePort) throw new IOException("다른 서버로의 이동을 차단했습니다");
    String path = resolved.getRawPath();
    if (path == null || path.isEmpty()) path = "/";
    return resolved.getRawQuery() == null ? path : path + "?" + resolved.getRawQuery();
  }

  public Response request(String method, String path, int depth, String xml) throws IOException {
    String target = path;
    for (int i = 0; i <= MAX_REDIRECTS; i++) {
      Response r = once(method, target, depth, xml);
      String location = r.headers.get("location");
      if (r.code < 300 || r.code >= 400 || location == null) return r;
      target = toPath(target, location);
    }
    throw new IOException("리디렉션이 너무 많습니다");
  }

  private Response once(String method, String path, int depth, String xml) throws IOException {
    if (path.indexOf('\r') >= 0 || path.indexOf('\n') >= 0 || path.indexOf(' ') >= 0) {
      throw new IOException("잘못된 경로");
    }
    byte[] body = xml.getBytes(StandardCharsets.UTF_8);
    try (Socket socket = open()) {
      String head = method + " " + path + " HTTP/1.1\r\n"
          + "Host: " + origin.getRawAuthority() + "\r\n"
          + "Authorization: " + authHeader + "\r\n"
          + "User-Agent: MuseCalendar-Android\r\n"
          + "Depth: " + depth + "\r\n"
          + "Accept-Encoding: identity\r\n"
          + "Content-Type: application/xml; charset=utf-8\r\n"
          + "Content-Length: " + body.length + "\r\n"
          + "Connection: close\r\n\r\n";
      OutputStream out = socket.getOutputStream();
      out.write(head.getBytes(StandardCharsets.UTF_8));
      out.write(body);
      out.flush();
      return read(new BufferedInputStream(socket.getInputStream()));
    }
  }

  private Socket open() throws IOException {
    Socket plain = new Socket();
    try {
      plain.connect(new InetSocketAddress(origin.getHost(), port), TIMEOUT_MS);
      plain.setSoTimeout(TIMEOUT_MS);
      if (!tls) return plain;
      SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
          .createSocket(plain, origin.getHost(), port, true);
      SSLParameters params = ssl.getSSLParameters();
      params.setEndpointIdentificationAlgorithm("HTTPS"); // raw sockets skip hostname checks otherwise
      ssl.setSSLParameters(params);
      ssl.startHandshake();
      return ssl;
    } catch (IOException | RuntimeException e) {
      plain.close();
      throw e;
    }
  }

  static Response read(InputStream in) throws IOException {
    int code;
    Map<String, String> headers;
    do {
      String status = readLine(in);
      String[] parts = status.split(" ", 3);
      if (parts.length < 2 || !status.startsWith("HTTP/")) throw new IOException("잘못된 서버 응답");
      try {
        code = Integer.parseInt(parts[1]);
      } catch (NumberFormatException e) {
        throw new IOException("잘못된 서버 응답");
      }
      headers = new HashMap<>();
      int total = 0;
      String line;
      while (!(line = readLine(in)).isEmpty()) {
        total += line.length();
        if (total > MAX_HEADER_BYTES) throw new IOException("응답 헤더가 너무 큽니다");
        int c = line.indexOf(':');
        if (c > 0) headers.put(line.substring(0, c).trim().toLowerCase(Locale.US), line.substring(c + 1).trim());
      }
    } while (code >= 100 && code < 200);

    ByteArrayOutputStream body = new ByteArrayOutputStream();
    if (code != 204 && code != 304) {
      String te = headers.get("transfer-encoding");
      String cl = headers.get("content-length");
      try {
        if (te != null && te.toLowerCase(Locale.US).contains("chunked")) {
          while (true) {
            int size = Integer.parseInt(readLine(in).split(";", 2)[0].trim(), 16);
            if (size == 0) break;
            copy(in, body, size);
            readLine(in);
          }
        } else if (cl != null) {
          copy(in, body, Integer.parseInt(cl));
        } else {
          copy(in, body, -1);
        }
      } catch (NumberFormatException e) {
        throw new IOException("잘못된 서버 응답");
      }
    }
    return new Response(code, headers, new String(body.toByteArray(), StandardCharsets.UTF_8));
  }

  /** Copies exactly {@code count} bytes, or until EOF when count is -1. */
  private static void copy(InputStream in, ByteArrayOutputStream out, int count) throws IOException {
    if (count > MAX_BODY_BYTES - out.size()) throw new IOException("응답이 너무 큽니다");
    byte[] buf = new byte[8192];
    int left = count;
    while (count < 0 || left > 0) {
      int n = in.read(buf, 0, count < 0 ? buf.length : Math.min(buf.length, left));
      if (n < 0) {
        if (count < 0) return;
        throw new EOFException("응답이 중간에 끊겼습니다");
      }
      out.write(buf, 0, n);
      left -= n;
      if (out.size() > MAX_BODY_BYTES) throw new IOException("응답이 너무 큽니다");
    }
  }

  private static String readLine(InputStream in) throws IOException {
    ByteArrayOutputStream line = new ByteArrayOutputStream();
    int b;
    while ((b = in.read()) != '\n') {
      if (b < 0) throw new EOFException("응답이 중간에 끊겼습니다");
      if (line.size() > MAX_HEADER_BYTES) throw new IOException("응답 헤더가 너무 큽니다");
      if (b != '\r') line.write(b);
    }
    return new String(line.toByteArray(), StandardCharsets.UTF_8);
  }
}
