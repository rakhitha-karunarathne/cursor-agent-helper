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
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TotpGatesTest {
  private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
  private final ObjectMapper mapper = new ObjectMapper();

  @TempDir Path stateDir;
  @TempDir Path configDir;
  @TempDir Path adminDir;

  @Test
  void passwordGateBlocksAgentsUntilChangedThenEnrollUnlocks() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start(
        "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      JsonNode login = mapper.readTree(post(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"admin\"}", null).body());
      String token = login.path("token").asText();
      assertTrue(login.path("mustChangePassword").asBoolean());
      assertTrue(login.path("mustEnrollTotp").asBoolean());

      assertEquals(403, get(server, "/api/agents", token).statusCode());

      JsonNode afterPw = mapper.readTree(post(server, "/api/auth/password",
          "{\"newPassword\":\"password123\",\"confirmPassword\":\"password123\"}", token).body());
      token = afterPw.path("token").asText();
      assertFalse(afterPw.path("mustChangePassword").asBoolean());
      assertTrue(afterPw.path("mustEnrollTotp").asBoolean());
      assertEquals(403, get(server, "/api/agents", token).statusCode());

      JsonNode start = mapper.readTree(post(server, "/api/auth/totp/enroll/start",
          "{\"label\":\"Primary\"}", token).body());
      String secret = start.path("secret").asText();
      String code = Totp.generateCode(secret, Instant.now().getEpochSecond() / 30);

      HttpResponse<String> bad = post(server, "/api/auth/totp/enroll/confirm",
          "{\"code\":\"000000\"}", token);
      assertEquals(401, bad.statusCode());
      assertTrue(bad.body().contains("didn’t work") || bad.body().contains("didn't work"));

      JsonNode confirmed = mapper.readTree(post(server, "/api/auth/totp/enroll/confirm",
          "{\"code\":\"" + code + "\"}", token).body());
      token = confirmed.path("token").asText();
      assertFalse(confirmed.path("mustEnrollTotp").asBoolean());
      assertEquals(200, get(server, "/api/agents", token).statusCode());
    }
  }

  @Test
  void loginRequiresTotpWhenDeviceEnrolledAndAcceptsAnyDevice() throws Exception {
    AdminAuthStore store = new AdminAuthStore(adminDir);
    store.changePassword("password123".toCharArray());
    AdminAuthStore.PendingEnroll a = store.beginEnroll("Primary");
    store.confirmEnroll(Totp.generateCode(a.secret(), Instant.now().getEpochSecond() / 30));
    AdminAuthStore.PendingEnroll b = store.beginEnroll("Backup");
    store.confirmEnroll(Totp.generateCode(b.secret(), Instant.now().getEpochSecond() / 30));

    try (AdminHttpServer server = AdminHttpServer.start(
        "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      JsonNode mid = mapper.readTree(post(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"password123\"}", null).body());
      assertTrue(mid.path("requiresTotp").asBoolean());
      String midToken = mid.path("midToken").asText();

      assertEquals(401, post(server, "/api/auth/totp/verify",
          "{\"midToken\":\"" + midToken + "\",\"code\":\"000000\"}", null).statusCode());

      String codeB = Totp.generateCode(b.secret(), Instant.now().getEpochSecond() / 30);
      JsonNode full = mapper.readTree(post(server, "/api/auth/totp/verify",
          "{\"midToken\":\"" + midToken + "\",\"code\":\"" + codeB + "\"}", null).body());
      assertFalse(full.path("requiresTotp").asBoolean(true));
      assertTrue(full.path("token").asText().length() > 20);
      assertEquals(200, get(server, "/api/agents", full.path("token").asText()).statusCode());

      // Mid token must not unlock fleet APIs.
      assertEquals(403, get(server, "/api/agents", midToken).statusCode());
    }
  }

  private HttpResponse<String> post(AdminHttpServer server, String path, String json, String bearer)
      throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trim(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(3))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(json));
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(AdminHttpServer server, String path, String bearer) throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trim(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(3))
        .GET();
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String trim(String base) {
    return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
  }
}
