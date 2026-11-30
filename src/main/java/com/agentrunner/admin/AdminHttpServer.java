package com.agentrunner.admin;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Serves the static fleet admin console from classpath {@code /web/}.
 * Additive to worker supervision — bind failures are the caller's concern.
 */
public final class AdminHttpServer implements AutoCloseable {
  private static final Logger LOG = Logger.getLogger(AdminHttpServer.class.getName());
  private static final String CLASSPATH_ROOT = "web";

  private final HttpServer server;
  private final String bindHost;
  private final int port;

  private AdminHttpServer(HttpServer server, String bindHost, int port) {
    this.server = server;
    this.bindHost = bindHost;
    this.port = port;
  }

  public static AdminHttpServer start(String bindHost, int port) throws IOException {
    Objects.requireNonNull(bindHost, "bindHost");
    if (port < 0 || port > 65535) {
      throw new IllegalArgumentException("port out of range: " + port);
    }
    InetSocketAddress address = new InetSocketAddress(bindHost, port);
    HttpServer http = HttpServer.create(address, 0);
    http.createContext("/", AdminHttpServer::handle);
    http.setExecutor(Executors.newCachedThreadPool(r -> {
      Thread t = new Thread(r, "admin-http");
      t.setDaemon(true);
      return t;
    }));
    http.start();
    int bound = http.getAddress().getPort();
    LOG.info(() -> "Admin console listening on http://" + bindHost + ":" + bound + "/");
    return new AdminHttpServer(http, bindHost, bound);
  }

  public String bindHost() {
    return bindHost;
  }

  public int port() {
    return port;
  }

  public String baseUrl() {
    return "http://" + bindHost + ":" + port + "/";
  }

  @Override
  public void close() {
    try {
      server.stop(0);
      LOG.info("Admin HTTP stopped");
    } catch (Exception e) {
      LOG.log(Level.WARNING, "Error stopping admin HTTP", e);
    }
  }

  static void handle(HttpExchange exchange) throws IOException {
    try {
      if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())
          && !"HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
        exchange.getResponseHeaders().add("Allow", "GET, HEAD");
        writeText(exchange, 405, "text/plain; charset=utf-8", "Method Not Allowed\n");
        return;
      }

      String raw = exchange.getRequestURI().getPath();
      String resource = resolveClasspathResource(raw);
      if (resource == null) {
        writeText(exchange, 404, "text/plain; charset=utf-8", "Not Found\n");
        return;
      }

      try (InputStream in = openClasspath(resource)) {
        if (in == null) {
          writeText(exchange, 404, "text/plain; charset=utf-8", "Not Found\n");
          return;
        }
        byte[] body = in.readAllBytes();
        String contentType = contentTypeFor(resource);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(200, "HEAD".equalsIgnoreCase(exchange.getRequestMethod()) ? -1 : body.length);
        if (!"HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
          }
        } else {
          exchange.close();
        }
      }
    } catch (Exception e) {
      LOG.log(Level.WARNING, "Admin HTTP request failed: " + exchange.getRequestURI(), e);
      if (exchange.getResponseCode() == -1) {
        writeText(exchange, 500, "text/plain; charset=utf-8", "Internal Server Error\n");
      }
    }
  }

  /**
   * Maps a request path to a classpath resource under {@code web/}, or {@code null} if unsafe/missing mapping.
   */
  static String resolveClasspathResource(String requestPath) {
    if (requestPath == null || requestPath.isBlank()) {
      return CLASSPATH_ROOT + "/index.html";
    }
    String path = requestPath;
    int q = path.indexOf('?');
    if (q >= 0) {
      path = path.substring(0, q);
    }
    if (!path.startsWith("/")) {
      return null;
    }
    if (path.contains("\\") || path.indexOf('\0') >= 0) {
      return null;
    }
    // Decode %2e%2e style briefly via simple reject of ".." segments after normalize-ish split
    String relative = path.substring(1);
    if (relative.isEmpty()) {
      return CLASSPATH_ROOT + "/index.html";
    }
    String[] parts = relative.split("/");
    StringBuilder cleaned = new StringBuilder();
    for (String part : parts) {
      if (part.isEmpty() || ".".equals(part)) {
        continue;
      }
      if ("..".equals(part)) {
        return null;
      }
      if (cleaned.length() > 0) {
        cleaned.append('/');
      }
      cleaned.append(part);
    }
    String candidate = cleaned.toString();
    if (candidate.isEmpty()) {
      return CLASSPATH_ROOT + "/index.html";
    }
    // directory-style trailing slash → index.html
    if (requestPath.endsWith("/")) {
      return CLASSPATH_ROOT + "/" + candidate + "/index.html";
    }
    return CLASSPATH_ROOT + "/" + candidate;
  }

  private static InputStream openClasspath(String resource) {
    ClassLoader cl = AdminHttpServer.class.getClassLoader();
    InputStream in = cl.getResourceAsStream(resource);
    if (in != null) {
      return in;
    }
    // Some loaders want a leading slash via getResource
    return AdminHttpServer.class.getResourceAsStream("/" + resource);
  }

  static String contentTypeFor(String resourcePath) {
    String lower = resourcePath.toLowerCase(Locale.ROOT);
    if (lower.endsWith(".html") || lower.endsWith(".htm")) {
      return "text/html; charset=utf-8";
    }
    if (lower.endsWith(".css")) {
      return "text/css; charset=utf-8";
    }
    if (lower.endsWith(".js") || lower.endsWith(".mjs")) {
      return "text/javascript; charset=utf-8";
    }
    if (lower.endsWith(".json")) {
      return "application/json; charset=utf-8";
    }
    if (lower.endsWith(".svg")) {
      return "image/svg+xml";
    }
    if (lower.endsWith(".png")) {
      return "image/png";
    }
    if (lower.endsWith(".ico")) {
      return "image/x-icon";
    }
    if (lower.endsWith(".woff2")) {
      return "font/woff2";
    }
    if (lower.endsWith(".woff")) {
      return "font/woff";
    }
    String guessed = URLConnection.guessContentTypeFromName(resourcePath);
    return guessed != null ? guessed : "application/octet-stream";
  }

  private static void writeText(HttpExchange exchange, int status, String contentType, String body)
      throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", contentType);
    boolean head = "HEAD".equalsIgnoreCase(exchange.getRequestMethod());
    exchange.sendResponseHeaders(status, head ? -1 : bytes.length);
    if (head) {
      exchange.close();
      return;
    }
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }
}
