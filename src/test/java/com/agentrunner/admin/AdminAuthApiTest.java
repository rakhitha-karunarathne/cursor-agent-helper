package com.agentrunner.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdminAuthApiTest {
  private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
  private final ObjectMapper mapper = new ObjectMapper();

  @TempDir Path stateDir;
  @TempDir Path configDir;
  @TempDir Path adminDir;

  @Test
  void bootstrapCreatesAuthFileAndLoginIssuesJwt() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start(
        "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      assertTrue(Files.isRegularFile(adminDir.resolve(AdminAuthStore.AUTH_FILE_NAME)));
      assertFalse(Files.exists(stateDir.resolve(AdminAuthStore.AUTH_FILE_NAME)));

      HttpResponse<String> bad = postJson(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"wrong\"}");
      assertEquals(401, bad.statusCode());
      assertTrue(bad.body().contains("Invalid username or password"));

      HttpResponse<String> ok = postJson(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"admin\"}");
      assertEquals(200, ok.statusCode());
      JsonNode body = mapper.readTree(ok.body());
      assertTrue(body.path("token").asText().length() > 20);
      assertTrue(body.path("mustChangePassword").asBoolean());
      assertTrue(body.path("mustEnrollTotp").asBoolean());

      String token = body.path("token").asText();
      // Gates not cleared yet — fleet APIs forbidden until password + TOTP done.
      HttpResponse<String> agents = get(server, "/api/agents", token);
      assertEquals(403, agents.statusCode());

      HttpResponse<String> session = get(server, "/api/auth/session", token);
      assertEquals(200, session.statusCode());

      HttpResponse<String> unauth = get(server, "/api/agents", null);
      assertEquals(401, unauth.statusCode());
    }
  }

  @Test
  void jwtRejectsTamperedToken() throws Exception {
    AdminAuthStore store = new AdminAuthStore(adminDir);
    String token = store.jwt().issue("admin", true, true, 60);
    String tampered = token.substring(0, token.length() - 2) + "aa";
    assertFalse(store.jwt().verify(tampered).isPresent());
    assertTrue(store.jwt().verify(token).isPresent());
  }

  @Test
  void passwordNeverStoredInPlaintext() throws Exception {
    new AdminAuthStore(adminDir);
    String raw = Files.readString(adminDir.resolve(AdminAuthStore.AUTH_FILE_NAME));
    assertFalse(raw.contains("\"password\""));
    assertFalse(raw.contains(": admin\n") && raw.contains("password"));
    assertTrue(raw.contains("passwordHash"));
    assertFalse(raw.contains("\"admin\"") && raw.contains(AdminAuthStore.DEFAULT_PASSWORD)
        && raw.indexOf(AdminAuthStore.DEFAULT_PASSWORD) > raw.indexOf("passwordHash"));
    // Default password string may appear only in comments/logs, not as stored secret field value next to hash.
    assertFalse(raw.contains("\"password\":\"" + AdminAuthStore.DEFAULT_PASSWORD + "\""));
  }

  private HttpResponse<String> postJson(AdminHttpServer server, String path, String json) throws Exception {
    HttpRequest request = HttpRequest.newBuilder(URI.create(trimSlash(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(2))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(json))
        .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(AdminHttpServer server, String path, String bearer) throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trimSlash(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(2))
        .GET();
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String trimSlash(String base) {
    return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
  }
}
