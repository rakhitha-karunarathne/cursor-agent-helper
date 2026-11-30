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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FleetAgentsApiTest {
  private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
  private final ObjectMapper mapper = new ObjectMapper();

  @TempDir Path stateDir;
  @TempDir Path configDir;
  @TempDir Path checkoutDir;
  @TempDir Path gitFixtureRoot;

  @Test
  void agentsRequireJwt() throws Exception {
    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir)) {
      assertEquals(401, get(server, "/api/agents", null).statusCode());
      assertEquals(401, patch(server, "/api/agents/demo", "{\"enabled\":false}", null).statusCode());
      assertEquals(401, post(server, "/api/agents",
          "{\"name\":\"x\",\"gitUrl\":\"https://example.com/r.git\"}", null).statusCode());
    }
  }

  @Test
  void listShapeHasApiKeyBoolNeverExposesKeyAndPatchEnabled() throws Exception {
    Files.writeString(configDir.resolve("alpha.json"), """
        {
          "work_directory": "D:/work/alpha",
          "enabled": true,
          "api_key": "secret-should-not-leak"
        }
        """);
    Files.writeString(configDir.resolve("beta.json"), """
        {
          "work_directory": "D:/work/beta",
          "enabled": false
        }
        """);
    // Running join via state home worker.json
    Path workerHome = stateDir.resolve("alpha");
    Files.createDirectories(workerHome);
    Files.writeString(workerHome.resolve("worker.json"), """
        {
          "name": "alpha",
          "work_directory": "D:/work/alpha",
          "enabled": true,
          "pid": 4242,
          "started_at": "2026-01-01T00:00:00Z",
          "status": "running",
          "config_file": "alpha.json",
          "command_line": "agent",
          "api_key_source": "config"
        }
        """);

    String token = bootstrapClearedSession("password123");

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir)) {
      HttpResponse<String> list = get(server, "/api/agents", token);
      assertEquals(200, list.statusCode());
      JsonNode body = mapper.readTree(list.body());
      assertTrue(body.has("agents"));
      assertEquals(2, body.path("agents").size());

      JsonNode alpha = findByName(body.path("agents"), "alpha");
      JsonNode beta = findByName(body.path("agents"), "beta");
      assertEquals("D:/work/alpha", alpha.path("workDirectory").asText());
      assertTrue(alpha.path("enabled").asBoolean());
      assertTrue(alpha.path("running").asBoolean());
      assertTrue(alpha.path("hasApiKey").isBoolean());
      assertTrue(alpha.path("hasApiKey").asBoolean());
      assertFalse(alpha.has("api_key"));
      assertFalse(alpha.has("apiKey"));
      assertFalse(list.body().contains("secret-should-not-leak"));

      assertFalse(beta.path("enabled").asBoolean());
      assertFalse(beta.path("running").asBoolean());
      assertFalse(beta.path("hasApiKey").asBoolean());

      HttpResponse<String> patched = patch(server, "/api/agents/alpha", "{\"enabled\":false}", token);
      assertEquals(200, patched.statusCode());
      JsonNode patchBody = mapper.readTree(patched.body());
      assertEquals("alpha", patchBody.path("name").asText());
      assertFalse(patchBody.path("enabled").asBoolean());
      assertTrue(patchBody.path("hasApiKey").asBoolean());
      assertFalse(patched.body().contains("secret-should-not-leak"));

      String onDisk = Files.readString(configDir.resolve("alpha.json"));
      assertTrue(onDisk.contains("\"enabled\" : false") || onDisk.contains("\"enabled\": false")
          || onDisk.contains("\"enabled\":false"));
      assertTrue(onDisk.contains("secret-should-not-leak"));

      // Path isolation: only the test configDir is scanned (no leakage from other dirs).
      assertEquals(2, mapper.readTree(get(server, "/api/agents", token).body()).path("agents").size());
    }
  }

  @Test
  void createAgentClonesWritesConfigNeverEchoesApiKey() throws Exception {
    Path remote = initLocalGitRepo(gitFixtureRoot.resolve("remote-src"));
    String token = bootstrapClearedSession("password123");
    String gitUrl = remote.toAbsolutePath().toString().replace('\\', '/');

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir)) {
      String bodyJson = mapper.createObjectNode()
          .put("name", "acme-api")
          .put("gitUrl", gitUrl)
          .put("enabled", true)
          .put("apiKey", "secret-create-key")
          .toString();
      HttpResponse<String> created = post(server, "/api/agents", bodyJson, token);
      assertEquals(201, created.statusCode(), created.body());
      JsonNode body = mapper.readTree(created.body());
      assertEquals("acme-api", body.path("name").asText());
      assertTrue(body.path("enabled").asBoolean());
      assertTrue(body.path("workDirectory").asText().replace('\\', '/')
          .endsWith("/checkout/acme-api")
          || body.path("workDirectory").asText().replace('\\', '/').endsWith("/acme-api"));
      assertFalse(body.has("apiKey"));
      assertFalse(body.has("api_key"));
      assertFalse(created.body().contains("secret-create-key"));

      Path checkout = checkoutDir.resolve("acme-api");
      assertTrue(Files.isDirectory(checkout.resolve(".git")) || Files.isDirectory(checkout));
      assertTrue(Files.isRegularFile(checkout.resolve("README.md")));

      String onDisk = Files.readString(configDir.resolve("acme-api.json"));
      assertTrue(onDisk.contains("secret-create-key"));
      assertTrue(onDisk.contains("\"enabled\"") && onDisk.contains("true"));
    }
  }

  @Test
  void createAgentRejectsDuplicateAndInvalidName() throws Exception {
    Path remote = initLocalGitRepo(gitFixtureRoot.resolve("remote-dup"));
    String token = bootstrapClearedSession("password123");
    String gitUrl = remote.toAbsolutePath().toString().replace('\\', '/');

    try (AdminHttpServer server = AdminHttpServer.start("127.0.0.1", 0, stateDir, configDir, checkoutDir)) {
      String ok = mapper.createObjectNode()
          .put("name", "worker-one")
          .put("gitUrl", gitUrl)
          .toString();
      assertEquals(201, post(server, "/api/agents", ok, token).statusCode());

      HttpResponse<String> dup = post(server, "/api/agents", ok, token);
      assertEquals(409, dup.statusCode(), dup.body());
      assertTrue(dup.body().contains("already exists"));

      String badName = mapper.createObjectNode()
          .put("name", "bad name!")
          .put("gitUrl", gitUrl)
          .toString();
      HttpResponse<String> invalid = post(server, "/api/agents", badName, token);
      assertEquals(400, invalid.statusCode(), invalid.body());
      assertTrue(invalid.body().toLowerCase().contains("invalid"));
      assertFalse(Files.exists(configDir.resolve("bad name!.json")));
    }
  }

  private static Path initLocalGitRepo(Path dir) throws Exception {
    Files.createDirectories(dir);
    run(dir, "git", "init");
    run(dir, "git", "config", "user.email", "test@example.com");
    run(dir, "git", "config", "user.name", "Test");
    Files.writeString(dir.resolve("README.md"), "fixture\n");
    run(dir, "git", "add", "README.md");
    run(dir, "git", "commit", "-m", "init");
    return dir;
  }

  private static void run(Path cwd, String... command) throws Exception {
    List<String> cmd = new ArrayList<>();
    for (String c : command) {
      cmd.add(c);
    }
    ProcessBuilder pb = new ProcessBuilder(cmd);
    pb.directory(cwd.toFile());
    pb.redirectErrorStream(true);
    Process p = pb.start();
    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    if (!p.waitFor(30, TimeUnit.SECONDS)) {
      p.destroyForcibly();
      throw new IllegalStateException("timed out: " + String.join(" ", cmd));
    }
    if (p.exitValue() != 0) {
      throw new IllegalStateException(String.join(" ", cmd) + " failed: " + out);
    }
  }

  private String bootstrapClearedSession(String password) throws Exception {
    AdminAuthStore store = new AdminAuthStore(stateDir);
    store.changePassword(password.toCharArray());
    AdminAuthStore.PendingEnroll pending = store.beginEnroll("Primary");
    store.confirmEnroll(Totp.generateCode(pending.secret(), Instant.now().getEpochSecond() / 30));
    return store.jwt().issueFull(store.username(), false, false, AdminJwt.DEFAULT_TTL_SECONDS);
  }

  private static JsonNode findByName(JsonNode agents, String name) {
    for (JsonNode agent : agents) {
      if (name.equals(agent.path("name").asText())) {
        return agent;
      }
    }
    throw new AssertionError("missing agent " + name);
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

  private HttpResponse<String> patch(AdminHttpServer server, String path, String json, String bearer)
      throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trimSlash(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(2))
        .header("Content-Type", "application/json")
        .method("PATCH", HttpRequest.BodyPublishers.ofString(json));
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(AdminHttpServer server, String path, String json, String bearer)
      throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(trimSlash(server.baseUrl()) + path))
        .timeout(Duration.ofSeconds(60))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(json));
    if (bearer != null) {
      b.header("Authorization", "Bearer " + bearer);
    }
    return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String trimSlash(String base) {
    return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
  }
}
