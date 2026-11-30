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

    // Default deny: every other /api/* requires a valid JWT.
    Optional<AdminJwt.Claims> claims = requireJwt(exchange);
    if (claims.isEmpty()) {
      unauthorized(exchange);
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
    String raw;
    try {
      raw = HttpIo.readBody(exchange, 8_192);
    } catch (IOException e) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "Invalid request"));
      return;
    }
    JsonNode node;
    try {
      node = HttpIo.MAPPER.readTree(raw);
    } catch (Exception e) {
      HttpIo.writeJson(exchange, 400, Map.of("error", "Invalid JSON"));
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

    // Story 1.2: no TOTP challenge yet. Issue gated JWT when password OK.
    boolean mustChange = auth.mustChangePassword();
    boolean mustEnroll = auth.mustEnrollTotp();
    String token = auth.jwt().issue(auth.username(), mustChange, mustEnroll, AdminJwt.DEFAULT_TTL_SECONDS);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("token", token);
    body.put("tokenType", "Bearer");
    body.put("expiresIn", AdminJwt.DEFAULT_TTL_SECONDS);
    body.put("mustChangePassword", mustChange);
    body.put("mustEnrollTotp", mustEnroll);
    HttpIo.writeJson(exchange, 200, body);
  }

  private Optional<AdminJwt.Claims> requireJwt(HttpExchange exchange) {
    return HttpIo.bearerToken(exchange).flatMap(auth.jwt()::verify);
  }

  private static void unauthorized(HttpExchange exchange) throws IOException {
    HttpIo.writeJson(exchange, 401, Map.of("error", "Unauthorized"));
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node.get(field);
    if (value == null || value.isNull()) {
      return null;
    }
    String text = value.asText();
    return text == null || text.isBlank() ? null : text;
  }
}
