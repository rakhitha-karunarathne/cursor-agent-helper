package com.agentrunner.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Authenticated admin HTTP API routes under {@code /api/}. */
final class AdminApi {
  private final AdminAuthStore auth;

  AdminApi(AdminAuthStore auth) {
    this.auth = auth;
  }

  boolean handle(HttpExchange exchange) throws IOException {
    String path = exchange.getRequestURI().getPath();
    if (path == null || !path.startsWith("/api/")) {
      return false;
    }
    String method = exchange.getRequestMethod();
    if ("OPTIONS".equalsIgnoreCase(method)) {
      exchange.getResponseHeaders().add("Allow", "GET, POST, HEAD, OPTIONS");
      HttpIo.writeText(exchange, 204, "text/plain; charset=utf-8", "");
      return true;
    }

    if ("/api/auth/login".equals(path) && "POST".equalsIgnoreCase(method)) {
      login(exchange);
      return true;
    }
    if ("/api/auth/totp/verify".equals(path) && "POST".equalsIgnoreCase(method)) {
      totpVerify(exchange);
      return true;
    }

    Optional<AdminJwt.Claims> claims = requireJwt(exchange);
    if (claims.isEmpty()) {
      unauthorized(exchange);
      return true;
    }
    AdminJwt.Claims c = claims.get();

    if ("/api/auth/session".equals(path) && ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method))) {
      writeSession(exchange, c);
      return true;
    }

    if ("/api/auth/password".equals(path) && "POST".equalsIgnoreCase(method)) {
      if (!c.isFull()) {
        forbidden(exchange, "Full session required.");
        return true;
      }
      changePassword(exchange);
      return true;
    }

    if ("/api/auth/totp/enroll/start".equals(path) && "POST".equalsIgnoreCase(method)) {
      if (!c.isFull()) {
        forbidden(exchange, "Full session required.");
        return true;
      }
      if (auth.mustChangePassword()) {
        forbidden(exchange, "Change password before enrolling an authenticator.");
        return true;
      }
      enrollStart(exchange);
      return true;
    }

    if ("/api/auth/totp/enroll/confirm".equals(path) && "POST".equalsIgnoreCase(method)) {
      if (!c.isFull()) {
        forbidden(exchange, "Full session required.");
        return true;
      }
      enrollConfirm(exchange);
      return true;
    }

    // Fleet and other APIs require full purpose + live store gates (not JWT claims alone).
    if (!c.isFull() || auth.mustChangePassword() || auth.mustEnrollTotp()) {
      forbidden(exchange, "Complete password and authenticator setup before continuing.");
      return true;
    }

    if ("/api/agents".equals(path) && ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method))) {
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("agents", List.of());
      HttpIo.writeJson(exchange, 200, body);
      return true;
    }

    HttpIo.writeJson(exchange, 404, Map.of("error", "Not Found"));
    return true;
  }

  private void login(HttpExchange exchange) throws IOException {
    JsonNode node = readJson(exchange);
    if (node == null) {
      return;
    }
    String username = text(node, "username");
    String password = text(node, "password");
    if (username == null || password == null) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "username and password required"));
      return;
    }
    char[] chars = password.toCharArray();
    try {
      if (!auth.verifyPassword(username, chars)) {
        HttpIo.writeJson(exchange, 401, Map.of("error", "Invalid username or password."));
        return;
      }
    } finally {
      java.util.Arrays.fill(chars, '\0');
    }

    if (auth.totpDeviceCount() > 0) {
      String mid = auth.jwt().issueMid(auth.username());
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("requiresTotp", true);
      body.put("midToken", mid);
      body.put("expiresIn", AdminJwt.MID_TTL_SECONDS);
      HttpIo.writeJson(exchange, 200, body);
      return;
    }

    writeFullToken(exchange);
  }

  private void totpVerify(HttpExchange exchange) throws IOException {
    JsonNode node = readJson(exchange);
    if (node == null) {
      return;
    }
    String midToken = text(node, "midToken");
    String code = text(node, "code");
    if (midToken == null || code == null) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "midToken and code required"));
      return;
    }
    Optional<AdminJwt.Claims> mid = auth.jwt().verify(midToken);
    if (mid.isEmpty() || !mid.get().isMid()) {
      HttpIo.writeJson(exchange, 401, Map.of("error", "Session expired. Sign in again."));
      return;
    }
    if (!auth.verifyAnyTotp(code)) {
      HttpIo.writeJson(exchange, 401, Map.of("error", "That code didn’t work. Try again."));
      return;
    }
    writeFullToken(exchange);
  }

  private void changePassword(HttpExchange exchange) throws IOException {
    JsonNode node = readJson(exchange);
    if (node == null) {
      return;
    }
    String next = text(node, "newPassword");
    String confirm = text(node, "confirmPassword");
    if (next == null || confirm == null) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "newPassword and confirmPassword required"));
      return;
    }
    if (!next.equals(confirm)) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "Passwords don’t match."));
      return;
    }
    char[] chars = next.toCharArray();
    try {
      auth.changePassword(chars);
    } catch (IllegalArgumentException e) {
      HttpIo.writeJson(exchange, 400, Map.of("error", e.getMessage()));
      return;
    } finally {
      java.util.Arrays.fill(chars, '\0');
    }
    writeFullToken(exchange);
  }

  private void enrollStart(HttpExchange exchange) throws IOException {
    JsonNode node = readJson(exchange);
    String label = node == null ? null : text(node, "label");
    try {
      AdminAuthStore.PendingEnroll pending = auth.beginEnroll(label);
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("label", pending.label());
      body.put("secret", pending.secret());
      body.put("otpauthUrl", auth.otpauthUri(pending));
      HttpIo.writeJson(exchange, 200, body);
    } catch (IllegalStateException e) {
      HttpIo.writeJson(exchange, 400, Map.of("error", e.getMessage()));
    }
  }

  private void enrollConfirm(HttpExchange exchange) throws IOException {
    JsonNode node = readJson(exchange);
    if (node == null) {
      return;
    }
    String code = text(node, "code");
    if (code == null) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "code required"));
      return;
    }
    try {
      AdminAuthStore.TotpDevice device = auth.confirmEnroll(code);
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("id", device.id);
      body.put("label", device.label);
      body.put("createdAt", device.createdAt);
      // Re-issue token with gates cleared (or remaining).
      String token = auth.jwt().issueFull(
          auth.username(),
          auth.mustChangePassword(),
          auth.mustEnrollTotp(),
          AdminJwt.DEFAULT_TTL_SECONDS
      );
      body.put("token", token);
      body.put("tokenType", "Bearer");
      body.put("expiresIn", AdminJwt.DEFAULT_TTL_SECONDS);
      body.put("mustChangePassword", auth.mustChangePassword());
      body.put("mustEnrollTotp", auth.mustEnrollTotp());
      HttpIo.writeJson(exchange, 200, body);
    } catch (IllegalArgumentException e) {
      HttpIo.writeJson(exchange, 401, Map.of("error", e.getMessage()));
    } catch (IllegalStateException e) {
      HttpIo.writeJson(exchange, 400, Map.of("error", e.getMessage()));
    }
  }

  private void writeFullToken(HttpExchange exchange) throws IOException {
    boolean mustChange = auth.mustChangePassword();
    boolean mustEnroll = auth.mustEnrollTotp();
    String token = auth.jwt().issueFull(auth.username(), mustChange, mustEnroll, AdminJwt.DEFAULT_TTL_SECONDS);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("token", token);
    body.put("tokenType", "Bearer");
    body.put("expiresIn", AdminJwt.DEFAULT_TTL_SECONDS);
    body.put("mustChangePassword", mustChange);
    body.put("mustEnrollTotp", mustEnroll);
    body.put("requiresTotp", false);
    HttpIo.writeJson(exchange, 200, body);
  }

  private void writeSession(HttpExchange exchange, AdminJwt.Claims c) throws IOException {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("username", c.subject());
    body.put("purpose", c.purpose());
    body.put("mustChangePassword", c.mustChangePassword() || auth.mustChangePassword());
    body.put("mustEnrollTotp", c.mustEnrollTotp() || auth.mustEnrollTotp());
    body.put("gatesCleared", c.gatesCleared() && !auth.mustChangePassword() && !auth.mustEnrollTotp());
    HttpIo.writeJson(exchange, 200, body);
  }

  private JsonNode readJson(HttpExchange exchange) throws IOException {
    String raw;
    try {
      raw = HttpIo.readBody(exchange, 8_192);
    } catch (IOException e) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "Invalid request"));
      return null;
    }
    if (raw == null || raw.isBlank()) {
      return HttpIo.MAPPER.createObjectNode();
    }
    try {
      return HttpIo.MAPPER.readTree(raw);
    } catch (Exception e) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "Invalid JSON"));
      return null;
    }
  }

  private Optional<AdminJwt.Claims> requireJwt(HttpExchange exchange) {
    return HttpIo.bearerToken(exchange).flatMap(auth.jwt()::verify);
  }

  private static void unauthorized(HttpExchange exchange) throws IOException {
    HttpIo.writeJson(exchange, 401, Map.of("error", "Unauthorized"));
  }

  private static void forbidden(HttpExchange exchange, String message) throws IOException {
    HttpIo.writeJson(exchange, 403, Map.of("error", message));
  }

  private static String text(JsonNode node, String field) {
    if (node == null) {
      return null;
    }
    JsonNode value = node.get(field);
    if (value == null || value.isNull()) {
      return null;
    }
    String text = value.asText();
    return text == null || text.isBlank() ? null : text;
  }
}
