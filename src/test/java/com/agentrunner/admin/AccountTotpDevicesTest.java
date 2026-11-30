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

class AccountTotpDevicesTest {
  private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
  private final ObjectMapper mapper = new ObjectMapper();

  @TempDir Path stateDir;
  @TempDir Path configDir;
  @TempDir Path adminDir;

  @Test
  void passwordChangeAnytimeRequiresCurrentPassword() throws Exception {
    String token = bootstrapClearedSession("password123");

    try (AdminHttpServer server = AdminHttpServer.start(
        "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      HttpResponse<String> missing = post(server, "/api/auth/password",
          "{\"newPassword\":\"password456\",\"confirmPassword\":\"password456\"}", token);
      assertEquals(400, missing.statusCode());
      assertTrue(missing.body().contains("currentPassword"));

      HttpResponse<String> wrong = post(server, "/api/auth/password",
          "{\"currentPassword\":\"nope\",\"newPassword\":\"password456\",\"confirmPassword\":\"password456\"}",
          token);
      assertEquals(401, wrong.statusCode());

      JsonNode ok = mapper.readTree(post(server, "/api/auth/password",
          "{\"currentPassword\":\"password123\",\"newPassword\":\"password456\",\"confirmPassword\":\"password456\"}",
          token).body());
      token = ok.path("token").asText();
      assertTrue(token.length() > 20);

      // New password works at login; old does not.
      JsonNode mid = mapper.readTree(post(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"password456\"}", null).body());
      assertTrue(mid.path("requiresTotp").asBoolean());
      assertEquals(401, post(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"password123\"}", null).statusCode());
    }
  }

  @Test
  void forcedPasswordGateStillWorksWithoutCurrentPassword() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start(
        "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      JsonNode login = mapper.readTree(post(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"admin\"}", null).body());
      String token = login.path("token").asText();
      assertTrue(login.path("mustChangePassword").asBoolean());

      JsonNode after = mapper.readTree(post(server, "/api/auth/password",
          "{\"newPassword\":\"password123\",\"confirmPassword\":\"password123\"}", token).body());
      assertFalse(after.path("mustChangePassword").asBoolean());
    }
  }

  @Test
  void listAddRemoveDevicesAndAllowRemovingLast() throws Exception {
    AdminAuthStore store = new AdminAuthStore(adminDir);
    store.changePassword("password123".toCharArray());
    AdminAuthStore.PendingEnroll primary = store.beginEnroll("Primary");
    String primarySecret = primary.secret();
    store.confirmEnroll(Totp.generateCode(primarySecret, Instant.now().getEpochSecond() / 30));

    try (AdminHttpServer server = AdminHttpServer.start(
        "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      String token = fullLogin(server, "password123", primarySecret);

      JsonNode listed = mapper.readTree(get(server, "/api/auth/totp/devices", token).body());
      assertEquals(1, listed.path("devices").size());
      assertEquals("Primary", listed.path("devices").get(0).path("label").asText());
      assertFalse(listed.toString().contains("secret"));
      assertFalse(listed.path("devices").get(0).has("secret"));
      String primaryId = listed.path("devices").get(0).path("id").asText();

      // Add second device: enroll/start requires password + existing TOTP.
      HttpResponse<String> needAuth = post(server, "/api/auth/totp/enroll/start",
          "{\"label\":\"Backup\"}", token);
      assertEquals(400, needAuth.statusCode());

      String existingCode = Totp.generateCode(primarySecret, Instant.now().getEpochSecond() / 30);
      JsonNode start = mapper.readTree(post(server, "/api/auth/totp/enroll/start",
          "{\"label\":\"Backup\",\"password\":\"password123\",\"code\":\"" + existingCode + "\"}",
          token).body());
      String backupSecret = start.path("secret").asText();
      assertTrue(backupSecret.length() > 10);
      assertTrue(start.path("otpauthUrl").asText().startsWith("otpauth://"));

      String confirmCode = Totp.generateCode(backupSecret, Instant.now().getEpochSecond() / 30);
      JsonNode confirmed = mapper.readTree(post(server, "/api/auth/totp/enroll/confirm",
          "{\"code\":\"" + confirmCode + "\"}", token).body());
      assertEquals("Backup", confirmed.path("label").asText());
      assertFalse(confirmed.has("secret"));
      if (confirmed.has("token") && !confirmed.path("token").asText().isBlank()) {
        token = confirmed.path("token").asText();
      }

      JsonNode two = mapper.readTree(get(server, "/api/auth/totp/devices", token).body());
      assertEquals(2, two.path("devices").size());

      // Remove primary; backup codes still work.
      String removeCode = Totp.generateCode(backupSecret, Instant.now().getEpochSecond() / 30);
      HttpResponse<String> removed = delete(server, "/api/auth/totp/devices/" + primaryId,
          "{\"password\":\"password123\",\"code\":\"" + removeCode + "\"}", token);
      assertEquals(200, removed.statusCode());

      JsonNode one = mapper.readTree(get(server, "/api/auth/totp/devices", token).body());
      assertEquals(1, one.path("devices").size());
      String backupId = one.path("devices").get(0).path("id").asText();
      assertEquals("Backup", one.path("devices").get(0).path("label").asText());

      // Login accepts backup code only.
      JsonNode mid = mapper.readTree(post(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"password123\"}", null).body());
      String midToken = mid.path("midToken").asText();
      String codeBackup = Totp.generateCode(backupSecret, Instant.now().getEpochSecond() / 30);
      assertEquals(200, post(server, "/api/auth/totp/verify",
          "{\"midToken\":\"" + midToken + "\",\"code\":\"" + codeBackup + "\"}", null).statusCode());

      // Last device can be removed; login then skips TOTP.
      String lastCode = Totp.generateCode(backupSecret, Instant.now().getEpochSecond() / 30);
      assertEquals(200, delete(server, "/api/auth/totp/devices/" + backupId,
          "{\"password\":\"password123\",\"code\":\"" + lastCode + "\"}", token).statusCode());
      JsonNode passwordOnly = mapper.readTree(post(server, "/api/auth/login",
          "{\"username\":\"admin\",\"password\":\"password123\"}", null).body());
      assertFalse(passwordOnly.path("requiresTotp").asBoolean());
      assertTrue(passwordOnly.path("token").asText().length() > 20);
      assertEquals(200, get(server, "/api/agents", passwordOnly.path("token").asText()).statusCode());
    }
  }

  @Test
  void listDevicesNeverExposesSecretsInJson() throws Exception {
    AdminAuthStore store = new AdminAuthStore(adminDir);
    store.changePassword("password123".toCharArray());
    AdminAuthStore.PendingEnroll pending = store.beginEnroll("Primary");
    String secret = pending.secret();
    store.confirmEnroll(Totp.generateCode(secret, Instant.now().getEpochSecond() / 30));

    try (AdminHttpServer server = AdminHttpServer.start(
        "127.0.0.1", 0, stateDir, configDir, FleetService.defaultCheckoutDir(configDir), adminDir)) {
      String token = fullLogin(server, "password123", secret);
      String body = get(server, "/api/auth/totp/devices", token).body();
      assertFalse(body.contains(secret));
      assertFalse(body.contains("\"secret\""));
    }
  }

  private String bootstrapClearedSession(String password) throws Exception {
    AdminAuthStore store = new AdminAuthStore(adminDir);
    store.changePassword(password.toCharArray());
    AdminAuthStore.PendingEnroll pending = store.beginEnroll("Primary");
    store.confirmEnroll(Totp.generateCode(pending.secret(), Instant.now().getEpochSecond() / 30));
    return store.jwt().issueFull(store.username(), false, false, AdminJwt.DEFAULT_TTL_SECONDS);
  }

  private String fullLogin(AdminHttpServer server, String password, String totpSecret) throws Exception {
    JsonNode mid = mapper.readTree(post(server, "/api/auth/login",
        "{\"username\":\"admin\",\"password\":\"" + password + "\"}", null).body());
    String code = Totp.generateCode(totpSecret, Instant.now().getEpochSecond() / 30);
    JsonNode full = mapper.readTree(post(server, "/api/auth/totp/verify",
        "{\"midToken\":\"" + mid.path("midToken").asText() + "\",\"code\":\"" + code + "\"}", null).body());
    return full.path("token").asText();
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

  private HttpResponse<String> delete(AdminHttpServer server, String path, String json, String bearer)
      throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trim(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(3))
        .header("Content-Type", "application/json")
        .method("DELETE", HttpRequest.BodyPublishers.ofString(json));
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
